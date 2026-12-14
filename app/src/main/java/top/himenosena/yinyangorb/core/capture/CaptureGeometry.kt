package top.himenosena.yinyangorb.core.capture

import top.himenosena.yinyangorb.core.common.RectD
import top.himenosena.yinyangorb.core.common.Thresholds

/**
 * 十字准星几何：
 * 基准点 = 球心偏移 (-(球径/2 + 20dp), -(球径/2 + 20dp))，准星尺寸 10dp。
 * 距右/下边缘 100dp 内时按进入深度线性向屏内偏移，贴边停止；最终裁剪到屏幕内（准星完整可见）。
 */
object CaptureCrosshair {
    fun compute(
        centerXDp: Float,
        centerYDp: Float,
        diameterDp: Float,
        screenWidthDp: Float,
        screenHeightDp: Float
    ): CrosshairGeometry {
        val offset = diameterDp / 2f + Thresholds.CROSSHAIR_OFFSET_DP
        val baseX = centerXDp - offset
        val baseY = centerYDp - offset
        val rightMargin = screenWidthDp - baseX
        val bottomMargin = screenHeightDp - baseY
        val extraX = if (rightMargin < Thresholds.CROSSHAIR_EDGE_ZONE_DP) {
            Thresholds.CROSSHAIR_EDGE_ZONE_DP - rightMargin
        } else {
            0f
        }
        val extraY = if (bottomMargin < Thresholds.CROSSHAIR_EDGE_ZONE_DP) {
            Thresholds.CROSSHAIR_EDGE_ZONE_DP - bottomMargin
        } else {
            0f
        }
        val half = Thresholds.CROSSHAIR_SIZE_DP / 2f
        val maxX = maxOf(half, screenWidthDp - half)
        val maxY = maxOf(half, screenHeightDp - half)
        val x = (baseX + extraX).coerceIn(half, maxX)
        val y = (baseY + extraY).coerceIn(half, maxY)
        return CrosshairGeometry(xDp = x, yDp = y, sizeDp = Thresholds.CROSSHAIR_SIZE_DP)
    }
}

/** 目标节点红框：节点包围盒裁剪到屏幕可见区，完全出屏返回空矩形。 */
object CaptureRedBox {
    fun compute(bounds: RectD, screenWidthDp: Float, screenHeightDp: Float): RectD {
        if (screenWidthDp <= 0f || screenHeightDp <= 0f) return RectD.EMPTY
        return bounds.clipTo(0f, 0f, screenWidthDp, screenHeightDp)
    }
}
