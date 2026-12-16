package top.himenosena.yinyangorb.platform.port

import top.himenosena.yinyangorb.core.capture.CaptureNode
import top.himenosena.yinyangorb.core.orb.NavigationIntent
import top.himenosena.yinyangorb.core.shot.CropRect
import top.himenosena.yinyangorb.core.shot.OcrRecognizer
import top.himenosena.yinyangorb.core.shot.ReleaseItem
import top.himenosena.yinyangorb.core.shot.ScreenshotPath

/** 采集端口：节点读取、截图执行、OCR 执行、导航与系统能力信息。 */
interface CapturePort {
    fun capabilities(): SystemCapabilities

    fun readNodes(): NodeReadResult

    suspend fun captureScreenshot(path: ScreenshotPath): ScreenshotResult

    fun cropImage(image: ImageData, crop: CropRect): ImageData

    suspend fun recognizeText(image: ImageData, recognizer: OcrRecognizer): String

    fun performNavigation(intent: NavigationIntent)

    /** 点击穿透：把一次点击事件转发给悬浮球下层应用（无障碍手势注入）；返回是否成功派发。 */
    suspend fun dispatchTapThrough(xDp: Float, yDp: Float): Boolean

    fun copyToClipboard(text: String?, image: ImageData?)

    /** 会话结束时消费释放清单（模型、位图、VirtualDisplay 句柄）。 */
    fun releaseSessionResources(items: List<ReleaseItem>)
}

data class SystemCapabilities(
    val sdkInt: Int,
    val hasAccessibilityScreenshot: Boolean,
    val screenWidthDp: Float,
    val screenHeightDp: Float,
    val statusBarInsetDp: Float,
    val gestureBottomInsetDp: Float,
    val ownPackageName: String
)

data class NodeReadResult(
    val nodes: List<CaptureNode>,
    val protectedPage: Boolean = false
)

sealed interface ScreenshotResult {
    data class Success(val image: ImageData) : ScreenshotResult
    data object Denied : ScreenshotResult
    data class Failed(val reason: String? = null) : ScreenshotResult
}
