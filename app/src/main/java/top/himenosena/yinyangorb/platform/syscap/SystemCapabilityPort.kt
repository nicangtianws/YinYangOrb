package top.himenosena.yinyangorb.platform.syscap

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Path
import android.os.Build
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import top.himenosena.yinyangorb.core.orb.NavigationIntent
import top.himenosena.yinyangorb.core.shot.CropRect
import top.himenosena.yinyangorb.core.shot.OcrRecognizer
import top.himenosena.yinyangorb.core.shot.ReleaseItem
import top.himenosena.yinyangorb.core.shot.ScreenshotPath
import top.himenosena.yinyangorb.platform.port.CapturePort
import top.himenosena.yinyangorb.platform.port.ImageData
import top.himenosena.yinyangorb.platform.port.NodeReadResult
import top.himenosena.yinyangorb.platform.port.ScreenshotResult
import top.himenosena.yinyangorb.platform.port.SystemCapabilities

/** MD-7 系统能力适配：节点读取、截图执行、OCR 执行、导航动作执行。 */
class SystemCapabilityPort(
    private val service: OrbAccessibilityService,
    private val ocrEngine: OcrEngine = MlKitOcrEngine()
) : CapturePort {

    private var ocrUsed = false

    override fun capabilities(): SystemCapabilities {
        val density = service.resources.displayMetrics.density.coerceAtLeast(0.1f)
        var widthDp: Float
        var heightDp: Float
        var statusDp = 0f
        var gestureBottomDp = 0f
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val wm = service.getSystemService(WindowManager::class.java)
            val metrics = wm.currentWindowMetrics
            val bounds = metrics.bounds
            widthDp = bounds.width() / density
            heightDp = bounds.height() / density
            val insets = metrics.windowInsets
            val statusPx = insets.getInsets(WindowInsets.Type.statusBars()).top
            val gesturePx = insets.getInsets(WindowInsets.Type.systemGestures()).bottom
            val navPx = insets.getInsets(WindowInsets.Type.navigationBars()).bottom
            statusDp = statusPx / density
            gestureBottomDp = maxOf(gesturePx, navPx) / density
        } else {
            val dm = service.resources.displayMetrics
            widthDp = dm.widthPixels / density
            heightDp = dm.heightPixels / density
            statusDp = statusBarHeightDp(density)
            gestureBottomDp = 0f
        }
        return SystemCapabilities(
            sdkInt = Build.VERSION.SDK_INT,
            hasAccessibilityScreenshot = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
            screenWidthDp = widthDp,
            screenHeightDp = heightDp,
            statusBarInsetDp = statusDp,
            gestureBottomInsetDp = gestureBottomDp,
            ownPackageName = service.packageName
        )
    }

    private fun statusBarHeightDp(density: Float): Float {
        return try {
            val resId = service.resources.getIdentifier("status_bar_height", "dimen", "android")
            if (resId > 0) service.resources.getDimensionPixelSize(resId) / density else 0f
        } catch (_: Throwable) {
            0f
        }
    }

    override fun readNodes(): NodeReadResult {
        return try {
            val root: AccessibilityNodeInfo? = service.rootInActiveWindow
            if (root == null) {
                return NodeReadResult(
                    nodes = emptyList(),
                    protectedPage = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                )
            }
            val density = service.resources.displayMetrics.density.coerceAtLeast(0.1f)
            val nodes = try {
                AccessibilityNodeReader(density).read(root)
            } finally {
                try {
                    root.recycle()
                } catch (_: Throwable) {
                }
            }
            NodeReadResult(nodes = nodes, protectedPage = false)
        } catch (_: Throwable) {
            NodeReadResult(
                nodes = emptyList(),
                protectedPage = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
            )
        }
    }

    override suspend fun captureScreenshot(path: ScreenshotPath): ScreenshotResult {
        return when (path) {
            ScreenshotPath.ACCESSIBILITY -> captureAccessibilityScreenshot()
            ScreenshotPath.MEDIA_PROJECTION -> captureMediaProjection()
        }
    }

    private suspend fun captureAccessibilityScreenshot(): ScreenshotResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return ScreenshotResult.Failed("accessibility screenshot requires API 30+")
        }
        return withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { continuation ->
                try {
                    service.takeScreenshot(
                        android.view.Display.DEFAULT_DISPLAY,
                        service.mainExecutor,
                        object : AccessibilityService.TakeScreenshotCallback {
                            override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                                val result = try {
                                    val buffer = screenshot.hardwareBuffer
                                    val wrapped = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                                    if (wrapped == null) {
                                        buffer.close()
                                        ScreenshotResult.Failed("wrap hardware buffer failed")
                                    } else {
                                        val software = wrapped.copy(Bitmap.Config.ARGB_8888, false)
                                        buffer.close()
                                        try {
                                            wrapped.recycle()
                                        } catch (_: Throwable) {
                                        }
                                        if (software == null) {
                                            ScreenshotResult.Failed("copy bitmap failed")
                                        } else {
                                            val bytes = ByteArrayOutputStream().use { out ->
                                                software.compress(Bitmap.CompressFormat.PNG, 90, out)
                                                out.toByteArray()
                                            }
                                            val data = ImageData(bytes, software.width, software.height)
                                            software.recycle()
                                            ScreenshotResult.Success(data)
                                        }
                                    }
                                } catch (t: Throwable) {
                                    ScreenshotResult.Failed(t.message)
                                }
                                if (continuation.isActive) continuation.resume(result)
                            }

                            override fun onFailure(errorCode: Int) {
                                if (continuation.isActive) {
                                    continuation.resume(ScreenshotResult.Failed("screenshot error $errorCode"))
                                }
                            }
                        }
                    )
                } catch (t: Throwable) {
                    if (continuation.isActive) continuation.resume(ScreenshotResult.Failed(t.message))
                }
            }
        }
    }

    private suspend fun captureMediaProjection(): ScreenshotResult {
        val permission = ProjectionCoordinator.requestPermission(service)
            ?: return ScreenshotResult.Denied
        return ProjectionCoordinator.captureViaService(service, permission)
    }

    override fun cropImage(image: ImageData, crop: CropRect): ImageData {
        if (crop.isEmpty) return image
        val source = BitmapFactory.decodeByteArray(image.bytes, 0, image.bytes.size)
            ?: return image
        return try {
            val safeLeft = crop.left.coerceIn(0, source.width - 1)
            val safeTop = crop.top.coerceIn(0, source.height - 1)
            val safeRight = crop.right.coerceIn(safeLeft + 1, source.width)
            val safeBottom = crop.bottom.coerceIn(safeTop + 1, source.height)
            val cropped = Bitmap.createBitmap(source, safeLeft, safeTop, safeRight - safeLeft, safeBottom - safeTop)
            val bytes = ByteArrayOutputStream().use { out ->
                cropped.compress(Bitmap.CompressFormat.PNG, 90, out)
                out.toByteArray()
            }
            val result = ImageData(bytes, cropped.width, cropped.height)
            if (cropped !== source) cropped.recycle()
            result
        } catch (_: Throwable) {
            image
        } finally {
            try {
                source.recycle()
            } catch (_: Throwable) {
            }
        }
    }

    override suspend fun recognizeText(image: ImageData, recognizer: OcrRecognizer): String {
        ocrUsed = true
        return ocrEngine.recognize(image, recognizer)
    }

    override fun performNavigation(intent: NavigationIntent) {
        when (intent) {
            NavigationIntent.BACK -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            NavigationIntent.HOME -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            NavigationIntent.RECENTS -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
            NavigationIntent.OPEN_APP -> {
                val launch = service.packageManager.getLaunchIntentForPackage(service.packageName)
                    ?: return
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                runCatching { service.startActivity(launch) }
            }
            NavigationIntent.NONE -> Unit
        }
    }

    override suspend fun dispatchTapThrough(xDp: Float, yDp: Float): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val density = service.resources.displayMetrics.density.coerceAtLeast(0.1f)
        val xPx = xDp * density
        val yPx = yDp * density
        return withContext(Dispatchers.Main) {
            // 等待球窗口的 NOT_TOUCHABLE 标记在输入分发器生效
            delay(TAP_SETTLE_MS)
            val path = Path().apply { moveTo(xPx, yPx) }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, TAP_DURATION_MS))
                .build()
            withTimeoutOrNull(TAP_TIMEOUT_MS) {
                suspendCancellableCoroutine { continuation ->
                    val callback = object : AccessibilityService.GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            if (continuation.isActive) continuation.resume(true)
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            if (continuation.isActive) continuation.resume(false)
                        }
                    }
                    try {
                        val dispatched = service.dispatchGesture(gesture, callback, null)
                        if (!dispatched && continuation.isActive) continuation.resume(false)
                    } catch (_: Throwable) {
                        if (continuation.isActive) continuation.resume(false)
                    }
                }
            } ?: false
        }
    }

    override fun copyToClipboard(text: String?, image: ImageData?) {
        try {
            val clipboard = service.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            if (text != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText(CLIP_LABEL, text))
                return
            }
            if (image != null) {
                val dir = File(service.cacheDir, "clipboard")
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, "clip.png")
                file.writeBytes(image.bytes)
                val uri = FileProvider.getUriForFile(service, "${service.packageName}.fileprovider", file)
                clipboard.setPrimaryClip(ClipData.newUri(service.contentResolver, CLIP_LABEL, uri))
            }
        } catch (_: Throwable) {
            // 剪贴板不可用时静默失败，不崩溃
        }
    }

    override fun releaseSessionResources(items: List<ReleaseItem>) {
        if (ReleaseItem.OCR_MODEL in items && ocrUsed) {
            ocrEngine.release()
            ocrUsed = false
        }
    }

    fun close() {
        runCatching { ocrEngine.release() }
    }

    companion object {
        private const val CLIP_LABEL = "YinYangOrb"
        private const val TAP_SETTLE_MS = 50L
        private const val TAP_DURATION_MS = 40L
        private const val TAP_TIMEOUT_MS = 500L
    }
}
