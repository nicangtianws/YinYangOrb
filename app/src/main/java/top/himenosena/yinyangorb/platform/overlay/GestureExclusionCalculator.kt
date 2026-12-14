package top.himenosena.yinyangorb.platform.overlay

import android.graphics.Rect
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import top.himenosena.yinyangorb.core.common.Thresholds
import top.himenosena.yinyangorb.core.settings.EdgeSide
import top.himenosena.yinyangorb.platform.port.BallLayout

/**
 * 手势排除矩形计算（仅 API 29+ 生效）。
 * 排除矩形 = 球窗口可见矩形 + 死区外扩 + 向屏内延伸固定距离，裁剪到屏幕且每边竖向不超过系统限额。
 * 输出为球窗口局部坐标（px）。
 */
object GestureExclusionCalculator {

    fun shouldRegister(sdkInt: Int): Boolean = sdkInt >= Thresholds.MIN_API_MEDIA_PROJECTION_FGS

    fun computeLocalRects(
        layout: BallLayout,
        screenWidthDp: Float,
        screenHeightDp: Float,
        density: Float
    ): List<Rect> {
        if (screenWidthDp <= 0f || screenHeightDp <= 0f || density <= 0f) return emptyList()
        val screenW = screenWidthDp * density
        val screenH = screenHeightDp * density
        val radiusPx = layout.diameterDp / 2f * density
        val centerX = layout.centerXDp * density
        val centerY = layout.centerYDp * density
        val padPx = Thresholds.BALL_WINDOW_PADDING_DP * density
        // 窗口含透明内边距，球本体矩形位于居中区域
        val winLeft = centerX - radiusPx - padPx
        val winTop = centerY - radiusPx - padPx
        val ballLeft = centerX - radiusPx
        val ballTop = centerY - radiusPx
        val ballRight = centerX + radiusPx
        val ballBottom = centerY + radiusPx

        val visLeft = max(ballLeft, 0f)
        val visTop = max(ballTop, 0f)
        val visRight = min(ballRight, screenW)
        val visBottom = min(ballBottom, screenH)
        if (visRight <= visLeft || visBottom <= visTop) return emptyList()

        val dead = Thresholds.DEAD_ZONE_DP * density
        val extension = Thresholds.EXCLUSION_EXTENSION_DP * density
        var left = visLeft - dead
        var top = visTop - dead
        var right = visRight + dead
        var bottom = visBottom + dead

        if (layout.side == EdgeSide.RIGHT) {
            left -= extension
        } else {
            right += extension
        }

        left = left.coerceIn(0f, screenW)
        right = right.coerceIn(0f, screenW)
        top = top.coerceIn(0f, screenH)
        bottom = bottom.coerceIn(0f, screenH)

        val maxHeight = Thresholds.EXCLUSION_MAX_DP * density
        if (bottom - top > maxHeight) {
            val center = (top + bottom) / 2f
            top = (center - maxHeight / 2f).coerceAtLeast(0f)
            bottom = (center + maxHeight / 2f).coerceAtMost(screenH)
        }
        if (right <= left || bottom <= top) return emptyList()

        return listOf(
            Rect(
                (left - winLeft).roundToInt(),
                (top - winTop).roundToInt(),
                (right - winLeft).roundToInt(),
                (bottom - winTop).roundToInt()
            )
        )
    }
}
