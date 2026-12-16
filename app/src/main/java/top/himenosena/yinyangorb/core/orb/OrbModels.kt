package top.himenosena.yinyangorb.core.orb

import top.himenosena.yinyangorb.core.common.RectD
import top.himenosena.yinyangorb.core.common.Thresholds
import top.himenosena.yinyangorb.core.settings.EdgeSide
import top.himenosena.yinyangorb.core.settings.OrbVerticalPosition
import top.himenosena.yinyangorb.core.settings.SettingsSanitizer
import top.himenosena.yinyangorb.core.settings.SettingsSnapshot

/** 屏幕几何与会避让用的系统栏 inset（dp）。 */
data class ScreenMetrics(
    val widthDp: Float,
    val heightDp: Float,
    val statusBarInsetDp: Float = 0f,
    val gestureBottomInsetDp: Float = 0f
)

/**
 * 球的显示几何（dp）。使用自定义值类型，禁止 Android Rect。
 *
 * 半隐藏时球的外侧边缘贴住屏幕边缘：右侧 cx = W + r - visibleWidth，左侧 cx = visibleWidth - r。
 * 呼出态 visibleWidth = 球径，球完整可见且贴边（右侧 cx = W - r，左侧 cx = r）。
 */
data class OrbGeometry(
    val centerXDp: Float,
    val centerYDp: Float,
    val diameterDp: Float,
    val visibleWidthDp: Float,
    val expanded: Boolean,
    val side: EdgeSide,
    val screenWidthDp: Float,
    val screenHeightDp: Float
) {
    val radiusDp: Float get() = diameterDp / 2f

    /** 球在屏幕内的可见矩形。 */
    val visibleRect: RectD
        get() = RectD(
            left = centerXDp - radiusDp,
            top = centerYDp - radiusDp,
            right = centerXDp + radiusDp,
            bottom = centerYDp + radiusDp
        ).clipTo(0f, 0f, screenWidthDp, screenHeightDp)

    /** 球窗口（未裁剪）矩形。 */
    val windowRect: RectD
        get() = RectD(
            left = centerXDp - radiusDp,
            top = centerYDp - radiusDp,
            right = centerXDp + radiusDp,
            bottom = centerYDp + radiusDp
        )

    /**
     * 触控热区：可见球体四周扩展 12dp 死区，贴边侧再向屏内延伸 8dp，
     * 与手势排除矩形一致；保证整个球体与屏幕边缘球位置可按下，且不留系统排除但应用不接收的空白带。
     */
    val hitZoneRect: RectD
        get() {
            val visible = visibleRect
            if (visible.isEmpty) return RectD.EMPTY
            var left = visible.left - Thresholds.DEAD_ZONE_DP
            var top = visible.top - Thresholds.DEAD_ZONE_DP
            var right = visible.right + Thresholds.DEAD_ZONE_DP
            var bottom = visible.bottom + Thresholds.DEAD_ZONE_DP
            when (side) {
                EdgeSide.RIGHT -> left -= Thresholds.EXCLUSION_EXTENSION_DP
                EdgeSide.LEFT -> right += Thresholds.EXCLUSION_EXTENSION_DP
            }
            left = left.coerceIn(0f, screenWidthDp)
            right = right.coerceIn(0f, screenWidthDp)
            top = top.coerceIn(0f, screenHeightDp)
            bottom = bottom.coerceIn(0f, screenHeightDp)
            return RectD(left, top, right, bottom)
        }

    fun hitZoneContains(xDp: Float, yDp: Float): Boolean {
        val zone = hitZoneRect
        if (zone.isEmpty) return false
        return xDp >= zone.left && xDp <= zone.right && yDp >= zone.top && yDp <= zone.bottom
    }
}

object OrbGeometryCalculator {
    fun compute(
        snapshot: SettingsSnapshot,
        screen: ScreenMetrics,
        expanded: Boolean = false
    ): OrbGeometry {
        val sizePercent = SettingsSanitizer.sizePercent(snapshot.sizePercent)
        val ratioPercent = SettingsSanitizer.ratioPercent(snapshot.ratioPercent)
        val diameter = Thresholds.BASE_ORB_DP * sizePercent / 100f
        val radius = diameter / 2f
        val restVisible = diameter * ratioPercent / 100f
        val visible = if (expanded) diameter else restVisible
        val centerX = when (snapshot.side) {
            EdgeSide.RIGHT -> screen.widthDp + radius - visible
            EdgeSide.LEFT -> visible - radius
        }
        val centerY = OrbVerticalPosition.centerYDp(
            slot = snapshot.height,
            screenHeightDp = screen.heightDp,
            radiusDp = radius,
            statusBarInsetDp = screen.statusBarInsetDp,
            gestureInsetDp = screen.gestureBottomInsetDp
        )
        return OrbGeometry(
            centerXDp = centerX,
            centerYDp = centerY,
            diameterDp = diameter,
            visibleWidthDp = visible,
            expanded = expanded,
            side = snapshot.side,
            screenWidthDp = screen.widthDp,
            screenHeightDp = screen.heightDp
        )
    }
}

/** 失焦三源。 */
enum class FocusLossSource {
    OUTSIDE_TOUCH,
    FOREGROUND_CHANGED,
    INACTIVITY_TIMEOUT
}

/** 呼出态控制器：点击半隐藏球展开，失焦幂等回落到设置比例。 */
class OrbRevealController {
    var expanded: Boolean = false
        private set

    /** 点击半隐藏球 → 展开；已完整显示或已展开时无动作。返回是否发生变化。 */
    fun onClick(snapshot: SettingsSnapshot): Boolean {
        if (!expanded && snapshot.isHalfHidden) {
            expanded = true
            return true
        }
        return false
    }

    /** 失焦：已展开则回到设置比例，否则无副作用（幂等）。 */
    fun onFocusLost(@Suppress("UNUSED_PARAMETER") source: FocusLossSource): Boolean {
        if (expanded) {
            expanded = false
            return true
        }
        return false
    }

    fun reset() {
        expanded = false
    }
}

/** 回弹触发路径。 */
enum class ReboundTrigger { GESTURE_END, CAPTURE_END, SELECTION_END, CANCEL }

/** 回弹动画参数：统一 200ms，PathInterpolator(0.2, 0, 0, 1)。 */
data class ReboundParams(
    val durationMs: Long,
    val controlX1: Float,
    val controlY1: Float,
    val controlX2: Float,
    val controlY2: Float
)

object OrbRebound {
    val PARAMS = ReboundParams(
        durationMs = Thresholds.REBOUND_DURATION_MS,
        controlX1 = Thresholds.REBOUND_CONTROL_X1,
        controlY1 = Thresholds.REBOUND_CONTROL_Y1,
        controlX2 = Thresholds.REBOUND_CONTROL_X2,
        controlY2 = Thresholds.REBOUND_CONTROL_Y2
    )

    fun paramsFor(@Suppress("UNUSED_PARAMETER") trigger: ReboundTrigger): ReboundParams = PARAMS
}
