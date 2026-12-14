package top.himenosena.yinyangorb.platform.syscap

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import top.himenosena.yinyangorb.R
import top.himenosena.yinyangorb.platform.port.ImageData
import top.himenosena.yinyangorb.platform.port.ScreenshotResult

/**
 * MediaProjection 专用前台服务（API 24~29 截图路径）：
 * 会话期间显示常驻通知；捕获完成或失败后 onStop → 停止服务，不做保活。
 */
class ProjectionService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var completed = false
    private var foregroundStarted = false
    private val timeoutRunnable = Runnable {
        if (!completed) {
            failAndStop("projection capture timeout")
        }
    }

    override fun onCreate() {
        super.onCreate()
        captureThread = HandlerThread("yinyang-projection").also { it.start() }
        captureHandler = Handler(captureThread!!.looper)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            ProjectionCoordinator.completeCapture(ScreenshotResult.Failed("empty intent"))
            stopSelf()
            return START_NOT_STICKY
        }
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
        @Suppress("DEPRECATION")
        val resultData = intent.getParcelableExtra<Intent>(EXTRA_RESULT_DATA)
        if (resultCode != Activity.RESULT_OK || resultData == null) {
            ProjectionCoordinator.completeCapture(ScreenshotResult.Denied)
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            startForegroundWithNotification()
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = manager.getMediaProjection(resultCode, resultData)
            if (projection == null) {
                failAndStop("projection null")
                return START_NOT_STICKY
            }
            mediaProjection = projection
            projection.registerCallback(
                object : MediaProjection.Callback() {
                    override fun onStop() {
                        cleanupProjection()
                        stopForegroundAndSelf()
                    }
                },
                mainHandler
            )
            val metrics = displayMetrics()
            val width = metrics.first
            val height = metrics.second
            val dpi = resources.displayMetrics.densityDpi
            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            imageReader = reader
            virtualDisplay = projection.createVirtualDisplay(
                "yinyang-capture",
                width,
                height,
                dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                captureHandler
            )
            val capturedFlag = booleanArrayOf(false)
            reader.setOnImageAvailableListener({ r ->
                if (capturedFlag[0]) return@setOnImageAvailableListener
                val image = try {
                    r.acquireLatestImage()
                } catch (_: Throwable) {
                    null
                } ?: return@setOnImageAvailableListener
                capturedFlag[0] = true
                val result = try {
                    val bitmap = imageToBitmap(image)
                    image.close()
                    val bytes = ByteArrayOutputStream().use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 90, out)
                        out.toByteArray()
                    }
                    val data = ImageData(bytes, bitmap.width, bitmap.height)
                    bitmap.recycle()
                    ScreenshotResult.Success(data)
                } catch (t: Throwable) {
                    try {
                        image.close()
                    } catch (_: Throwable) {
                    }
                    ScreenshotResult.Failed(t.message)
                }
                mainHandler.post {
                    if (completed) return@post
                    completed = true
                    mainHandler.removeCallbacks(timeoutRunnable)
                    ProjectionCoordinator.completeCapture(result)
                    try {
                        projection.stop()
                    } catch (_: Throwable) {
                        stopForegroundAndSelf()
                    }
                }
            }, captureHandler)
            mainHandler.postDelayed(timeoutRunnable, CAPTURE_TIMEOUT_MS)
        } catch (t: Throwable) {
            failAndStop(t.message)
        }
        return START_NOT_STICKY
    }

    private fun displayMetrics(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val wm = getSystemService(WindowManager::class.java)
            val bounds = wm.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val dm = resources.displayMetrics
            dm.widthPixels to dm.heightPixels
        }
    }

    private fun imageToBitmap(image: Image): Bitmap {
        val plane = image.planes[0]
        val buffer: ByteBuffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val width = image.width
        val height = image.height
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        if (pixelStride == 4 && rowStride == width * 4) {
            buffer.rewind()
            bitmap.copyPixelsFromBuffer(buffer)
            return bitmap
        }
        val rowBytes = width * 4
        val pixels = ByteArray(height * rowBytes)
        for (row in 0 until height) {
            val srcOffset = row * rowStride
            buffer.position(srcOffset)
            val available = buffer.remaining()
            val length = minOf(rowBytes, available)
            if (length > 0) {
                buffer.get(pixels, row * rowBytes, length)
            }
        }
        bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(pixels))
        return bitmap
    }

    private fun startForegroundWithNotification() {
        if (foregroundStarted) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_projection_channel),
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
        }
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(getString(R.string.notification_projection_title))
            .setContentText(getString(R.string.notification_projection_text))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
        foregroundStarted = true
    }

    private fun failAndStop(reason: String?) {
        if (!completed) {
            completed = true
            ProjectionCoordinator.completeCapture(ScreenshotResult.Failed(reason))
        }
        mainHandler.removeCallbacks(timeoutRunnable)
        val projection = mediaProjection
        if (projection != null) {
            try {
                projection.stop()
            } catch (_: Throwable) {
                cleanupProjection()
                stopForegroundAndSelf()
            }
        } else {
            cleanupProjection()
            stopForegroundAndSelf()
        }
    }

    private fun cleanupProjection() {
        try {
            virtualDisplay?.release()
        } catch (_: Throwable) {
        }
        virtualDisplay = null
        try {
            imageReader?.close()
        } catch (_: Throwable) {
        }
        imageReader = null
        mediaProjection = null
    }

    private fun stopForegroundAndSelf() {
        try {
            if (foregroundStarted) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            }
        } catch (_: Throwable) {
        }
        foregroundStarted = false
        stopSelf()
        mainHandler.removeCallbacks(timeoutRunnable)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(timeoutRunnable)
        cleanupProjection()
        captureThread?.quitSafely()
        captureThread = null
        captureHandler = null
        if (!completed) {
            ProjectionCoordinator.completeCapture(ScreenshotResult.Failed("service destroyed"))
        }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        private const val CHANNEL_ID = "yinyang_projection"
        private const val NOTIFICATION_ID = 1
        private const val CAPTURE_TIMEOUT_MS = 15000L
    }
}
