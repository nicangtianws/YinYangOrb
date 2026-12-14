package top.himenosena.yinyangorb.platform.syscap

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import top.himenosena.yinyangorb.platform.port.ScreenshotResult

data class ProjectionPermission(
    val resultCode: Int,
    val data: Intent
)

/** 协调投屏授权 Activity 与前台服务捕获结果（仅 API 24~29 路径）。 */
object ProjectionCoordinator {
    private var pendingPermission: CompletableDeferred<ProjectionPermission?>? = null
    private var pendingCapture: CompletableDeferred<ScreenshotResult>? = null
    private var lastPermission: ProjectionPermission? = null

    suspend fun requestPermission(context: Context): ProjectionPermission? {
        val deferred = CompletableDeferred<ProjectionPermission?>()
        pendingPermission = deferred
        lastPermission = null
        return try {
            val intent = Intent(context, ProjectionRequestActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            context.startActivity(intent)
            withTimeoutOrNull(PERMISSION_TIMEOUT_MS) { deferred.await() }
        } catch (_: Throwable) {
            null
        } finally {
            if (pendingPermission === deferred) pendingPermission = null
        }
    }

    fun completePermission(resultCode: Int, data: Intent?) {
        val deferred = pendingPermission ?: return
        if (resultCode == Activity.RESULT_OK && data != null) {
            val permission = ProjectionPermission(resultCode, data)
            lastPermission = permission
            deferred.complete(permission)
        } else {
            deferred.complete(null)
        }
    }

    fun cancelPermission() {
        pendingPermission?.complete(null)
        pendingPermission = null
    }

    suspend fun captureViaService(context: Context, permission: ProjectionPermission): ScreenshotResult {
        val deferred = CompletableDeferred<ScreenshotResult>()
        pendingCapture = deferred
        return try {
            val intent = Intent(context, ProjectionService::class.java)
                .putExtra(ProjectionService.EXTRA_RESULT_CODE, permission.resultCode)
                .putExtra(ProjectionService.EXTRA_RESULT_DATA, permission.data)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            withTimeoutOrNull(CAPTURE_TIMEOUT_MS) { deferred.await() }
                ?: ScreenshotResult.Failed("projection timeout")
        } catch (_: Throwable) {
            ScreenshotResult.Failed("projection start failed")
        } finally {
            if (pendingCapture === deferred) pendingCapture = null
        }
    }

    fun completeCapture(result: ScreenshotResult) {
        pendingCapture?.complete(result)
        pendingCapture = null
    }

    private const val PERMISSION_TIMEOUT_MS = 120000L
    private const val CAPTURE_TIMEOUT_MS = 15000L
}
