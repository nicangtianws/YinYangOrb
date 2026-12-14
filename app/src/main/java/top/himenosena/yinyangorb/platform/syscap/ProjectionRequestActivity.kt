package top.himenosena.yinyangorb.platform.syscap

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.activity.ComponentActivity

/** 透明 Activity：承载系统投屏授权弹窗并把结果回传给 ProjectionCoordinator。 */
class ProjectionRequestActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            launchRequest()
        }
    }

    private fun launchRequest() {
        try {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            @Suppress("DEPRECATION")
            startActivityForResult(manager.createScreenCaptureIntent(), REQUEST_CODE)
        } catch (_: Throwable) {
            ProjectionCoordinator.completePermission(Activity.RESULT_CANCELED, null)
            finish()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CODE) {
            ProjectionCoordinator.completePermission(resultCode, data)
            finish()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) {
            ProjectionCoordinator.cancelPermission()
        }
    }

    companion object {
        private const val REQUEST_CODE = 7
    }
}
