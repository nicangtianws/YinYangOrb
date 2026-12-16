package top.himenosena.yinyangorb.ui

/** 授权状态三态（无障碍在 Android 13+ 侧载时可能为受限）。 */
enum class AuthState { GRANTED, NOT_GRANTED, RESTRICTED }

/** 主页不可变状态。 */
data class HomeUiState(
    val accessibility: AuthState = AuthState.NOT_GRANTED,
    val overlayGranted: Boolean = false
)

/** 球外观渲染状态（仅渲染态）。 */
data class OrbBallUiState(
    val pressed: Boolean = false,
    val dragging: Boolean = false,
    val aiming: Boolean = false
)

/** 瞄准层渲染状态（dp）。 */
data class AimOverlayUiState(
    val visible: Boolean = false,
    val crosshairXDp: Float = 0f,
    val crosshairYDp: Float = 0f,
    val crosshairSizeDp: Float = 0f,
    val targetLeftDp: Float? = null,
    val targetTopDp: Float? = null,
    val targetRightDp: Float? = null,
    val targetBottomDp: Float? = null,
    val targetConfirmed: Boolean = false
)

/** 选区层渲染状态（dp）。 */
data class SelectionOverlayUiState(
    val visible: Boolean = false,
    val leftDp: Float = 0f,
    val topDp: Float = 0f,
    val rightDp: Float = 0f,
    val bottomDp: Float = 0f
)

/** 取词框提示类型（文案映射到 string 资源）。 */
enum class ResultHint { PROTECTED_PAGE }

/** 取词框不可变渲染状态。 */
data class ResultPanelUiState(
    val text: String = "",
    val hint: ResultHint? = null,
    val imagePng: ByteArray? = null,
    val canSave: Boolean = false,
    val saved: Boolean = false
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ResultPanelUiState) return false
        return text == other.text && hint == other.hint && canSave == other.canSave && saved == other.saved &&
            ((imagePng == null && other.imagePng == null) ||
                (imagePng != null && other.imagePng != null && imagePng.contentEquals(other.imagePng)))
    }

    override fun hashCode(): Int {
        var result = text.hashCode()
        result = 31 * result + (hint?.hashCode() ?: 0)
        result = 31 * result + (imagePng?.contentHashCode() ?: 0)
        result = 31 * result + canSave.hashCode()
        result = 31 * result + saved.hashCode()
        return result
    }
}
