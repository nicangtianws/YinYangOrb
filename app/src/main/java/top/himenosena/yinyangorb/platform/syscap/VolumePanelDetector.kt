package top.himenosena.yinyangorb.platform.syscap

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityWindowInfo
import top.himenosena.yinyangorb.core.common.RectD

/** 从系统无障碍窗口列表识别音量面板窗口范围（dp）。 */
object VolumePanelDetector {
    fun detectBoundsDp(service: AccessibilityService, density: Float): RectD? {
        if (density <= 0f) return null
        val windows = try {
            service.windows
        } catch (_: Throwable) {
            null
        } ?: return null
        for (window in windows) {
            if (!isVolumePanel(window)) continue
            val rect = Rect()
            val ok = try {
                window.getBoundsInScreen(rect)
                !rect.isEmpty
            } catch (_: Throwable) {
                false
            }
            if (ok) {
                return RectD(
                    left = rect.left / density,
                    top = rect.top / density,
                    right = rect.right / density,
                    bottom = rect.bottom / density
                )
            }
        }
        return null
    }

    private fun isVolumePanel(window: AccessibilityWindowInfo): Boolean {
        val title = try {
            window.title?.toString() ?: ""
        } catch (_: Throwable) {
            ""
        }
        if (title.contains("volume", ignoreCase = true) || title.contains("音量")) return true
        val root = try {
            window.root
        } catch (_: Throwable) {
            null
        } ?: return false
        return try {
            val pkg = root.packageName?.toString() ?: ""
            val viewId = root.viewIdResourceName ?: ""
            val className = root.className?.toString() ?: ""
            pkg == "com.android.systemui" &&
                (viewId.contains("volume", ignoreCase = true) || className.contains("Volume", ignoreCase = true))
        } catch (_: Throwable) {
            false
        } finally {
            try {
                root.recycle()
            } catch (_: Throwable) {
            }
        }
    }
}
