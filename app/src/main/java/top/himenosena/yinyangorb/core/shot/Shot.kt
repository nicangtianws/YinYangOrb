package top.himenosena.yinyangorb.core.shot

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import top.himenosena.yinyangorb.core.common.RectD
import top.himenosena.yinyangorb.core.common.Thresholds
import top.himenosena.yinyangorb.core.settings.OcrLanguage

/** 截图路径。 */
enum class ScreenshotPath { MEDIA_PROJECTION, ACCESSIBILITY }

/** 截图路径选择：24~29 → MediaProjection；30+ → 无障碍截图（能力不可用时回落 MediaProjection）。 */
object ScreenshotPathDecider {
    fun decide(sdkInt: Int, hasAccessibilityScreenshot: Boolean): ScreenshotPath {
        return if (sdkInt >= Thresholds.MIN_API_ACCESSIBILITY_SCREENSHOT && hasAccessibilityScreenshot) {
            ScreenshotPath.ACCESSIBILITY
        } else {
            ScreenshotPath.MEDIA_PROJECTION
        }
    }
}

/**
 * 停住判定：连续 2000ms 位移 < 10dp 触发进入框选；位移 ≥ 10dp 时重设基准并重新计时。
 * 抬起由调用方 reset() 清零。
 */
class ShotIdleTracker {
    private var anchorXDp: Float = 0f
    private var anchorYDp: Float = 0f
    private var anchorTimeMs: Long = 0L
    private var started: Boolean = false

    var triggered: Boolean = false
        private set

    fun start(xDp: Float, yDp: Float, timeMs: Long) {
        anchorXDp = xDp
        anchorYDp = yDp
        anchorTimeMs = timeMs
        started = true
        triggered = false
    }

    /** 返回本次更新后是否满足停住条件（true 即进入框选）。 */
    fun update(xDp: Float, yDp: Float, timeMs: Long): Boolean {
        if (!started) {
            start(xDp, yDp, timeMs)
            return false
        }
        if (triggered) return true
        val moved = hypot(xDp - anchorXDp, yDp - anchorYDp)
        if (moved >= Thresholds.SELECT_MOVE_DP) {
            anchorXDp = xDp
            anchorYDp = yDp
            anchorTimeMs = timeMs
            return false
        }
        if (timeMs - anchorTimeMs >= Thresholds.AIM_TO_SELECT_MS) {
            triggered = true
            return true
        }
        return false
    }

    fun reset() {
        started = false
        triggered = false
    }
}

/** 框选有效性：宽或高 < 10dp 视为误触；两者均 ≥ 10dp 才截取。 */
object ShotSelection {
    fun isValid(widthDp: Float, heightDp: Float): Boolean =
        widthDp >= Thresholds.SELECT_MIN_DP && heightDp >= Thresholds.SELECT_MIN_DP

    fun normalized(startXDp: Float, startYDp: Float, endXDp: Float, endYDp: Float): RectD =
        RectD.normalized(startXDp, startYDp, endXDp, endYDp)
}

/** 裁剪像素矩形。 */
data class CropRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val isEmpty: Boolean get() = width <= 0 || height <= 0

    companion object {
        val EMPTY = CropRect(0, 0, 0, 0)
    }
}

/**
 * 框选矩形（屏幕 dp 坐标）→ 位图裁剪像素矩形。
 * 框选先裁剪到屏幕范围，再按位图/屏幕比例换算并收敛到位图边界内。
 */
object ShotCrop {
    fun compute(
        selection: RectD,
        screenWidthDp: Float,
        screenHeightDp: Float,
        bitmapWidth: Int,
        bitmapHeight: Int
    ): CropRect {
        if (screenWidthDp <= 0f || screenHeightDp <= 0f || bitmapWidth <= 0 || bitmapHeight <= 0) {
            return CropRect.EMPTY
        }
        val clipped = selection.clipTo(0f, 0f, screenWidthDp, screenHeightDp)
        if (clipped.isEmpty) return CropRect.EMPTY
        val scaleX = bitmapWidth / screenWidthDp
        val scaleY = bitmapHeight / screenHeightDp
        val left = floor(clipped.left * scaleX).toInt().coerceIn(0, bitmapWidth)
        val top = floor(clipped.top * scaleY).toInt().coerceIn(0, bitmapHeight)
        val right = ceil(clipped.right * scaleX).toInt().coerceIn(0, bitmapWidth)
        val bottom = ceil(clipped.bottom * scaleY).toInt().coerceIn(0, bitmapHeight)
        if (right <= left || bottom <= top) return CropRect.EMPTY
        return CropRect(left, top, right, bottom)
    }
}

/** OCR 识别器（中/日互斥）。 */
enum class OcrRecognizer { CHINESE, JAPANESE }

object OcrRecognizerSelector {
    fun containsKana(text: String): Boolean = text.any { it.code in 0x3040..0x30FF }

    /**
     * 自动模式按假名（U+3040~U+30FF）判别；手动模式直接采用设置值，跳过扫描。
     * @param autoSampleText 自动模式下用于判别的文本（通常为中文识别器的候选结果）
     */
    fun select(setting: OcrLanguage, autoSampleText: String): OcrRecognizer = when (setting) {
        OcrLanguage.CHINESE -> OcrRecognizer.CHINESE
        OcrLanguage.JAPANESE -> OcrRecognizer.JAPANESE
        OcrLanguage.AUTO -> if (containsKana(autoSampleText)) OcrRecognizer.JAPANESE else OcrRecognizer.CHINESE
    }
}

/** 识别结果规整：逐行去首尾空白、丢弃空行、空结果归一为空串。 */
object ShotText {
    fun normalize(raw: String): String {
        if (raw.isEmpty()) return ""
        return raw.replace("\r\n", "\n").replace('\r', '\n')
            .split('\n')
            .map { it.trim { c -> c.isWhitespace() || c == '\u3000' } }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    fun normalizeLines(lines: List<String>): String = normalize(lines.joinToString("\n"))
}

/** 会话结束时统一释放的资源项。 */
enum class ReleaseItem { OCR_MODEL, BITMAP, VIRTUAL_DISPLAY }

/** 释放清单：consume() 只消费一次，再次调用为空。 */
class ReleaseChecklist(initial: Collection<ReleaseItem> = emptyList()) {
    private val items: LinkedHashSet<ReleaseItem> = LinkedHashSet(initial)

    val pendingCount: Int get() = items.size

    fun add(item: ReleaseItem) {
        items.add(item)
    }

    fun addAll(more: Collection<ReleaseItem>) {
        items.addAll(more)
    }

    fun consume(): List<ReleaseItem> {
        val out = items.toList()
        items.clear()
        return out
    }
}
