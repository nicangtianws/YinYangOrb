package top.himenosena.yinyangorb.core.session

import kotlin.math.hypot
import top.himenosena.yinyangorb.core.capture.CaptureCrosshair
import top.himenosena.yinyangorb.core.capture.CaptureResolution
import top.himenosena.yinyangorb.core.capture.CaptureTargetResolver
import top.himenosena.yinyangorb.core.capture.CrosshairGeometry
import top.himenosena.yinyangorb.core.common.RectD
import top.himenosena.yinyangorb.core.common.Thresholds
import top.himenosena.yinyangorb.core.orb.DragMode
import top.himenosena.yinyangorb.core.orb.FocusLossSource
import top.himenosena.yinyangorb.core.orb.NavigationIntent
import top.himenosena.yinyangorb.core.orb.OrbGeometry
import top.himenosena.yinyangorb.core.orb.OrbGeometryCalculator
import top.himenosena.yinyangorb.core.orb.OrbGestureClassifier
import top.himenosena.yinyangorb.core.orb.OrbPressTracker
import top.himenosena.yinyangorb.core.orb.OrbRebound
import top.himenosena.yinyangorb.core.orb.OrbRevealController
import top.himenosena.yinyangorb.core.orb.PressOutcome
import top.himenosena.yinyangorb.core.orb.ReboundTrigger
import top.himenosena.yinyangorb.core.orb.ScreenMetrics
import top.himenosena.yinyangorb.core.settings.OcrLanguage
import top.himenosena.yinyangorb.core.settings.SettingsSnapshot
import top.himenosena.yinyangorb.core.shot.OcrRecognizer
import top.himenosena.yinyangorb.core.shot.OcrRecognizerSelector
import top.himenosena.yinyangorb.core.shot.ReleaseChecklist
import top.himenosena.yinyangorb.core.shot.ReleaseItem
import top.himenosena.yinyangorb.core.shot.ScreenshotPathDecider
import top.himenosena.yinyangorb.core.shot.ShotCrop
import top.himenosena.yinyangorb.core.shot.ShotIdleTracker
import top.himenosena.yinyangorb.core.shot.ShotSelection
import top.himenosena.yinyangorb.core.shot.ShotText
import top.himenosena.yinyangorb.platform.port.AimLayerState
import top.himenosena.yinyangorb.platform.port.BallLayout
import top.himenosena.yinyangorb.platform.port.CapturePort
import top.himenosena.yinyangorb.platform.port.ImageData
import top.himenosena.yinyangorb.platform.port.NodeReadResult
import top.himenosena.yinyangorb.platform.port.OrbVisualState
import top.himenosena.yinyangorb.platform.port.PanelHint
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

/** 会话七状态。 */
enum class SessionState { IDLE, PRESSED, QUICK_GESTURE, AIM_CAPTURE, SELECTING, RESULT_PANEL, RESETTING }

/** 复位触发源。 */
enum class ResetSource { ACTION_CANCEL, SCREEN_OFF, PHONE_CALL, ROTATION, SERVICE_DISCONNECT }

/** 取词框关闭原因。 */
enum class CloseReason { CLOSE_BUTTON, OUTSIDE_CLICK, FOREGROUND_CHANGED, DRAG_BALL }

/**
 * 会话编排（MD-5）：纯 Kotlin，仅通过 platform.port 接口驱动平台能力。
 * 不 import 任何 platform 实现类，不依赖 Android。
 */
class OrbSession(
    initialSettings: SettingsSnapshot,
    private val capture: CapturePort,
    private val window: WindowPort,
    private val storage: StoragePort
) {
    var stateListener: ((SessionState) -> Unit)? = null

    var state: SessionState = SessionState.IDLE
        private set(value) {
            field = value
            stateListener?.invoke(value)
        }

    var settings: SettingsSnapshot = initialSettings
        private set

    var currentResult: ResultPanelViewState? = null
        private set

    private var screen: ScreenMetrics = screenOf(capture.capabilities())
    private var restGeometry: OrbGeometry = OrbGeometryCalculator.compute(settings, screen, false)

    private val reveal = OrbRevealController()
    private val tracker = OrbPressTracker()
    private val idleTracker = ShotIdleTracker()
    private val releaseChecklist = ReleaseChecklist()

    private var pressingExpanded = false
    private var dragging = false
    private var aiming = false

    private var pressDownXDp = 0f
    private var pressDownYDp = 0f
    private var pressBaseCenterXDp = 0f
    private var pressBaseCenterYDp = 0f
    private var pressDiameterDp = 0f

    private var lastPointerXDp = 0f
    private var lastPointerYDp = 0f
    private var lastPointerTimeMs = 0L
    private var lastRevealTouchMs = 0L
    private var lastCaptureAtMs = Long.MIN_VALUE

    private var aimResolution: CaptureResolution? = null
    private var aimProtected = false
    private var lastProtectedPage = false

    // 取词停留判定（1s）：进入取词模式后保持位移 <10dp 且目标不变，达到阈值后目标框变橙、松手才取词。
    private var aimConfirmed = false
    private var aimConfirmedResolution: CaptureResolution? = null
    private var aimConfirmedProtected = false
    private var aimDwellAnchorXDp = 0f
    private var aimDwellAnchorYDp = 0f
    private var aimDwellStartMs = 0L
    private var aimDwellTargetInitialized = false
    private var aimDwellTarget: CaptureResolution? = null
    private var aimDwellProtected = false

    private var selectionStartXDp = 0f
    private var selectionStartYDp = 0f

    private var cachedImageKey: String? = null
    private var resultSaved = false

    val isExpanded: Boolean get() = reveal.expanded || pressingExpanded

    fun start() {
        screen = screenOf(capture.capabilities())
        reveal.reset()
        pressingExpanded = false
        dragging = false
        aiming = false
        aimResolution = null
        aimProtected = false
        lastProtectedPage = false
        resetAimDwell()
        lastCaptureAtMs = Long.MIN_VALUE
        cachedImageKey = null
        resultSaved = false
        currentResult = null
        releaseChecklist.consume()
        state = SessionState.IDLE
        restGeometry = idleGeometry()
        window.setEventListeners(
            WindowEventListeners(
                onOutsideTouch = { onOutsideTouch() },
                onForegroundChanged = { pkg -> onForegroundChanged(pkg) }
            )
        )
        window.showBall(layout(restGeometry), OrbVisualState())
    }

    fun refreshSystemState() {
        screen = screenOf(capture.capabilities())
        if (state == SessionState.IDLE) {
            val geo = idleGeometry()
            restGeometry = geo
            window.updateBallLayout(layout(geo))
        }
    }

    fun onSettingsChanged(snapshot: SettingsSnapshot) {
        settings = snapshot
        if (!snapshot.isHalfHidden && reveal.expanded) {
            reveal.reset()
        }
        if (state == SessionState.IDLE) {
            val geo = idleGeometry()
            restGeometry = geo
            window.updateBallLayout(layout(geo))
        }
    }

    // ---------------------------------------------------------------------
    // 指针事件
    // ---------------------------------------------------------------------

    fun onPointerDown(xDp: Float, yDp: Float, timeMs: Long): Boolean {
        if (state == SessionState.RESULT_PANEL) {
            closeResult(CloseReason.DRAG_BALL)
        }
        if (state != SessionState.IDLE) return false

        val idle = idleGeometry()
        // 半隐藏时球心可能略微在屏外，触摸判定锚点收敛到屏内最近点，保证可见部分可点按。
        val anchorX = idle.centerXDp.coerceIn(0f, screen.widthDp)
        val anchorY = idle.centerYDp.coerceIn(0f, screen.heightDp)
        if (!tracker.onDown(xDp, yDp, anchorX, anchorY, timeMs)) return false

        state = SessionState.PRESSED
        lastPointerXDp = xDp
        lastPointerYDp = yDp
        lastPointerTimeMs = timeMs
        lastRevealTouchMs = timeMs
        pressDownXDp = xDp
        pressDownYDp = yDp

        val expandedAtPress = OrbGeometryCalculator.compute(settings, screen, expanded = true)
        pressingExpanded = settings.isHalfHidden
        pressBaseCenterXDp = expandedAtPress.centerXDp
        pressBaseCenterYDp = expandedAtPress.centerYDp
        pressDiameterDp = expandedAtPress.diameterDp

        releaseChecklist.addAll(ReleaseItem.entries)

        val layoutGeo = if (pressingExpanded) expandedAtPress else idle
        window.updateBallLayout(layout(layoutGeo))
        window.updateBallVisual(OrbVisualState(pressed = true))
        window.hapticFeedback()
        return true
    }

    fun onPointerMove(xDp: Float, yDp: Float, timeMs: Long) {
        if (state != SessionState.PRESSED &&
            state != SessionState.QUICK_GESTURE &&
            state != SessionState.AIM_CAPTURE &&
            state != SessionState.SELECTING
        ) {
            return
        }
        lastPointerXDp = xDp
        lastPointerYDp = yDp
        lastPointerTimeMs = timeMs
        lastRevealTouchMs = timeMs

        when (state) {
            SessionState.PRESSED -> {
                val mode = tracker.onMove(xDp, yDp, timeMs)
                when (mode) {
                    DragMode.QUICK_GESTURE -> {
                        state = SessionState.QUICK_GESTURE
                        dragging = true
                        window.updateBallVisual(OrbVisualState(pressed = true, dragging = true))
                        moveBallWithPointer(xDp, yDp)
                    }
                    DragMode.AIM_CAPTURE -> enterAimCaptureFromGesture(xDp, yDp, timeMs)
                    null -> Unit
                }
            }
            SessionState.QUICK_GESTURE -> {
                moveBallWithPointer(xDp, yDp)
                if (tracker.onMove(xDp, yDp, timeMs) == DragMode.AIM_CAPTURE) {
                    enterAimCaptureFromGesture(xDp, yDp, timeMs)
                }
            }
            SessionState.AIM_CAPTURE -> {
                moveBallWithPointer(xDp, yDp)
                if (idleTracker.update(xDp, yDp, timeMs)) {
                    enterSelecting(xDp, yDp, timeMs)
                } else {
                    updateAim(xDp, yDp, timeMs, force = false)
                }
            }
            SessionState.SELECTING -> {
                moveBallWithPointer(xDp, yDp)
                updateSelectionFromCrosshair(xDp, yDp)
            }
            else -> Unit
        }
    }

    suspend fun onPointerUp(xDp: Float, yDp: Float, timeMs: Long) {
        lastPointerXDp = xDp
        lastPointerYDp = yDp
        lastPointerTimeMs = timeMs
        when (state) {
            SessionState.PRESSED -> {
                when (val outcome = tracker.onUp(xDp, yDp, timeMs)) {
                    PressOutcome.Click -> handleTap(timeMs)
                    PressOutcome.LongPress -> handleLongPress(timeMs)
                    is PressOutcome.Drag -> {
                        if (outcome.mode == DragMode.QUICK_GESTURE) {
                            finishQuickGesture(outcome.totalDxDp, outcome.totalDyDp)
                        } else {
                            cancelAimCapture(xDp, yDp)
                        }
                    }
                    PressOutcome.None -> Unit
                }
            }
            SessionState.QUICK_GESTURE -> {
                val outcome = tracker.onUp(xDp, yDp, timeMs)
                if (outcome is PressOutcome.Drag && outcome.mode == DragMode.AIM_CAPTURE) {
                    // 未在取词态停留满 1s，不取词，回待机
                    cancelAimCapture(xDp, yDp)
                } else {
                    finishQuickGesture(xDp - pressDownXDp, yDp - pressDownYDp)
                }
            }
            SessionState.AIM_CAPTURE -> {
                tracker.onUp(xDp, yDp, timeMs)
                updateAim(xDp, yDp, timeMs, force = false)
                if (aimConfirmed) {
                    finishAimCapture(xDp, yDp)
                } else {
                    cancelAimCapture(xDp, yDp)
                }
            }
            SessionState.SELECTING -> {
                tracker.onUp(xDp, yDp, timeMs)
                finishSelection(xDp, yDp)
            }
            else -> Unit
        }
    }

    fun onPointerCancel() {
        onSystemEvent(ResetSource.ACTION_CANCEL)
    }

    fun onTick(timeMs: Long) {
        if (state == SessionState.QUICK_GESTURE && tracker.onTick(timeMs) == DragMode.AIM_CAPTURE) {
            enterAimCaptureFromGesture(lastPointerXDp, lastPointerYDp, timeMs)
        }
        if (state == SessionState.AIM_CAPTURE) {
            if (idleTracker.update(lastPointerXDp, lastPointerYDp, timeMs)) {
                enterSelecting(lastPointerXDp, lastPointerYDp, timeMs)
            } else {
                updateAim(lastPointerXDp, lastPointerYDp, timeMs, force = false)
            }
        }
        if (reveal.expanded && state == SessionState.IDLE) {
            if (timeMs - lastRevealTouchMs >= Thresholds.REVEAL_TIMEOUT_MS) {
                focusLost(FocusLossSource.INACTIVITY_TIMEOUT)
            }
        }
    }

    // ---------------------------------------------------------------------
    // 窗口事件
    // ---------------------------------------------------------------------

    fun onOutsideTouch() {
        if (state == SessionState.RESULT_PANEL) {
            closeResult(CloseReason.OUTSIDE_CLICK)
            return
        }
        if (reveal.expanded) {
            focusLost(FocusLossSource.OUTSIDE_TOUCH)
        }
    }

    fun onForegroundChanged(packageName: String?) {
        @Suppress("UNUSED_VARIABLE")
        val pkg = packageName
        if (reveal.expanded) {
            focusLost(FocusLossSource.FOREGROUND_CHANGED)
        }
        if (state == SessionState.RESULT_PANEL) {
            closeResult(CloseReason.FOREGROUND_CHANGED)
        }
    }

    fun onSystemEvent(source: ResetSource) {
        state = SessionState.RESETTING
        tracker.onCancel()
        idleTracker.reset()
        reveal.reset()
        pressingExpanded = false
        dragging = false
        aiming = false
        aimResolution = null
        aimProtected = false
        resetAimDwell()

        window.hideAim()
        window.hideSelection()
        if (currentResult?.image != null && !resultSaved) {
            storage.deleteCached(cachedImageKey)
        }
        cachedImageKey = null
        resultSaved = false
        currentResult = null
        window.hideResult()

        screen = screenOf(capture.capabilities())
        val geo = idleGeometry()
        restGeometry = geo
        if (source == ResetSource.SERVICE_DISCONNECT) {
            window.hideBall()
        } else {
            window.reboundBall(layout(geo), OrbRebound.paramsFor(ReboundTrigger.CANCEL))
        }
        window.updateBallVisual(OrbVisualState())
        finishSessionResources()
        state = SessionState.IDLE
    }

    // ---------------------------------------------------------------------
    // 结果面板行为
    // ---------------------------------------------------------------------

    suspend fun onResultAction(action: ResultAction) {
        val current = currentResult
        when (action) {
            ResultAction.COPY_TEXT -> {
                if (state != SessionState.RESULT_PANEL) return
                capture.copyToClipboard(current?.text ?: "", null)
                window.showToast(ToastKey.COPIED)
            }
            ResultAction.COPY_IMAGE -> {
                if (state != SessionState.RESULT_PANEL) return
                val image = current?.image ?: return
                capture.copyToClipboard(null, image)
                window.showToast(ToastKey.COPIED)
            }
            ResultAction.SAVE -> {
                if (state != SessionState.RESULT_PANEL) return
                saveCurrentResult()
            }
            ResultAction.CLOSE -> closeResult(CloseReason.CLOSE_BUTTON)
            ResultAction.OUTSIDE_CLICK -> closeResult(CloseReason.OUTSIDE_CLICK)
        }
    }

    private suspend fun saveCurrentResult() {
        val current = currentResult ?: return
        val image = current.image ?: return
        when (storage.saveScreenshot(image, cachedImageKey)) {
            SaveResult.Success -> {
                storage.deleteCached(cachedImageKey)
                cachedImageKey = null
                resultSaved = true
                val updated = current.copy(saved = true)
                currentResult = updated
                window.showResult(updated)
                window.showToast(ToastKey.SAVED)
            }
            SaveResult.NoPermission -> {
                storage.deleteCached(cachedImageKey)
                cachedImageKey = null
                storage.clearUnsavedCache()
                resultSaved = false
                currentResult = null
                window.hideResult()
                window.updateBallVisual(OrbVisualState())
                finishSessionResources()
                state = SessionState.IDLE
                window.showToast(ToastKey.NEED_STORAGE_PERMISSION)
            }
            SaveResult.NoSpace, SaveResult.GalleryUnavailable -> {
                // 保留缓存与面板，允许重试
                window.showToast(ToastKey.SAVE_FAILED)
            }
        }
    }

    private fun closeResult(reason: CloseReason) {
        @Suppress("UNUSED_VARIABLE")
        val closeReason = reason
        if (state != SessionState.RESULT_PANEL) return
        val hadImage = currentResult?.image != null
        if (hadImage && !resultSaved) {
            if (cachedImageKey == null) {
                storage.clearUnsavedCache()
            } else {
                storage.deleteCached(cachedImageKey)
            }
        }
        cachedImageKey = null
        resultSaved = false
        currentResult = null
        window.hideResult()
        window.updateBallVisual(OrbVisualState())
        finishSessionResources()
        state = SessionState.IDLE
    }

    // ---------------------------------------------------------------------
    // 内部流程
    // ---------------------------------------------------------------------

    private fun handleTap(timeMs: Long) {
        val changed = reveal.onClick(settings)
        pressingExpanded = false
        dragging = false
        aiming = false
        lastRevealTouchMs = timeMs
        val geo = if (changed) {
            idleGeometry()
        } else {
            OrbGeometryCalculator.compute(settings, screen, expanded = reveal.expanded)
        }
        restGeometry = geo
        window.updateBallLayout(layout(geo))
        window.updateBallVisual(OrbVisualState())
        window.hapticFeedback()
        state = SessionState.IDLE
        finishSessionResources()
    }

    private fun handleLongPress(timeMs: Long) {
        pressingExpanded = false
        dragging = false
        aiming = false
        lastRevealTouchMs = timeMs
        val geo = idleGeometry()
        restGeometry = geo
        window.updateBallLayout(layout(geo))
        window.updateBallVisual(OrbVisualState())
        window.hapticFeedback()
        state = SessionState.IDLE
        finishSessionResources()
    }

    private fun finishQuickGesture(dxDp: Float, dyDp: Float) {
        val intent = OrbGestureClassifier.classify(dxDp, dyDp, settings.side)
        if (intent != NavigationIntent.NONE) {
            capture.performNavigation(intent)
        }
        pressingExpanded = false
        dragging = false
        aiming = false
        reveal.reset()
        val geo = idleGeometry()
        restGeometry = geo
        window.reboundBall(layout(geo), OrbRebound.paramsFor(ReboundTrigger.GESTURE_END))
        window.updateBallVisual(OrbVisualState())
        state = SessionState.IDLE
        finishSessionResources()
    }

    private fun moveBallWithPointer(xDp: Float, yDp: Float) {
        val geo = dragGeometryAt(xDp, yDp)
        window.updateBallLayout(layout(geo))
    }

    private fun enterSelecting(xDp: Float, yDp: Float, timeMs: Long) {
        state = SessionState.SELECTING
        lastPointerXDp = xDp
        lastPointerYDp = yDp
        lastPointerTimeMs = timeMs
        lastRevealTouchMs = timeMs
        aiming = false
        resetAimDwell()
        window.updateBallVisual(OrbVisualState(pressed = true, dragging = true, aiming = false))
        // 框选起点为进入截图模式时的取词定位点（准星位置），而非阴阳玉中心/手指位置。
        val crosshair = aimCrosshairAt(xDp, yDp)
        selectionStartXDp = crosshair.xDp
        selectionStartYDp = crosshair.yDp
        updateSelectionFromCrosshair(xDp, yDp)
    }

    /**
     * 截图框选期间定位准星继续随球移动（与取词模式同一套准星几何），
     * 不绘制目标红框；选区矩形由“进入截图模式时的定位点”到“当前定位点”确定。
     */
    private fun updateSelectionFromCrosshair(xDp: Float, yDp: Float) {
        val crosshair = aimCrosshairAt(xDp, yDp)
        window.showAim(
            AimLayerState(
                visible = true,
                crosshairXDp = crosshair.xDp,
                crosshairYDp = crosshair.yDp,
                crosshairSizeDp = crosshair.sizeDp,
                targetRect = null
            )
        )
        val rect = ShotSelection.normalized(selectionStartXDp, selectionStartYDp, crosshair.xDp, crosshair.yDp)
        window.updateSelection(SelectionLayerState(visible = true, rect = rect))
    }

    private fun aimCrosshairAt(xDp: Float, yDp: Float): CrosshairGeometry {
        val geo = dragGeometryAt(xDp, yDp)
        return CaptureCrosshair.compute(
            centerXDp = geo.centerXDp,
            centerYDp = geo.centerYDp,
            diameterDp = geo.diameterDp,
            screenWidthDp = screen.widthDp,
            screenHeightDp = screen.heightDp
        )
    }

    private fun enterAimCaptureFromGesture(xDp: Float, yDp: Float, timeMs: Long) {
        state = SessionState.AIM_CAPTURE
        dragging = true
        aiming = true
        idleTracker.start(xDp, yDp, timeMs)
        lastCaptureAtMs = Long.MIN_VALUE
        startAimDwell(xDp, yDp, timeMs)
        window.updateBallVisual(OrbVisualState(pressed = true, dragging = true, aiming = true))
        moveBallWithPointer(xDp, yDp)
        updateAim(xDp, yDp, timeMs, force = true)
    }

    private fun startAimDwell(xDp: Float, yDp: Float, timeMs: Long) {
        aimConfirmed = false
        aimConfirmedResolution = null
        aimConfirmedProtected = false
        aimDwellAnchorXDp = xDp
        aimDwellAnchorYDp = yDp
        aimDwellStartMs = timeMs
        aimDwellTargetInitialized = false
        aimDwellTarget = null
        aimDwellProtected = false
    }

    private fun resetAimDwell() {
        aimConfirmed = false
        aimConfirmedResolution = null
        aimConfirmedProtected = false
        aimDwellAnchorXDp = 0f
        aimDwellAnchorYDp = 0f
        aimDwellStartMs = 0L
        aimDwellTargetInitialized = false
        aimDwellTarget = null
        aimDwellProtected = false
    }

    private fun updateAim(xDp: Float, yDp: Float, timeMs: Long, force: Boolean) {
        val crosshair = aimCrosshairAt(xDp, yDp)
        if (force || lastCaptureAtMs == Long.MIN_VALUE || timeMs - lastCaptureAtMs >= Thresholds.CAPTURE_THROTTLE_MS) {
            lastCaptureAtMs = timeMs
            readAimTarget(crosshair.xDp, crosshair.yDp)
        }
        updateAimDwell(xDp, yDp, timeMs)
        val targetRect = aimResolution?.targetBounds?.takeIf { !it.isEmpty }
        window.showAim(
            AimLayerState(
                visible = true,
                crosshairXDp = crosshair.xDp,
                crosshairYDp = crosshair.yDp,
                crosshairSizeDp = crosshair.sizeDp,
                targetRect = targetRect,
                targetConfirmed = aimConfirmed && targetRect != null
            )
        )
    }

    private fun updateAimDwell(xDp: Float, yDp: Float, timeMs: Long) {
        if (!aimDwellTargetInitialized) {
            aimDwellAnchorXDp = xDp
            aimDwellAnchorYDp = yDp
            aimDwellStartMs = timeMs
            aimDwellTarget = aimResolution
            aimDwellProtected = aimProtected
            aimDwellTargetInitialized = true
        } else {
            val moved = hypot((xDp - aimDwellAnchorXDp).toDouble(), (yDp - aimDwellAnchorYDp).toDouble()) >=
                Thresholds.SELECT_MOVE_DP
            val targetChanged = aimResolution != aimDwellTarget || aimProtected != aimDwellProtected
            if (moved || targetChanged) {
                aimDwellAnchorXDp = xDp
                aimDwellAnchorYDp = yDp
                aimDwellStartMs = timeMs
                aimConfirmed = false
                aimConfirmedResolution = null
                aimConfirmedProtected = false
                aimDwellTarget = aimResolution
                aimDwellProtected = aimProtected
            }
        }
        if (!aimConfirmed && timeMs - aimDwellStartMs >= Thresholds.AIM_TO_CAPTURE_MS) {
            aimConfirmed = true
            aimConfirmedResolution = aimResolution
            aimConfirmedProtected = aimProtected
        }
    }

    private fun readAimTarget(crosshairXDp: Float, crosshairYDp: Float) {
        val caps = capture.capabilities()
        val read = capture.readNodes()
        aimProtected = read.protectedPage
        lastProtectedPage = read.protectedPage
        aimResolution = if (read.protectedPage) {
            null
        } else {
            CaptureTargetResolver.resolve(
                nodes = read.nodes,
                ownPackageName = caps.ownPackageName,
                pointXDp = crosshairXDp,
                pointYDp = crosshairYDp,
                screenWidthDp = screen.widthDp,
                screenHeightDp = screen.heightDp
            )
        }
    }

    private fun finishAimCapture(xDp: Float, yDp: Float) {
        moveBallWithPointer(xDp, yDp)
        val text: String
        val hint: PanelHint?
        if (aimConfirmedProtected) {
            text = ""
            hint = PanelHint.PROTECTED_PAGE
        } else {
            text = aimConfirmedResolution?.text ?: ""
            hint = null
        }

        window.hideAim()
        pressingExpanded = false
        dragging = false
        aiming = false
        aimResolution = null
        resetAimDwell()
        reveal.reset()
        val idle = idleGeometry()
        restGeometry = idle
        window.reboundBall(layout(idle), OrbRebound.paramsFor(ReboundTrigger.CAPTURE_END))
        window.updateBallVisual(OrbVisualState())

        val result = ResultPanelViewState(
            text = text,
            hint = hint,
            image = null,
            canSave = false,
            saved = false
        )
        currentResult = result
        cachedImageKey = null
        resultSaved = false
        window.showResult(result)
        state = SessionState.RESULT_PANEL
    }

    private fun cancelAimCapture(xDp: Float, yDp: Float) {
        moveBallWithPointer(xDp, yDp)
        window.hideAim()
        pressingExpanded = false
        dragging = false
        aiming = false
        aimResolution = null
        resetAimDwell()
        reveal.reset()
        val idle = idleGeometry()
        restGeometry = idle
        window.reboundBall(layout(idle), OrbRebound.paramsFor(ReboundTrigger.CAPTURE_END))
        window.updateBallVisual(OrbVisualState())
        state = SessionState.IDLE
        finishSessionResources()
    }

    private suspend fun finishSelection(xDp: Float, yDp: Float) {
        val endCrosshair = aimCrosshairAt(xDp, yDp)
        val rect = ShotSelection.normalized(selectionStartXDp, selectionStartYDp, endCrosshair.xDp, endCrosshair.yDp)
        window.hideAim()
        window.hideSelection()
        aiming = false
        dragging = false
        pressingExpanded = false
        reveal.reset()
        window.updateBallVisual(OrbVisualState())
        if (!ShotSelection.isValid(rect.width, rect.height)) {
            val geo = idleGeometry()
            restGeometry = geo
            window.reboundBall(layout(geo), OrbRebound.paramsFor(ReboundTrigger.SELECTION_END))
            state = SessionState.IDLE
            finishSessionResources()
            return
        }

        val caps = capture.capabilities()
        val path = ScreenshotPathDecider.decide(caps.sdkInt, caps.hasAccessibilityScreenshot)
        when (val shot = capture.captureScreenshot(path)) {
            ScreenshotResult.Denied, is ScreenshotResult.Failed -> {
                val geo = idleGeometry()
                restGeometry = geo
                window.reboundBall(layout(geo), OrbRebound.paramsFor(ReboundTrigger.SELECTION_END))
                state = SessionState.IDLE
                finishSessionResources()
                window.showToast(
                    if (shot is ScreenshotResult.Denied) ToastKey.PROJECTION_DENIED else ToastKey.PROJECTION_FAILED
                )
            }
            is ScreenshotResult.Success -> {
                val full = shot.image
                val crop = ShotCrop.compute(rect, screen.widthDp, screen.heightDp, full.width, full.height)
                if (crop.isEmpty) {
                    val geo = idleGeometry()
                    restGeometry = geo
                    window.reboundBall(layout(geo), OrbRebound.paramsFor(ReboundTrigger.SELECTION_END))
                    state = SessionState.IDLE
                    finishSessionResources()
                    window.showToast(ToastKey.PROJECTION_FAILED)
                    return
                }
                val cropped: ImageData = capture.cropImage(full, crop)
                @Suppress("UNUSED_VARIABLE")
                val releasedFull = full
                val rawText = recognizeWithPolicy(cropped)
                var text = ShotText.normalize(rawText)
                var hint: PanelHint? = null
                if (lastProtectedPage || aimProtected) {
                    text = ""
                    hint = PanelHint.PROTECTED_PAGE
                }
                val cacheKey = storage.cacheScreenshot(cropped)
                cachedImageKey = cacheKey
                val result = ResultPanelViewState(
                    text = text,
                    hint = hint,
                    image = cropped,
                    canSave = true,
                    saved = false
                )
                currentResult = result
                resultSaved = false
                val geo = idleGeometry()
                restGeometry = geo
                window.reboundBall(layout(geo), OrbRebound.paramsFor(ReboundTrigger.SELECTION_END))
                window.updateBallVisual(OrbVisualState())
                window.showResult(result)
                state = SessionState.RESULT_PANEL
            }
        }
    }

    private suspend fun recognizeWithPolicy(image: ImageData): String {
        return when (settings.ocrLanguage) {
            OcrLanguage.CHINESE -> capture.recognizeText(image, OcrRecognizer.CHINESE)
            OcrLanguage.JAPANESE -> capture.recognizeText(image, OcrRecognizer.JAPANESE)
            OcrLanguage.AUTO -> {
                val first = capture.recognizeText(image, OcrRecognizer.CHINESE)
                val decision = OcrRecognizerSelector.select(OcrLanguage.AUTO, first)
                if (decision == OcrRecognizer.JAPANESE) {
                    val second = capture.recognizeText(image, OcrRecognizer.JAPANESE)
                    second.ifBlank { first }
                } else {
                    first
                }
            }
        }
    }

    private fun focusLost(source: FocusLossSource): Boolean {
        val changed = reveal.onFocusLost(source)
        if (changed) {
            pressingExpanded = false
            if (state == SessionState.IDLE) {
                val geo = idleGeometry()
                restGeometry = geo
                window.updateBallLayout(layout(geo))
            }
            window.updateBallVisual(OrbVisualState())
        }
        return changed
    }

    private fun finishSessionResources() {
        val items = releaseChecklist.consume()
        if (items.isNotEmpty()) {
            capture.releaseSessionResources(items)
        }
    }

    private fun idleGeometry(): OrbGeometry =
        OrbGeometryCalculator.compute(settings, screen, expanded = reveal.expanded)

    private fun dragGeometryAt(pointerXDp: Float, pointerYDp: Float): OrbGeometry {
        val centerX = pressBaseCenterXDp + (pointerXDp - pressDownXDp)
        val centerY = pressBaseCenterYDp + (pointerYDp - pressDownYDp)
        return OrbGeometry(
            centerXDp = centerX,
            centerYDp = centerY,
            diameterDp = pressDiameterDp,
            visibleWidthDp = pressDiameterDp,
            expanded = true,
            side = settings.side,
            screenWidthDp = screen.widthDp,
            screenHeightDp = screen.heightDp
        )
    }

    private fun layout(geo: OrbGeometry): BallLayout = BallLayout(
        centerXDp = geo.centerXDp,
        centerYDp = geo.centerYDp,
        diameterDp = geo.diameterDp,
        visibleWidthDp = geo.visibleWidthDp,
        side = geo.side,
        expanded = geo.expanded
    )

    private fun screenOf(caps: SystemCapabilities): ScreenMetrics = ScreenMetrics(
        widthDp = caps.screenWidthDp,
        heightDp = caps.screenHeightDp,
        statusBarInsetDp = caps.statusBarInsetDp,
        gestureBottomInsetDp = caps.gestureBottomInsetDp
    )
}
