package top.himenosena.yinyangorb.platform.port

import top.himenosena.yinyangorb.core.common.RectD
import top.himenosena.yinyangorb.core.settings.EdgeSide

/** 球窗口布局（dp），由平台层换算为 px 后下发给 WindowManager。 */
data class BallLayout(
    val centerXDp: Float,
    val centerYDp: Float,
    val diameterDp: Float,
    val visibleWidthDp: Float,
    val side: EdgeSide,
    val expanded: Boolean
)

/** 球外观状态（仅渲染态，不承载业务状态）。 */
data class OrbVisualState(
    val pressed: Boolean = false,
    val dragging: Boolean = false,
    val aiming: Boolean = false
)

/** 瞄准层状态：十字准星 + 目标框（停留不足 1s 为红框，达标后橙色高亮）。 */
data class AimLayerState(
    val visible: Boolean,
    val crosshairXDp: Float,
    val crosshairYDp: Float,
    val crosshairSizeDp: Float,
    val targetRect: RectD? = null,
    val targetConfirmed: Boolean = false
)

/** 选区层状态。 */
data class SelectionLayerState(
    val visible: Boolean,
    val rect: RectD = RectD.EMPTY
)

/** 位图字节 + 尺寸（纯值类型，跨端口不传 Android Bitmap）。 */
class ImageData(
    val bytes: ByteArray,
    val width: Int,
    val height: Int
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ImageData) return false
        return width == other.width && height == other.height && bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = bytes.contentHashCode()
        result = 31 * result + width
        result = 31 * result + height
        return result
    }

    override fun toString(): String = "ImageData($width x $height, ${bytes.size} bytes)"
}

enum class PanelHint { PROTECTED_PAGE }

data class ResultPanelViewState(
    val text: String,
    val hint: PanelHint? = null,
    val image: ImageData? = null,
    val canSave: Boolean = false,
    val saved: Boolean = false
)

enum class ToastKey {
    COPIED,
    SAVED,
    SAVE_FAILED,
    NEED_STORAGE_PERMISSION,
    PROJECTION_DENIED,
    PROJECTION_FAILED
}

sealed interface ResultAction {
    data class CopyText(val selectedText: String? = null) : ResultAction
    data object CopyImage : ResultAction
    data object Save : ResultAction
    data object Close : ResultAction
    data object OutsideClick : ResultAction
}
