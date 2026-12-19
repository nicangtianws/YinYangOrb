package top.himenosena.yinyangorb.core.session

import top.himenosena.yinyangorb.core.capture.CaptureNode
import top.himenosena.yinyangorb.core.orb.NavigationIntent
import top.himenosena.yinyangorb.core.orb.ReboundParams
import top.himenosena.yinyangorb.core.shot.CropRect
import top.himenosena.yinyangorb.core.shot.OcrRecognizer
import top.himenosena.yinyangorb.core.shot.ReleaseItem
import top.himenosena.yinyangorb.core.shot.ScreenshotPath
import top.himenosena.yinyangorb.platform.port.AimLayerState
import top.himenosena.yinyangorb.platform.port.BallLayout
import top.himenosena.yinyangorb.platform.port.CapturePort
import top.himenosena.yinyangorb.platform.port.ImageData
import top.himenosena.yinyangorb.platform.port.NodeReadResult
import top.himenosena.yinyangorb.platform.port.OrbVisualState
import top.himenosena.yinyangorb.platform.port.ResultAction
import top.himenosena.yinyangorb.platform.port.ResultPanelViewState
import top.himenosena.yinyangorb.platform.port.SaveResult
import top.himenosena.yinyangorb.platform.port.ScreenshotResult
import top.himenosena.yinyangorb.platform.port.SelectionLayerState
import top.himenosena.yinyangorb.platform.port.StoragePort
import top.himenosena.yinyangorb.platform.port.SystemCapabilities
import top.himenosena.yinyangorb.platform.port.ToastKey
import top.himenosena.yinyangorb.platform.port.WindowEventListeners
import top.himenosena.yinyangorb.platform.port.WindowPort

class FakeCapturePort(
    var caps: SystemCapabilities = SystemCapabilities(
        sdkInt = 36,
        hasAccessibilityScreenshot = true,
        screenWidthDp = 1000f,
        screenHeightDp = 2000f,
        statusBarInsetDp = 24f,
        gestureBottomInsetDp = 24f,
        ownPackageName = "top.himenosena.yinyangorb"
    )
) : CapturePort {
    var nodes: List<CaptureNode> = emptyList()
    var protectedPage: Boolean = false
    val screenshotResults: ArrayDeque<ScreenshotResult> = ArrayDeque()
    var defaultScreenshot: ScreenshotResult =
        ScreenshotResult.Success(ImageData(ByteArray(16) { 1 }, 1000, 2000))
    val ocrResults: ArrayDeque<String> = ArrayDeque()
    var defaultOcr: String = ""

    var readCount = 0
    val capturedPaths = mutableListOf<ScreenshotPath>()
    val ocrCalls = mutableListOf<OcrRecognizer>()
    val navCalls = mutableListOf<NavigationIntent>()
    val copyCalls = mutableListOf<Pair<String?, ImageData?>>()
    val releaseCalls = mutableListOf<List<ReleaseItem>>()
    val cropCalls = mutableListOf<Pair<ImageData, CropRect>>()
    val tapThroughCalls = mutableListOf<Pair<Float, Float>>()
    var tapThroughResult: Boolean = true
    var onTapThrough: (() -> Unit)? = null

    override fun capabilities(): SystemCapabilities = caps

    override fun readNodes(): NodeReadResult {
        readCount++
        return NodeReadResult(nodes, protectedPage)
    }

    override suspend fun captureScreenshot(path: ScreenshotPath): ScreenshotResult {
        capturedPaths += path
        return if (screenshotResults.isNotEmpty()) screenshotResults.removeFirst() else defaultScreenshot
    }

    override fun cropImage(image: ImageData, crop: CropRect): ImageData {
        cropCalls += image to crop
        return ImageData(byteArrayOf(9, 8, 7, 6), crop.width, crop.height)
    }

    override suspend fun recognizeText(image: ImageData, recognizer: OcrRecognizer): String {
        ocrCalls += recognizer
        return if (ocrResults.isNotEmpty()) ocrResults.removeFirst() else defaultOcr
    }

    override fun performNavigation(intent: NavigationIntent) {
        navCalls += intent
    }

    override suspend fun dispatchTapThrough(xDp: Float, yDp: Float): Boolean {
        tapThroughCalls += xDp to yDp
        onTapThrough?.invoke()
        return tapThroughResult
    }

    override fun copyToClipboard(text: String?, image: ImageData?) {
        copyCalls += text to image
    }

    override fun releaseSessionResources(items: List<ReleaseItem>) {
        releaseCalls += items
    }
}

class FakeWindowPort : WindowPort {
    var listeners: WindowEventListeners = WindowEventListeners()
    var resultHandler: ((ResultAction) -> Unit)? = null

    var ballLayout: BallLayout? = null
    var ballVisual: OrbVisualState = OrbVisualState()
    var ballShown: Boolean = false
    var ballHidden: Boolean = false
    var ballLayoutUpdates: Int = 0
    var ballReboundCalls: Int = 0
    var lastReboundTarget: BallLayout? = null
    var lastReboundParams: ReboundParams? = null

    var aimVisible: Boolean = false
    var aimCalls: Int = 0
    var lastAim: AimLayerState? = null
    var hideAimCalls: Int = 0

    var selectionVisible: Boolean = false
    var selectionCalls: Int = 0
    var lastSelection: SelectionLayerState? = null
    var hideSelectionCalls: Int = 0

    var resultVisible: Boolean = false
    var resultShowCalls: Int = 0
    var lastResult: ResultPanelViewState? = null
    var hideResultCalls: Int = 0
    var overlappingResultViolation: Boolean = false

    val toasts = mutableListOf<ToastKey>()
    var hapticCalls: Int = 0
    var ballTouchableState: Boolean = true
    val ballTouchableHistory: MutableList<Boolean> = mutableListOf()

    override fun setEventListeners(listeners: WindowEventListeners) {
        this.listeners = listeners
    }

    override fun setResultActionHandler(handler: ((ResultAction) -> Unit)?) {
        this.resultHandler = handler
    }

    override fun showBall(layout: BallLayout, visual: OrbVisualState) {
        ballShown = true
        ballHidden = false
        ballLayout = layout
        ballVisual = visual
    }

    override fun updateBallLayout(layout: BallLayout) {
        ballLayout = layout
        ballLayoutUpdates++
    }

    override fun updateBallVisual(visual: OrbVisualState) {
        ballVisual = visual
    }

    override fun reboundBall(target: BallLayout, params: ReboundParams) {
        ballReboundCalls++
        lastReboundTarget = target
        lastReboundParams = params
        ballLayout = target
    }

    override fun hideBall() {
        ballHidden = true
    }

    override fun setBallTouchable(touchable: Boolean) {
        ballTouchableState = touchable
        ballTouchableHistory += touchable
    }

    var ballAlphaValue: Float = 1f
    override fun setBallAlpha(alpha: Float) {
        ballAlphaValue = alpha
    }

    override fun showAim(state: AimLayerState) {
        aimCalls++
        aimVisible = state.visible
        lastAim = state
    }

    override fun hideAim() {
        hideAimCalls++
        aimVisible = false
    }

    override fun updateSelection(state: SelectionLayerState) {
        selectionCalls++
        selectionVisible = state.visible
        lastSelection = state
    }

    override fun hideSelection() {
        hideSelectionCalls++
        selectionVisible = false
    }

    override fun showResult(state: ResultPanelViewState) {
        if (resultVisible) overlappingResultViolation = true
        resultShowCalls++
        resultVisible = true
        lastResult = state
    }

    override fun hideResult() {
        hideResultCalls++
        resultVisible = false
    }

    override fun hideAllTransient() {
        hideAim()
        hideSelection()
        hideResult()
    }

    override fun showToast(key: ToastKey) {
        toasts += key
    }

    override fun hapticFeedback() {
        hapticCalls++
    }

    fun fireOutsideTouch() = listeners.onOutsideTouch()

    fun fireForegroundChanged(pkg: String?) = listeners.onForegroundChanged(pkg)
}

class FakeStoragePort : StoragePort {
    var cacheResult: String? = "cache_key"
    var saveResult: SaveResult = SaveResult.Success
    var permission: Boolean = true
    var saveFolderUri: String? = null
    val saveFolderHistory = mutableListOf<String?>()

    val cachedImages = mutableListOf<ImageData>()
    val savedCalls = mutableListOf<Pair<ImageData, String?>>()
    val deletedKeys = mutableListOf<String?>()
    var clearUnsavedCalls: Int = 0

    override fun setSaveFolder(uri: String?) {
        saveFolderUri = uri
        saveFolderHistory += uri
    }

    override suspend fun cacheScreenshot(image: ImageData): String? {
        cachedImages += image
        return cacheResult
    }

    override suspend fun saveScreenshot(image: ImageData, cacheKey: String?): SaveResult {
        savedCalls += image to cacheKey
        return saveResult
    }

    override fun deleteCached(cacheKey: String?) {
        deletedKeys += cacheKey
    }

    override fun clearUnsavedCache() {
        clearUnsavedCalls++
    }

    override fun hasStoragePermission(): Boolean = permission
}
