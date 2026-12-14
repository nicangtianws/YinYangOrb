package top.himenosena.yinyangorb.platform.storage

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** 透明 Activity 承载 API 24~28 的存储权限申请，结果回传给挂起中的保存请求。 */
class PermissionRequestActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val permission = intent.getStringExtra(EXTRA_PERMISSION) ?: Manifest.permission.WRITE_EXTERNAL_STORAGE
        if (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
            PendingPermissionRequest.complete(true)
            finish()
            return
        }
        if (savedInstanceState == null) {
            requestPermissions(arrayOf(permission), REQUEST_CODE)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CODE) {
            val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            PendingPermissionRequest.complete(granted)
            finish()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) {
            PendingPermissionRequest.complete(false)
        }
    }

    companion object {
        const val EXTRA_PERMISSION = "extra_permission"
        private const val REQUEST_CODE = 41
    }
}

object PendingPermissionRequest {
    private var pending: CompletableDeferred<Boolean>? = null

    suspend fun request(context: Context, permission: String): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        pending = deferred
        return try {
            val intent = Intent(context, PermissionRequestActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(PermissionRequestActivity.EXTRA_PERMISSION, permission)
            context.startActivity(intent)
            withTimeoutOrNull(TIMEOUT_MS) { deferred.await() } ?: false
        } catch (_: Throwable) {
            false
        } finally {
            if (pending === deferred) pending = null
        }
    }

    fun complete(granted: Boolean) {
        pending?.complete(granted)
    }

    private const val TIMEOUT_MS = 60000L
}
