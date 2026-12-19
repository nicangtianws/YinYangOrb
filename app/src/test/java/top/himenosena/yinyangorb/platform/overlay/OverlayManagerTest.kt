package top.himenosena.yinyangorb.platform.overlay

import android.content.Context
import android.graphics.Rect
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.himenosena.yinyangorb.core.common.RectD
import top.himenosena.yinyangorb.core.common.Thresholds
import top.himenosena.yinyangorb.core.settings.EdgeSide
import top.himenosena.yinyangorb.platform.port.AimLayerState
import top.himenosena.yinyangorb.platform.port.BallLayout
import top.himenosena.yinyangorb.platform.port.ImageData
import top.himenosena.yinyangorb.platform.port.OrbVisualState
import top.himenosena.yinyangorb.platform.port.ResultPanelViewState
import top.himenosena.yinyangorb.platform.port.SelectionLayerState
import top.himenosena.yinyangorb.platform.port.WindowEventListeners

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OverlayManagerTest {

    private lateinit var context: Context
    private lateinit var manager: OverlayManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        manager = OverlayManager(context)
        manager.initialize()
    }

    @After
    fun tearDown() {
        manager.destroy()
    }

    private fun layout(
        cx: Float = 900f,
        cy: Float = 1000f,
        diameter: Float = 50f,
        visible: Float = 50f,
        side: EdgeSide = EdgeSide.RIGHT,
        expanded: Boolean = false
    ) = BallLayout(cx, cy, diameter, visible, side, expanded)

    @Test
    fun t1_fourLayerWindowFlagsAndTypeMatchDesignTable() {
        assertEquals(4, manager.windowCount())
        val overlayType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

        val ball = manager.ballLayoutParamsForTest()!!
        assertEquals(overlayType, ball.type)
        assertTrue(ball.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        assertTrue(ball.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL != 0)
        assertTrue(ball.flags and WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS != 0)
        assertTrue(ball.flags and WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH != 0)
        assertTrue(ball.flags and WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN != 0)

        val aim = manager.aimLayoutParamsForTest()!!
        assertEquals(overlayType, aim.type)
        assertTrue(aim.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        assertTrue(aim.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
        assertTrue(aim.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL != 0)
        assertEquals(WindowManager.LayoutParams.MATCH_PARENT, aim.width)
        assertEquals(WindowManager.LayoutParams.MATCH_PARENT, aim.height)

        val selection = manager.selectionLayoutParamsForTest()!!
        assertEquals(overlayType, selection.type)
        assertTrue(selection.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        assertTrue(selection.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
        assertTrue(selection.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL != 0)
        assertEquals(WindowManager.LayoutParams.MATCH_PARENT, selection.width)

        val result = manager.resultLayoutParamsForTest()!!
        assertEquals(overlayType, result.type)
        assertTrue(result.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        assertEquals(0, result.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        assertTrue(result.flags and WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN != 0)
        assertEquals(WindowManager.LayoutParams.MATCH_PARENT, result.width)
        assertEquals(WindowManager.LayoutParams.MATCH_PARENT, result.height)

        // 四层窗口都真正加入 WindowManager
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val shadow = Shadows.shadowOf(wm) as org.robolectric.shadows.ShadowWindowManagerImpl
        assertEquals(4, shadow.views.size)
    }

    @Test
    fun t1b_setBallTouchableTogglesNotTouchableFlagAndRestores() {
        val ball = manager.ballLayoutParamsForTest()!!
        assertEquals(0, ball.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        manager.setBallTouchable(false)
        assertTrue(ball.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
        // 其它球层属性保持不变
        assertTrue(ball.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        assertTrue(ball.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL != 0)
        assertTrue(ball.flags and WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH != 0)
        manager.setBallTouchable(true)
        assertEquals(0, ball.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        // 重复设置幂等
        manager.setBallTouchable(true)
        assertEquals(0, ball.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        // 透明度设置作用于球视图
        manager.setBallAlpha(0.3f)
        assertEquals(0.3f, manager.ballViewForTest()!!.alpha, 0.001f)
        manager.setBallAlpha(1.5f)
        assertEquals(1f, manager.ballViewForTest()!!.alpha, 0.001f)
    }

    @Test
    fun t2_initializeIsIdempotentAndDestroyRemovesAllWindows() {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val shadow = Shadows.shadowOf(wm) as org.robolectric.shadows.ShadowWindowManagerImpl
        repeat(10) {
            manager.initialize()
            assertTrue(manager.windowCount() <= 4)
            assertEquals(4, shadow.views.size)
        }
        manager.destroy()
        assertEquals(0, manager.windowCount())
        assertTrue(shadow.views.isEmpty())
        // 重复销毁安全
        manager.destroy()

        // 模拟服务重连 10 次
        repeat(10) {
            val reconnected = OverlayManager(context)
            reconnected.initialize()
            assertEquals(4, reconnected.windowCount())
            assertEquals(4, shadow.views.size)
            reconnected.destroy()
            assertTrue(shadow.views.isEmpty())
        }
    }

    @Test
    fun t3_updatesReuseWindowInstanceAndHalfHiddenMatchesVisiblePart() {
        val ballLayout = layout()
        manager.showBall(ballLayout, OrbVisualState())
        val view = manager.ballViewForTest()
        assertNotNull(view)
        val params = manager.ballLayoutParamsForTest()!!
        val density = manager.densityForTest()
        val pad = (Thresholds.BALL_WINDOW_PADDING_DP * density).toInt()
        val diameterPx = (ballLayout.diameterDp * density).toInt().coerceAtLeast(1)
        assertEquals(diameterPx + pad * 2, params.width)
        assertEquals(diameterPx + pad * 2, params.height)
        assertEquals(((ballLayout.centerXDp - ballLayout.diameterDp / 2f) * density).toInt() - pad, params.x)
        assertEquals(((ballLayout.centerYDp - ballLayout.diameterDp / 2f) * density).toInt() - pad, params.y)

        repeat(100) { index ->
            manager.updateBallLayout(ballLayout.copy(centerXDp = 900f - (index % 10), centerYDp = 1000f + (index % 5)))
        }
        assertSame(view, manager.ballViewForTest())
        assertEquals(4, manager.windowCount())
        assertSame(view, manager.ballViewForTest())

        // 半隐藏：球本体可见部分宽度 = 设置露出宽度
        val metrics = context.resources.displayMetrics
        val screenWidthDp = metrics.widthPixels / density
        val screenHeightDp = metrics.heightPixels / density
        val half = layout(cx = screenWidthDp + 5f, cy = screenHeightDp / 2f, visible = 20f)
        manager.updateBallLayout(half)
        val leftPx = ((half.centerXDp - half.diameterDp / 2f) * density).toInt()
        val rightPx = leftPx + diameterPx
        val visibleWidthPx = minOf(rightPx, metrics.widthPixels) - maxOf(leftPx, 0)
        val expectedVisiblePx = (half.visibleWidthDp * density).toInt()
        assertTrue(
            "visible=$visibleWidthPx expected=$expectedVisiblePx screenW=${metrics.widthPixels} left=$leftPx right=$rightPx",
            kotlin.math.abs(visibleWidthPx - expectedVisiblePx) <= 2
        )
    }

    @Test
    fun t4_gestureExclusionRectValuesAndApiGate() {
        assertFalse(GestureExclusionCalculator.shouldRegister(28))
        assertTrue(GestureExclusionCalculator.shouldRegister(29))
        assertTrue(GestureExclusionCalculator.shouldRegister(36))

        val fullRight = layout(cx = 975f, cy = 500f)
        val rectFull = GestureExclusionCalculator.computeLocalRects(fullRight, 1000f, 2000f, 1f)
        assertEquals(listOf(Rect(0, 8, 70, 82)), rectFull)
        assertTrue(rectFull[0].height() <= Thresholds.EXCLUSION_MAX_DP.toInt())

        // 半隐藏：只覆盖可见部分 + 死区 + 内延
        val halfRight = layout(cx = 1005f, visible = 20f)
        val rectHalf = GestureExclusionCalculator.computeLocalRects(halfRight, 1000f, 2000f, 1f)
        assertEquals(listOf(Rect(0, 8, 40, 82)), rectHalf)
        assertEquals(20 + 12 + 8, rectHalf[0].width())

        // 贴边左侧对称：向屏内延伸在右侧
        val fullLeft = layout(cx = 25f, side = EdgeSide.LEFT)
        val rectLeft = GestureExclusionCalculator.computeLocalRects(fullLeft, 1000f, 2000f, 1f)
        assertEquals(listOf(Rect(20, 8, 90, 82)), rectLeft)

        // 垂直高度不超过 200dp 限额
        val huge = layout(cx = 150f, cy = 500f, diameter = 300f, visible = 300f)
        val rectHuge = GestureExclusionCalculator.computeLocalRects(huge, 1000f, 2000f, 1f)
        assertEquals(1, rectHuge.size)
        assertEquals(200, rectHuge[0].height())

        // 管理器在位置/尺寸/比例变更后同步更新排除矩形
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val shadow = Shadows.shadowOf(wm) as org.robolectric.shadows.ShadowWindowManagerImpl
        val metrics = context.resources.displayMetrics
        val density = manager.densityForTest()
        val screenWdp = metrics.widthPixels / density
        val screenHdp = metrics.heightPixels / density
        val rightLayout = layout(cx = screenWdp - 25f, cy = screenHdp / 2f)
        manager.showBall(rightLayout, OrbVisualState())
        val view = manager.ballViewForTest()!!
        fun expected(l: BallLayout): List<Rect> =
            GestureExclusionCalculator.computeLocalRects(l, screenWdp, screenHdp, density)
        assertEquals(expected(rightLayout), view.systemGestureExclusionRects)

        val moved = rightLayout.copy(centerXDp = rightLayout.centerXDp - 10f)
        manager.updateBallLayout(moved)
        assertEquals(expected(moved), view.systemGestureExclusionRects)
        val resized = moved.copy(diameterDp = 100f, visibleWidthDp = 100f, centerXDp = screenWdp - 50f)
        manager.updateBallLayout(resized)
        assertEquals(expected(resized), view.systemGestureExclusionRects)
        val ratioChanged = resized.copy(visibleWidthDp = 40f, centerXDp = screenWdp + 5f)
        manager.updateBallLayout(ratioChanged)
        assertEquals(expected(ratioChanged), view.systemGestureExclusionRects)
        assertTrue(view.systemGestureExclusionRects.isNotEmpty())
        shadow.views.size // keep reference
    }

    @Test
    fun t5_outsideTouchAndForegroundEventsReportedOncePerEvent() {
        var outsideCount = 0
        val foreground = mutableListOf<String?>()
        manager.setEventListeners(
            WindowEventListeners(
                onOutsideTouch = { outsideCount++ },
                onForegroundChanged = { foreground += it }
            )
        )
        manager.showBall(layout(), OrbVisualState())
        val view = manager.ballViewForTest()!!

        val outside = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_OUTSIDE, 1f, 1f, 0)
        repeat(3) {
            view.dispatchTouchEvent(MotionEvent.obtain(outside))
        }
        assertEquals(3, outsideCount)

        manager.dispatchForegroundChanged("com.a")
        manager.dispatchForegroundChanged("com.b")
        manager.dispatchForegroundChanged("com.c")
        assertEquals(listOf("com.a", "com.b", "com.c"), foreground)
        // 同一前台包重复事件不重复上报
        manager.dispatchForegroundChanged("com.c")
        manager.dispatchForegroundChanged("com.c")
        assertEquals(3, foreground.size)
        outside.recycle()
    }

    @Test
    fun t6_composeHostProvidesLifecycleViewModelStoreSavedStateAndTheme() {
        manager.showBall(layout(), OrbVisualState())
        val views = listOfNotNull(
            manager.ballViewForTest(),
            manager.aimViewForTest(),
            manager.selectionViewForTest(),
            manager.resultViewForTest()
        )
        assertEquals(4, views.size)
        for (view in views) {
            assertNotNull(view.findViewTreeLifecycleOwner())
            assertNotNull(view.findViewTreeViewModelStoreOwner())
            assertNotNull(view.findViewTreeSavedStateRegistryOwner())
            assertTrue(view.context is android.view.ContextThemeWrapper)
        }

        manager.showAim(AimLayerState(true, 100f, 200f, 5f, RectD(10f, 20f, 30f, 40f)))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.VISIBLE, manager.aimViewForTest()!!.visibility)
        manager.hideAim()
        assertEquals(View.INVISIBLE, manager.aimViewForTest()!!.visibility)

        manager.updateSelection(SelectionLayerState(true, RectD(0f, 0f, 100f, 100f)))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.VISIBLE, manager.selectionViewForTest()!!.visibility)
        manager.hideSelection()
        assertEquals(View.INVISIBLE, manager.selectionViewForTest()!!.visibility)

        var lastAction: top.himenosena.yinyangorb.platform.port.ResultAction? = null
        manager.setResultActionHandler { lastAction = it }
        manager.showResult(ResultPanelViewState(text = "hello", image = ImageData(byteArrayOf(1), 1, 1), canSave = true))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.VISIBLE, manager.resultViewForTest()!!.visibility)
        manager.hideResult()
        assertEquals(View.INVISIBLE, manager.resultViewForTest()!!.visibility)
        manager.hideAllTransient()
        for (view in listOf(manager.aimViewForTest()!!, manager.selectionViewForTest()!!, manager.resultViewForTest()!!)) {
            assertEquals(View.INVISIBLE, view.visibility)
        }
        assertTrue(lastAction == null)
    }

    @Test
    fun volumePanelExcludesOnlyOverlappingRegionWithTouchProxies() {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val shadow = Shadows.shadowOf(wm) as org.robolectric.shadows.ShadowWindowManagerImpl
        val baseCount = shadow.views.size
        manager.showBall(layout(cx = 100f, cy = 200f), OrbVisualState())
        assertEquals(baseCount, shadow.views.size)

        // 面板完全覆盖球窗口时：不生成代理，球窗口不可触摸
        manager.setVolumePanelBounds(RectD(40f, 140f, 180f, 260f))
        assertTrue(manager.ballLayoutParamsForTest()!!.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
        assertEquals(baseCount, shadow.views.size)

        // 面板只覆盖球窗口中间区域：分解为上下左右 4 个代理区域，球其余部分仍可触摸
        val ballWindow = Rect(30, 130, 170, 270)
        val panel = Rect(80, 180, 120, 220)
        val pieces = manager.remainingTouchRectsForTest(ballWindow, panel)
        assertEquals(
            listOf(
                Rect(30, 130, 170, 180),
                Rect(30, 220, 170, 270),
                Rect(30, 180, 80, 220),
                Rect(120, 180, 170, 220)
            ),
            pieces
        )
        // 无交集返回整个球窗口；完全覆盖返回空
        assertEquals(listOf(Rect(ballWindow)), manager.remainingTouchRectsForTest(ballWindow, Rect(500, 500, 600, 600)))
        assertTrue(manager.remainingTouchRectsForTest(ballWindow, Rect(0, 0, 300, 300)).isEmpty())

        manager.setVolumePanelBounds(RectD(80f, 180f, 120f, 220f))
        assertTrue(manager.ballLayoutParamsForTest()!!.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
        assertEquals(baseCount + 4, shadow.views.size)

        manager.setVolumePanelBounds(null)
        assertEquals(0, manager.ballLayoutParamsForTest()!!.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        assertEquals(baseCount, shadow.views.size)
    }

    @Test
    fun ballTouchDispatchForwardsRawCoordinatesAndHidesBall() {
        val events = mutableListOf<String>()
        manager.ballTouchHandler = object : BallTouchHandler {
            override fun onDown(xDp: Float, yDp: Float, timeMs: Long): Boolean {
                events += "down:${xDp.toInt()}:${yDp.toInt()}"
                return true
            }
            override fun onMove(xDp: Float, yDp: Float, timeMs: Long) {
                events += "move:${xDp.toInt()}:${yDp.toInt()}"
            }
            override fun onUp(xDp: Float, yDp: Float, timeMs: Long) {
                events += "up:${xDp.toInt()}:${yDp.toInt()}"
            }
            override fun onCancel() {
                events += "cancel"
            }
        }
        manager.showBall(layout(cx = 100f, cy = 200f), OrbVisualState())
        val view = manager.ballViewForTest()!!
        val density = manager.densityForTest()
        val down = MotionEvent.obtain(1000L, 1000L, MotionEvent.ACTION_DOWN, 100f * density, 200f * density, 0)
        val move = MotionEvent.obtain(1000L, 1050L, MotionEvent.ACTION_MOVE, 110f * density, 210f * density, 0)
        val up = MotionEvent.obtain(1000L, 1100L, MotionEvent.ACTION_UP, 120f * density, 220f * density, 0)
        assertTrue(view.dispatchTouchEvent(down))
        assertTrue(view.dispatchTouchEvent(move))
        assertTrue(view.dispatchTouchEvent(up))
        assertEquals(listOf("down:100:200", "move:110:210", "up:120:220"), events)
        manager.hideBall()
        assertEquals(View.INVISIBLE, view.visibility)
        down.recycle()
        move.recycle()
        up.recycle()
    }
}
