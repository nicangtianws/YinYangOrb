package top.himenosena.yinyangorb.core.orb

import kotlin.math.atan2
import kotlin.math.hypot
import top.himenosena.yinyangorb.core.common.Thresholds
import top.himenosena.yinyangorb.core.settings.EdgeSide

/** 快捷手势与瞄准取词的分界模式。 */
enum class DragMode { QUICK_GESTURE, AIM_CAPTURE }

/** 四向扇区。 */
enum class GestureSector { UP, DOWN, LEFT, RIGHT }

/** 导航意图（只输出，不执行）。 */
enum class NavigationIntent {
    BACK,      // 系统返回
    HOME,      // 回桌面 / 主页
    RECENTS,   // 最近任务
    OPEN_APP,  // 打开本应用主页
    NONE       // 无操作
}

/** 一次按下-移动-抬起的结果。 */
sealed interface PressOutcome {
    data object Click : PressOutcome
    data object LongPress : PressOutcome
    data class Drag(val mode: DragMode, val totalDxDp: Float, val totalDyDp: Float) : PressOutcome
    data object None : PressOutcome
}

/**
 * 按下轨迹判定。
 *
 * - 死区为绝对 dp（默认 12dp），不随球尺寸缩放；落点在死区内才被本追踪器接管。
 * - 首次移出死区时：按下到该时刻 <500ms 进入快捷手势，≥500ms 直接进入瞄准取词；
 *   快捷手势已开始拖动后，若持续按住/拖动累计满 500ms，则升级为瞄准取词，之后不翻转。
 * - 未移出死区即抬起：<500ms 点击，≥500ms 长按。
 */
class OrbPressTracker(
    private val deadZoneDp: Float = Thresholds.DEAD_ZONE_DP
) {
    var mode: DragMode? = null
        private set

    var isTracking: Boolean = false
        private set

    private var downXDp: Float = 0f
    private var downYDp: Float = 0f
    private var downTimeMs: Long = 0L

    fun onDown(pointerXDp: Float, pointerYDp: Float, ballCenterXDp: Float, ballCenterYDp: Float, timeMs: Long): Boolean {
        val distance = hypot(pointerXDp - ballCenterXDp, pointerYDp - ballCenterYDp)
        if (distance > deadZoneDp) {
            reset()
            return false
        }
        isTracking = true
        mode = null
        downXDp = pointerXDp
        downYDp = pointerYDp
        downTimeMs = timeMs
        return true
    }

    /**
     * 返回当前模式（未定态时为 null）。
     * 快捷手势在拖动满 500ms 时升级为瞄准取词；已进入瞄准取词后不再改变。
     */
    fun onMove(pointerXDp: Float, pointerYDp: Float, timeMs: Long): DragMode? {
        if (!isTracking) return null
        if (mode == null) {
            val distance = hypot(pointerXDp - downXDp, pointerYDp - downYDp)
            if (distance > deadZoneDp) {
                mode = if (timeMs - downTimeMs < Thresholds.LONG_PRESS_MS) {
                    DragMode.QUICK_GESTURE
                } else {
                    DragMode.AIM_CAPTURE
                }
            }
        } else if (mode == DragMode.QUICK_GESTURE) {
            onTick(timeMs)
        }
        return mode
    }

    /** 定时检查：快捷手势拖动满 500ms 时升级为瞄准取词（无移动事件也能按时升级）。 */
    fun onTick(timeMs: Long): DragMode? {
        if (!isTracking) return null
        if (mode == DragMode.QUICK_GESTURE && timeMs - downTimeMs >= Thresholds.LONG_PRESS_MS) {
            mode = DragMode.AIM_CAPTURE
        }
        return mode
    }

    fun onUp(pointerXDp: Float, pointerYDp: Float, timeMs: Long): PressOutcome {
        if (!isTracking) return PressOutcome.None
        onMove(pointerXDp, pointerYDp, timeMs)
        val currentMode = mode
        val outcome: PressOutcome = if (currentMode == null) {
            if (timeMs - downTimeMs < Thresholds.LONG_PRESS_MS) PressOutcome.Click else PressOutcome.LongPress
        } else {
            PressOutcome.Drag(currentMode, pointerXDp - downXDp, pointerYDp - downYDp)
        }
        reset()
        return outcome
    }

    fun onCancel() {
        reset()
    }

    private fun reset() {
        isTracking = false
        mode = null
    }
}

/**
 * 手势扇区与动作映射。
 *
 * 以球心为原点、屏幕右为 x 正、屏幕上为 y 正：
 * 上/下各 ±30°（共 60°），左/右各 ±60°（共 120°）。
 * 边界归属：60°/120° 归上，240°/300° 归下，其余左/右（含 30°、150° 落在左/右）。
 *
 * 阈值：上下位移 >100dp 才触发；水平向内位移 <100dp 返回、≥100dp 回桌面；
 * 贴边左侧时左右扇区互换（向外扇区无操作）。
 */
object OrbGestureClassifier {
    private const val EPS = 0.001

    fun sectorOf(dxDp: Float, dyDp: Float): GestureSector? {
        if (dxDp == 0f && dyDp == 0f) return null
        var angle = Math.toDegrees(atan2((-dyDp).toDouble(), dxDp.toDouble()))
        if (angle < 0.0) angle += 360.0
        return when {
            angle >= 60.0 - EPS && angle <= 120.0 + EPS -> GestureSector.UP
            angle >= 240.0 - EPS && angle <= 300.0 + EPS -> GestureSector.DOWN
            angle > 120.0 + EPS && angle < 240.0 - EPS -> GestureSector.LEFT
            else -> GestureSector.RIGHT
        }
    }

    fun classify(dxDp: Float, dyDp: Float, side: EdgeSide): NavigationIntent {
        val sector = sectorOf(dxDp, dyDp) ?: return NavigationIntent.NONE
        val distance = hypot(dxDp, dyDp)
        return when (sector) {
            GestureSector.UP ->
                if (distance > Thresholds.GESTURE_DISTANCE_DP) NavigationIntent.OPEN_APP else NavigationIntent.NONE
            GestureSector.DOWN ->
                if (distance > Thresholds.GESTURE_DISTANCE_DP) NavigationIntent.RECENTS else NavigationIntent.NONE
            GestureSector.LEFT, GestureSector.RIGHT -> {
                val inward = when (side) {
                    EdgeSide.RIGHT -> sector == GestureSector.LEFT
                    EdgeSide.LEFT -> sector == GestureSector.RIGHT
                }
                if (!inward) {
                    NavigationIntent.NONE
                } else if (distance < Thresholds.GESTURE_DISTANCE_DP) {
                    NavigationIntent.BACK
                } else {
                    NavigationIntent.HOME
                }
            }
        }
    }
}
