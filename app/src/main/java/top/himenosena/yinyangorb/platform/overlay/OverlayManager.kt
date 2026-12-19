package top.himenosena.yinyangorb.platform.overlay

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.flow.MutableStateFlow
import top.himenosena.yinyangorb.R
import top.himenosena.yinyangorb.core.common.RectD
import top.himenosena.yinyangorb.core.common.Thresholds
import top.himenosena.yinyangorb.core.orb.ReboundParams
import top.himenosena.yinyangorb.platform.port.AimLayerState
import top.himenosena.yinyangorb.platform.port.BallLayout
import top.himenosena.yinyangorb.platform.port.OrbVisualState
import top.himenosena.yinyangorb.platform.port.ResultAction
import top.himenosena.yinyangorb.platform.port.ResultPanelViewState
import top.himenosena.yinyangorb.platform.port.SelectionLayerState
import top.himenosena.yinyangorb.platform.port.ToastKey
import top.himenosena.yinyangorb.platform.port.WindowEventListeners
import top.himenosena.yinyangorb.platform.port.WindowPort
import top.himenosena.yinyangorb.ui.AimOverlayContent
import top.himenosena.yinyangorb.ui.AimOverlayUiState
import top.himenosena.yinyangorb.ui.OrbBallContent
import top.himenosena.yinyangorb.ui.OrbBallUiState
import top.himenosena.yinyangorb.ui.ResultHint
import top.himenosena.yinyangorb.ui.ResultPanelContent
import top.himenosena.yinyangorb.ui.ResultPanelUiState
import top.himenosena.yinyangorb.ui.SelectionOverlayContent
import top.himenosena.yinyangorb.ui.SelectionOverlayUiState
import top.himenosena.yinyangorb.ui.theme.YinYangOrbTheme

/** 球窗口触摸事件转发（由服务转接给会话）。 */
interface BallTouchHandler {
    fun onDown(xDp: Float, yDp: Float, timeMs: Long): Boolean
    fun onMove(xDp: Float, yDp: Float, timeMs: Long)
    fun onUp(xDp: Float, yDp: Float, timeMs: Long)
    fun onCancel()
}

/**
 * 四层覆盖窗口（MD-6）：
 * 球层 / 瞄准层 / 选区层 / 取词框层，全部为覆盖层类型，由服务持有。
 */
class OverlayManager(
    private val context: Context
) : WindowPort {

    private val themedContext = ContextThemeWrapper(context, R.style.Theme_YinYangOrb)
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val density = context.resources.displayMetrics.density
    private val mainHandler = Handler(Looper.getMainLooper())

    private var listeners: WindowEventListeners = WindowEventListeners()
    private var resultActionHandler: ((ResultAction) -> Unit)? = null
    var ballTouchHandler: BallTouchHandler? = null

    private var initialized = false
    private var destroyed = false

    private var ballView: View? = null
    private var ballHost: OverlayComposeHost? = null
    private var ballParams: WindowManager.LayoutParams? = null
    private var aimView: ComposeView? = null
    private var aimHost: OverlayComposeHost? = null
    private var aimParams: WindowManager.LayoutParams? = null
    private var selectionView: ComposeView? = null
    private var selectionHost: OverlayComposeHost? = null
    private var selectionParams: WindowManager.LayoutParams? = null
    private var resultView: ComposeView? = null
    private var resultHost: OverlayComposeHost? = null
    private var resultParams: WindowManager.LayoutParams? = null

    private val ballVisualFlow = MutableStateFlow(OrbBallUiState())
    private val aimFlow = MutableStateFlow(AimOverlayUiState())
    private val selectionFlow = MutableStateFlow(SelectionOverlayUiState())
    private val resultFlow = MutableStateFlow<ResultPanelUiState?>(null)

    private var currentBallLayout: BallLayout? = null
    private var ballTouchableState: Boolean = true
    private var ballAlphaState: Float = 1f
    private var volumePanelBoundsDp: RectD? = null
    private var clickThroughUntouchable: Boolean = false
    private var resultShowing: Boolean = false
    private val touchProxies = ArrayList<TouchProxy>()
    private var reboundAnimator: ValueAnimator? = null
    private var lastForegroundPackage: String? = null
    private var hasForegroundPackage = false

    private data class TouchProxy(val view: View, val params: WindowManager.LayoutParams)

    // ---------------------------------------------------------------------
    // 生命周期
    // ---------------------------------------------------------------------

    /** 建四层窗口骨架；重复调用不产生第二份。 */
    fun initialize() {
        if (initialized) return
        destroyed = false
        createBallWindow()
        createAimWindow()
        createSelectionWindow()
        createResultWindow()
        initialized = true
    }

    /** 移除全部窗口并释放 Compose 宿主。 */
    fun destroy() {
        destroyed = true
        initialized = false
        cancelRebound()
        removeTouchProxies()
        removeSafely(ballView)
        removeSafely(aimView)
        removeSafely(selectionView)
        removeSafely(resultView)
        ballView?.let { disposeHost(ballHost) }
        aimView?.let { disposeHost(aimHost) }
        selectionView?.let { disposeHost(selectionHost) }
        resultView?.let { disposeHost(resultHost) }
        ballView = null
        aimView = null
        selectionView = null
        resultView = null
        ballHost = null
        aimHost = null
        selectionHost = null
        resultHost = null
        ballParams = null
        aimParams = null
        selectionParams = null
        resultParams = null
        currentBallLayout = null
        reboundAnimator = null
        hasForegroundPackage = false
        lastForegroundPackage = null
        ballVisualFlow.value = OrbBallUiState()
        aimFlow.value = AimOverlayUiState()
        selectionFlow.value = SelectionOverlayUiState()
        resultFlow.value = null
    }

    private fun disposeHost(host: OverlayComposeHost?) {
        runCatching { host?.dispose() }
    }

    private fun removeSafely(view: View?) {
        if (view == null) return
        try {
            windowManager.removeViewImmediate(view)
        } catch (_: Throwable) {
            // 已移除或未添加
        }
    }

    fun isInitialized(): Boolean = initialized

    fun windowCount(): Int {
        var count = 0
        if (ballView != null) count++
        if (aimView != null) count++
        if (selectionView != null) count++
        if (resultView != null) count++
        return count
    }

    /** 由服务在本应用或前台应用切换时上报（同一事件只上报一次由服务保证）。 */
    fun dispatchForegroundChanged(packageName: String?) {
        if (hasForegroundPackage && packageName == lastForegroundPackage) return
        hasForegroundPackage = true
        lastForegroundPackage = packageName
        listeners.onForegroundChanged(packageName)
    }

    // ---------------------------------------------------------------------
    // 窗口创建
    // ---------------------------------------------------------------------

    private fun overlayWindowType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun applyCutout(params: WindowManager.LayoutParams, fullscreen: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode = if (fullscreen && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    private fun attachCompose(view: View, host: OverlayComposeHost) {
        view.setViewTreeLifecycleOwner(host)
        view.setViewTreeViewModelStoreOwner(host)
        view.setViewTreeSavedStateRegistryOwner(host)
    }

    private fun createBallWindow() {
        val host = OverlayComposeHost()
        val container = object : FrameLayout(themedContext) {
            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        return ballTouchHandler?.onDown(
                            event.rawX / density,
                            event.rawY / density,
                            event.eventTime
                        ) ?: false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        ballTouchHandler?.onMove(event.rawX / density, event.rawY / density, event.eventTime)
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        ballTouchHandler?.onUp(event.rawX / density, event.rawY / density, event.eventTime)
                        return true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        ballTouchHandler?.onCancel()
                        return true
                    }
                    MotionEvent.ACTION_OUTSIDE -> {
                        listeners.onOutsideTouch()
                        return false
                    }
                    else -> return super.dispatchTouchEvent(event)
                }
            }
        }
        val composeView = ComposeView(themedContext)
        val padPx = (Thresholds.BALL_WINDOW_PADDING_DP * density).toInt()
        composeView.setPadding(padPx, padPx, padPx, padPx)
        composeView.clipToPadding = false
        attachCompose(container, host)
        attachCompose(composeView, host)
        composeView.setContent {
            YinYangOrbTheme {
                val visual by ballVisualFlow.collectAsState()
                OrbBallContent(state = visual, modifier = Modifier.fillMaxSize())
            }
        }
        container.addView(
            composeView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        container.visibility = View.INVISIBLE
        container.alpha = ballAlphaState
        container.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            applyGestureExclusion(container)
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
        applyCutout(params, fullscreen = false)
        ballView = container
        ballHost = host
        ballParams = params
        ballTouchableState = true
        addViewSafely(container, params)
    }

    private fun createAimWindow() {
        val host = OverlayComposeHost()
        val view = ComposeView(themedContext)
        attachCompose(view, host)
        view.setContent {
            YinYangOrbTheme {
                val state by aimFlow.collectAsState()
                AimOverlayContent(state = state, modifier = Modifier.fillMaxSize())
            }
        }
        view.visibility = View.INVISIBLE
        val params = fullscreenLayerParams(
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        )
        aimView = view
        aimHost = host
        aimParams = params
        addViewSafely(view, params)
    }

    private fun createSelectionWindow() {
        val host = OverlayComposeHost()
        val view = ComposeView(themedContext)
        attachCompose(view, host)
        view.setContent {
            YinYangOrbTheme {
                val state by selectionFlow.collectAsState()
                SelectionOverlayContent(state = state, modifier = Modifier.fillMaxSize())
            }
        }
        view.visibility = View.INVISIBLE
        val params = fullscreenLayerParams(
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        )
        selectionView = view
        selectionHost = host
        selectionParams = params
        addViewSafely(view, params)
    }

    private fun createResultWindow() {
        val host = OverlayComposeHost()
        val view = ComposeView(themedContext)
        attachCompose(view, host)
        view.setContent {
            YinYangOrbTheme {
                val state by resultFlow.collectAsState()
                val current = state
                if (current != null) {
                    ResultPanelContent(
                        state = current,
                        onCopyText = { selected -> resultActionHandler?.invoke(ResultAction.CopyText(selected)) },
                        onCopyImage = { resultActionHandler?.invoke(ResultAction.CopyImage) },
                        onSave = { resultActionHandler?.invoke(ResultAction.Save) },
                        onClose = { resultActionHandler?.invoke(ResultAction.Close) },
                        onOutsideClick = { resultActionHandler?.invoke(ResultAction.OutsideClick) },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        view.visibility = View.INVISIBLE
        val params = fullscreenLayerParams(
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        )
        resultView = view
        resultHost = host
        resultParams = params
        addViewSafely(view, params)
    }

    private fun fullscreenLayerParams(flags: Int): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            applyCutout(this, fullscreen = true)
        }

    private fun addViewSafely(view: View, params: WindowManager.LayoutParams) {
        try {
            windowManager.addView(view, params)
        } catch (_: Throwable) {
            // 无上层显示权限或窗口 token 异常时不崩溃；下次重连再建
        }
    }

    // ---------------------------------------------------------------------
    // WindowPort
    // ---------------------------------------------------------------------

    override fun setEventListeners(listeners: WindowEventListeners) {
        this.listeners = listeners
    }

    override fun setResultActionHandler(handler: ((ResultAction) -> Unit)?) {
        resultActionHandler = handler
    }

    override fun showBall(layout: BallLayout, visual: OrbVisualState) {
        if (!initialized) initialize()
        cancelRebound()
        currentBallLayout = layout
        ballView?.visibility = View.VISIBLE
        ballVisualFlow.value = visual.toUi()
        applyBallLayout(layout)
    }

    override fun updateBallLayout(layout: BallLayout) {
        if (!initialized) return
        cancelRebound()
        currentBallLayout = layout
        applyBallLayout(layout)
    }

    override fun updateBallVisual(visual: OrbVisualState) {
        ballVisualFlow.value = visual.toUi()
    }

    override fun reboundBall(target: BallLayout, params: ReboundParams) {
        if (!initialized) return
        cancelRebound()
        val view = ballView ?: return
        val paramsLayout = ballParams ?: return
        val padPx = (Thresholds.BALL_WINDOW_PADDING_DP * density).toInt()
        val startX = paramsLayout.x.toFloat()
        val startY = paramsLayout.y.toFloat()
        val targetX = ((target.centerXDp - target.diameterDp / 2f) * density) - padPx
        val targetY = ((target.centerYDp - target.diameterDp / 2f) * density) - padPx
        currentBallLayout = target
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = params.durationMs
            interpolator = PathInterpolator(params.controlX1, params.controlY1, params.controlX2, params.controlY2)
            addUpdateListener { animation ->
                val fraction = animation.animatedValue as Float
                paramsLayout.x = (startX + (targetX - startX) * fraction).toInt()
                paramsLayout.y = (startY + (targetY - startY) * fraction).toInt()
                try {
                    windowManager.updateViewLayout(view, paramsLayout)
                } catch (_: Throwable) {
                    // 窗口已移除
                }
            }
        }
        animator.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                if (reboundAnimator === animator) {
                    reboundAnimator = null
                    applyBallLayout(target)
                }
            }
        })
        reboundAnimator = animator
        animator.start()
    }

    private fun cancelRebound() {
        reboundAnimator?.let {
            it.removeAllUpdateListeners()
            it.cancel()
        }
        reboundAnimator = null
    }

    private fun applyBallLayout(layout: BallLayout) {
        val view = ballView ?: return
        val paramsLayout = ballParams ?: return
        val diameterPx = (layout.diameterDp * density).toInt().coerceAtLeast(1)
        val padPx = (Thresholds.BALL_WINDOW_PADDING_DP * density).toInt()
        paramsLayout.width = diameterPx + padPx * 2
        paramsLayout.height = diameterPx + padPx * 2
        paramsLayout.x = ((layout.centerXDp - layout.diameterDp / 2f) * density).toInt() - padPx
        paramsLayout.y = ((layout.centerYDp - layout.diameterDp / 2f) * density).toInt() - padPx
        try {
            windowManager.updateViewLayout(view, paramsLayout)
        } catch (_: Throwable) {
            // 未添加成功时忽略
        }
        applyGestureExclusion(view)
        applyBallTouchability()
    }

    @android.annotation.SuppressLint("NewApi")
    private fun applyGestureExclusion(view: View) {
        if (!GestureExclusionCalculator.shouldRegister(Build.VERSION.SDK_INT)) return
        val layout = currentBallLayout ?: return
        val metrics = context.resources.displayMetrics
        val screenWidthDp = metrics.widthPixels / density
        val screenHeightDp = metrics.heightPixels / density
        val rects: List<Rect> = GestureExclusionCalculator.computeLocalRects(layout, screenWidthDp, screenHeightDp, density)
        try {
            view.systemGestureExclusionRects = rects
        } catch (_: Throwable) {
            // 某些 ROM 屏蔽该 API 时降级为系统默认行为
        }
    }

    override fun hideBall() {
        cancelRebound()
        ballView?.visibility = View.INVISIBLE
    }

    override fun setBallTouchable(touchable: Boolean) {
        val untouchable = !touchable
        if (clickThroughUntouchable == untouchable) return
        clickThroughUntouchable = untouchable
        applyBallTouchability()
    }

    override fun setBallAlpha(alpha: Float) {
        ballAlphaState = alpha.coerceIn(0f, 1f)
        ballView?.alpha = ballAlphaState
    }

    /** 音量面板打开时，仅排除音量面板窗口覆盖的触摸区域，球其余区域仍可操作。 */
    fun setVolumePanelBounds(bounds: RectD?) {
        if (volumePanelBoundsDp == bounds) return
        volumePanelBoundsDp = bounds
        applyBallTouchability()
    }

    private fun applyBallTouchability() {
        val view = ballView
        val params = ballParams
        val volumeOverlap = hasVolumePanelOverlap()
        val untouchable = clickThroughUntouchable || volumeOverlap
        if (view != null && params != null) {
            val newFlags = if (untouchable) {
                params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            } else {
                params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            }
            if (newFlags != params.flags) {
                params.flags = newFlags
                try {
                    windowManager.updateViewLayout(view, params)
                } catch (_: Throwable) {
                    // 视图尚未附着或已移除时忽略
                }
            }
        }
        ballTouchableState = !untouchable
        updateTouchProxies()
    }

    private fun ballWindowRectPx(layout: BallLayout): Rect {
        val padPx = (Thresholds.BALL_WINDOW_PADDING_DP * density).toInt()
        val diameterPx = (layout.diameterDp * density).toInt().coerceAtLeast(1)
        val size = diameterPx + padPx * 2
        val left = ((layout.centerXDp - layout.diameterDp / 2f) * density).toInt() - padPx
        val top = ((layout.centerYDp - layout.diameterDp / 2f) * density).toInt() - padPx
        return Rect(left, top, left + size, top + size)
    }

    private fun volumePanelRectPx(): Rect? {
        val bounds = volumePanelBoundsDp ?: return null
        val left = (bounds.left * density).toInt()
        val top = (bounds.top * density).toInt()
        val right = (bounds.right * density).toInt()
        val bottom = (bounds.bottom * density).toInt()
        val rect = Rect(left, top, right, bottom)
        return if (rect.isEmpty) null else rect
    }

    private fun hasVolumePanelOverlap(): Boolean {
        val layout = currentBallLayout ?: return false
        val panel = volumePanelRectPx() ?: return false
        return Rect.intersects(ballWindowRectPx(layout), panel)
    }

    private fun updateTouchProxies() {
        val layout = currentBallLayout
        val panel = volumePanelRectPx()
        val visiblePanelOverlap = !clickThroughUntouchable && !resultShowing && panel != null && layout != null
        if (!visiblePanelOverlap) {
            removeTouchProxies()
            return
        }
        val pieces = remainingTouchRects(ballWindowRectPx(layout!!), panel!!)
        while (touchProxies.size > pieces.size) {
            val removed = touchProxies.removeAt(touchProxies.lastIndex)
            runCatching { windowManager.removeViewImmediate(removed.view) }
        }
        for (index in pieces.indices) {
            val rect = pieces[index]
            if (index < touchProxies.size) {
                val proxy = touchProxies[index]
                if (proxy.params.x != rect.left || proxy.params.y != rect.top ||
                    proxy.params.width != rect.width() || proxy.params.height != rect.height()
                ) {
                    proxy.params.x = rect.left
                    proxy.params.y = rect.top
                    proxy.params.width = rect.width()
                    proxy.params.height = rect.height()
                    runCatching { windowManager.updateViewLayout(proxy.view, proxy.params) }
                    applyProxyGestureExclusion(proxy.view, rect, layout!!)
                }
            } else {
                val view = createTouchProxyView()
                val proxyParams = WindowManager.LayoutParams(
                    rect.width(),
                    rect.height(),
                    overlayWindowType(),
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                        WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = rect.left
                    y = rect.top
                }
                applyCutout(proxyParams, fullscreen = false)
                val added = try {
                    windowManager.addView(view, proxyParams)
                    true
                } catch (_: Throwable) {
                    false
                }
                if (added) {
                    applyProxyGestureExclusion(view, rect, layout!!)
                    touchProxies.add(TouchProxy(view, proxyParams))
                }
            }
        }
    }

    @android.annotation.SuppressLint("NewApi")
    private fun applyProxyGestureExclusion(view: View, proxyRect: Rect, layout: BallLayout) {
        if (!GestureExclusionCalculator.shouldRegister(Build.VERSION.SDK_INT)) return
        val metrics = context.resources.displayMetrics
        val screenWidthDp = metrics.widthPixels / density
        val screenHeightDp = metrics.heightPixels / density
        val ballLocalRects = GestureExclusionCalculator.computeLocalRects(layout, screenWidthDp, screenHeightDp, density)
        val origin = ballWindowRectPx(layout)
        val screenRects = ballLocalRects.map {
            Rect(it.left + origin.left, it.top + origin.top, it.right + origin.left, it.bottom + origin.top)
        }
        val localRects = ArrayList<Rect>()
        for (screenRect in screenRects) {
            val overlap = Rect(screenRect)
            if (overlap.intersect(proxyRect)) {
                overlap.offset(-proxyRect.left, -proxyRect.top)
                localRects.add(overlap)
            }
        }
        try {
            view.systemGestureExclusionRects = localRects
        } catch (_: Throwable) {
            // 某些 ROM 屏蔽该 API 时降级
        }
    }

    private fun removeTouchProxies() {
        if (touchProxies.isEmpty()) return
        for (proxy in touchProxies) {
            runCatching { windowManager.removeViewImmediate(proxy.view) }
        }
        touchProxies.clear()
    }

    private fun createTouchProxyView(): View {
        return object : View(themedContext) {
            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                val handler = ballTouchHandler ?: return false
                return when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> handler.onDown(
                        event.rawX / density,
                        event.rawY / density,
                        event.eventTime
                    )
                    MotionEvent.ACTION_MOVE -> {
                        handler.onMove(event.rawX / density, event.rawY / density, event.eventTime)
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        handler.onUp(event.rawX / density, event.rawY / density, event.eventTime)
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        handler.onCancel()
                        true
                    }
                    else -> super.dispatchTouchEvent(event)
                }
            }
        }
    }

    internal fun remainingTouchRectsForTest(ball: Rect, panel: Rect): List<Rect> = remainingTouchRects(ball, panel)

    private fun remainingTouchRects(ball: Rect, panel: Rect): List<Rect> {
        val intersection = Rect(ball)
        if (!intersection.intersect(panel)) return listOf(Rect(ball))
        val result = ArrayList<Rect>(4)
        if (intersection.top > ball.top) {
            result.add(Rect(ball.left, ball.top, ball.right, intersection.top))
        }
        if (intersection.bottom < ball.bottom) {
            result.add(Rect(ball.left, intersection.bottom, ball.right, ball.bottom))
        }
        if (intersection.left > ball.left) {
            result.add(Rect(ball.left, intersection.top, intersection.left, intersection.bottom))
        }
        if (intersection.right < ball.right) {
            result.add(Rect(intersection.right, intersection.top, ball.right, intersection.bottom))
        }
        return result
    }

    override fun showAim(state: AimLayerState) {
        if (!initialized) initialize()
        aimFlow.value = AimOverlayUiState(
            visible = state.visible,
            crosshairXDp = state.crosshairXDp,
            crosshairYDp = state.crosshairYDp,
            crosshairSizeDp = state.crosshairSizeDp,
            targetLeftDp = state.targetRect?.left,
            targetTopDp = state.targetRect?.top,
            targetRightDp = state.targetRect?.right,
            targetBottomDp = state.targetRect?.bottom,
            targetConfirmed = state.targetConfirmed
        )
        aimView?.visibility = if (state.visible) View.VISIBLE else View.INVISIBLE
    }

    override fun hideAim() {
        aimFlow.value = aimFlow.value.copy(visible = false)
        aimView?.visibility = View.INVISIBLE
    }

    override fun updateSelection(state: SelectionLayerState) {
        if (!initialized) initialize()
        selectionFlow.value = SelectionOverlayUiState(
            visible = state.visible,
            leftDp = state.rect.left,
            topDp = state.rect.top,
            rightDp = state.rect.right,
            bottomDp = state.rect.bottom
        )
        selectionView?.visibility = if (state.visible) View.VISIBLE else View.INVISIBLE
    }

    override fun hideSelection() {
        selectionFlow.value = selectionFlow.value.copy(visible = false)
        selectionView?.visibility = View.INVISIBLE
    }

    override fun showResult(state: ResultPanelViewState) {
        if (!initialized) initialize()
        resultShowing = true
        updateTouchProxies()
        resultFlow.value = ResultPanelUiState(
            text = state.text,
            hint = when (state.hint) {
                top.himenosena.yinyangorb.platform.port.PanelHint.PROTECTED_PAGE -> ResultHint.PROTECTED_PAGE
                null -> null
            },
            imagePng = state.image?.bytes,
            canSave = state.canSave,
            saved = state.saved
        )
        resultView?.visibility = View.VISIBLE
    }

    override fun hideResult() {
        resultShowing = false
        resultFlow.value = null
        resultView?.visibility = View.INVISIBLE
        updateTouchProxies()
    }

    override fun hideAllTransient() {
        hideAim()
        hideSelection()
        hideResult()
    }

    override fun showToast(key: ToastKey) {
        val resId = when (key) {
            ToastKey.COPIED -> R.string.toast_copied
            ToastKey.SAVED -> R.string.toast_saved
            ToastKey.SAVE_FAILED -> R.string.toast_save_failed
            ToastKey.NEED_STORAGE_PERMISSION -> R.string.toast_need_storage_permission
            ToastKey.PROJECTION_DENIED -> R.string.toast_projection_denied
            ToastKey.PROJECTION_FAILED -> R.string.toast_projection_failed
        }
        mainHandler.post {
            Toast.makeText(context.applicationContext, resId, Toast.LENGTH_SHORT).show()
        }
    }

    override fun hapticFeedback() {
        ballView?.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    private fun OrbVisualState.toUi(): OrbBallUiState =
        OrbBallUiState(pressed = pressed, dragging = dragging, aiming = aiming)

    // 供 Robolectric 测试读取当前窗口属性
    internal fun ballLayoutParamsForTest(): WindowManager.LayoutParams? = ballParams
    internal fun aimLayoutParamsForTest(): WindowManager.LayoutParams? = aimParams
    internal fun selectionLayoutParamsForTest(): WindowManager.LayoutParams? = selectionParams
    internal fun resultLayoutParamsForTest(): WindowManager.LayoutParams? = resultParams
    internal fun ballViewForTest(): View? = ballView
    internal fun aimViewForTest(): View? = aimView
    internal fun selectionViewForTest(): View? = selectionView
    internal fun resultViewForTest(): View? = resultView
    internal fun densityForTest(): Float = density
}
