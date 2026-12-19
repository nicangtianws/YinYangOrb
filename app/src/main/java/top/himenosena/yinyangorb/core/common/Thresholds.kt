package top.himenosena.yinyangorb.core.common

/**
 * 唯一阈值常量表（R2）。
 *
 * 所有业务阈值、档位与动画参数只在本文件出现，其他模块只许引用，不得另写字面量。
 */
object Thresholds {
    // 交互阈值
    const val DEAD_ZONE_DP: Float = 12f
    const val LONG_PRESS_MS: Long = 500L
    const val AIM_TO_CAPTURE_MS: Long = 500L
    const val AIM_TO_SELECT_MS: Long = 2000L
    const val SELECT_MOVE_DP: Float = 10f
    const val SELECT_MIN_DP: Float = 10f
    const val GESTURE_DISTANCE_DP: Float = 100f
    const val CAPTURE_THROTTLE_MS: Long = 150L
    const val REVEAL_TIMEOUT_MS: Long = 3000L

    // 回弹动画
    const val REBOUND_DURATION_MS: Long = 200L
    const val REBOUND_CONTROL_X1: Float = 0.2f
    const val REBOUND_CONTROL_Y1: Float = 0f
    const val REBOUND_CONTROL_X2: Float = 0f
    const val REBOUND_CONTROL_Y2: Float = 1f

    // 取词几何
    const val CROSSHAIR_OFFSET_DP: Float = 20f
    const val CROSSHAIR_SIZE_DP: Float = 10f
    const val CROSSHAIR_EDGE_ZONE_DP: Float = 100f

    // 窗口与手势排除
    const val EXCLUSION_EXTENSION_DP: Float = 8f
    const val EXCLUSION_MAX_DP: Float = 200f
    const val BALL_WINDOW_PADDING_DP: Float = DEAD_ZONE_DP + EXCLUSION_EXTENSION_DP

    // 球尺寸与高度
    const val BASE_ORB_DP: Float = 50f
    const val TOP_HEIGHT_GAP_DP: Float = 12f
    const val BOTTOM_HEIGHT_GAP_DP: Float = 16f

    // 设置档位
    const val MIN_SIZE_PERCENT: Int = 80
    const val MAX_SIZE_PERCENT: Int = 160
    const val SIZE_STEP_PERCENT: Int = 20
    const val MIN_RATIO_PERCENT: Int = 40
    const val MAX_RATIO_PERCENT: Int = 100
    const val RATIO_STEP_PERCENT: Int = 10
    const val MIN_ALPHA_PERCENT: Int = 30
    const val MAX_ALPHA_PERCENT: Int = 100
    const val ALPHA_STEP_PERCENT: Int = 10

    // 表格行归并容差
    const val TABLE_ROW_TOLERANCE_DP: Float = 8f

    // 系统能力 API 断点
    const val MIN_API_MEDIA_PROJECTION_FGS: Int = 29
    const val MIN_API_ACCESSIBILITY_SCREENSHOT: Int = 30
    const val MIN_API_OVERLAY: Int = 26

    // 其他结构常量
    const val WIDE_SCREEN_DP: Float = 600f
    const val PORTRAIT_HORIZONTAL_MARGIN_DP: Float = 20f
    const val WIDE_SCREEN_WIDTH_FRACTION: Float = 0.6f
    const val RESULT_MAX_LINES: Int = 5
    const val EXCLUSION_DP_RECT_TOLERANCE: Float = 0.01f
}
