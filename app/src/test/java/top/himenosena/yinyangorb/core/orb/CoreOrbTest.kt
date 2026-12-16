package top.himenosena.yinyangorb.core.orb

import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.himenosena.yinyangorb.core.common.RectD
import top.himenosena.yinyangorb.core.settings.EdgeSide
import top.himenosena.yinyangorb.core.settings.OrbHeightSlot
import top.himenosena.yinyangorb.core.settings.SettingsSnapshot

class CoreOrbTest {
    private val screen = ScreenMetrics(widthDp = 1000f, heightDp = 2000f, statusBarInsetDp = 24f, gestureBottomInsetDp = 24f)

    private fun snapshot(
        size: Int = 100,
        ratio: Int = 100,
        side: EdgeSide = EdgeSide.RIGHT,
        height: OrbHeightSlot = OrbHeightSlot.MIDDLE
    ) = SettingsSnapshot(sizePercent = size, ratioPercent = ratio, side = side, height = height)

    @Test
    fun t1_geometryMatrixMatchesDiameterVisibleWidthAndEdge() {
        val sizes = listOf(60, 100, 200)
        val ratios = listOf(40, 100, 70)
        for (side in EdgeSide.entries) {
            for (size in sizes) {
                for (ratio in ratios) {
                    val snap = snapshot(size = size, ratio = ratio, side = side)
                    val geo = OrbGeometryCalculator.compute(snap, screen)
                    val diameter = 50f * size / 100f
                    val visible = diameter * ratio / 100f
                    assertEquals(diameter, geo.diameterDp, 0.001f)
                    assertEquals(visible, geo.visibleWidthDp, 0.001f)
                    assertEquals(side, geo.side)
                    assertEquals(visible, geo.visibleRect.width, 0.01f)
                    if (side == EdgeSide.RIGHT) {
                        assertEquals(geo.screenWidthDp - visible, geo.windowRect.left, 0.001f)
                        assertEquals(geo.screenWidthDp, geo.visibleRect.right, 0.001f)
                    } else {
                        assertEquals(0f, geo.visibleRect.left, 0.001f)
                        assertEquals(visible, geo.windowRect.right, 0.001f)
                    }
                    assertTrue(geo.centerXDp >= -geo.radiusDp - 0.001f)
                    assertTrue(geo.centerXDp <= screen.widthDp + geo.radiusDp + 0.001f)
                }
            }
        }
    }

    @Test
    fun t2_verticalSlotsRespectInsetsAndStayInScreen() {
        for (status in listOf(0f, 24f)) {
            val s = ScreenMetrics(1000f, 800f, statusBarInsetDp = status, gestureBottomInsetDp = status)
            for (slot in OrbHeightSlot.entries) {
                val geo = OrbGeometryCalculator.compute(snapshot(height = slot), s)
                assertTrue("top edge visible", geo.visibleRect.top >= status - 0.01f)
                assertTrue("bottom edge visible", geo.visibleRect.bottom <= s.heightDp - status + 0.01f)
                assertTrue(geo.visibleRect.top >= 0f)
                assertTrue(geo.visibleRect.bottom <= s.heightDp)
            }
        }
    }

    @Test
    fun t3_pressOutcomeDurationClassification() {
        for (distance in listOf(0f, 6f, 12f)) {
            for (duration in listOf(199L, 499L)) {
                val t = OrbPressTracker()
                assertTrue(t.onDown(100f + distance, 100f, 0L))
                val out = t.onUp(100f + distance, 100f, duration)
                assertEquals(PressOutcome.Click, out)
            }
            for (duration in listOf(500L, 501L)) {
                val t = OrbPressTracker()
                assertTrue(t.onDown(100f - distance, 100f, 1000L))
                val out = t.onUp(100f - distance, 100f, 1000L + duration)
                assertEquals(PressOutcome.LongPress, out)
            }
        }
    }

    @Test
    fun t4_quickGestureUpgradesToAimAfterDragging500ms() {
        // 500ms 内完成拖动并松手 → 快捷手势
        val fast = OrbPressTracker()
        assertTrue(fast.onDown(100f, 100f, 0L))
        assertEquals(DragMode.QUICK_GESTURE, fast.onMove(200f, 100f, 100L))
        val fastOutcome = fast.onUp(200f, 100f, 400L)
        assertTrue(fastOutcome is PressOutcome.Drag)
        assertEquals(DragMode.QUICK_GESTURE, (fastOutcome as PressOutcome.Drag).mode)

        // 立即起拖后继续拖动累计满 500ms → 升级为瞄准取词
        val drag = OrbPressTracker()
        assertTrue(drag.onDown(100f, 100f, 0L))
        assertEquals(DragMode.QUICK_GESTURE, drag.onMove(113f, 100f, 100L))
        assertEquals(DragMode.QUICK_GESTURE, drag.onMove(200f, 100f, 499L))
        assertEquals(DragMode.AIM_CAPTURE, drag.onTick(500L))
        assertEquals(DragMode.AIM_CAPTURE, drag.onMove(313f, 100f, 2000L))
        val dragOutcome = drag.onUp(313f, 100f, 2000L)
        assertTrue(dragOutcome is PressOutcome.Drag)
        assertEquals(DragMode.AIM_CAPTURE, (dragOutcome as PressOutcome.Drag).mode)

        // 即使没有定时 tick，抬起时也已满 500ms，同样判为瞄准取词
        val upUpgrade = OrbPressTracker()
        upUpgrade.onDown(100f, 100f, 0L)
        assertEquals(DragMode.QUICK_GESTURE, upUpgrade.onMove(150f, 100f, 100L))
        val upOutcome = upUpgrade.onUp(150f, 100f, 600L)
        assertTrue(upOutcome is PressOutcome.Drag)
        assertEquals(DragMode.AIM_CAPTURE, (upOutcome as PressOutcome.Drag).mode)

        // 600ms 后起拖 → 直接瞄准取词，之后继续移动不变态
        val aim = OrbPressTracker()
        assertTrue(aim.onDown(100f, 100f, 0L))
        assertEquals(DragMode.AIM_CAPTURE, aim.onMove(113f, 120f, 600L))
        assertEquals(DragMode.AIM_CAPTURE, aim.onMove(300f, 400f, 3000L))
        assertEquals(DragMode.AIM_CAPTURE, aim.mode)
    }

    @Test
    fun t4_exactly500msExitIsAimAndJustBelowIsQuick() {
        val atBoundary = OrbPressTracker()
        atBoundary.onDown(0f, 0f, 0L)
        assertEquals(DragMode.AIM_CAPTURE, atBoundary.onMove(13f, 0f, 500L))

        val justBelow = OrbPressTracker()
        justBelow.onDown(0f, 0f, 0L)
        assertEquals(DragMode.QUICK_GESTURE, justBelow.onMove(13f, 0f, 499L))

        // 死区内移动不触发起拖
        val inside = OrbPressTracker()
        inside.onDown(0f, 0f, 0L)
        assertNull(inside.onMove(12f, 0f, 1000L))
    }

    private fun vector(angleDeg: Double, distance: Float): Pair<Float, Float> {
        val rad = Math.toRadians(angleDeg)
        return (distance * cos(rad)).toFloat() to (-distance * sin(rad)).toFloat()
    }

    @Test
    fun t5_sectorBoundariesAndEightAngles() {
        assertEquals(GestureSector.UP, OrbGestureClassifier.sectorOf(0f, -10f))
        assertEquals(GestureSector.DOWN, OrbGestureClassifier.sectorOf(0f, 10f))
        assertEquals(GestureSector.LEFT, OrbGestureClassifier.sectorOf(-10f, 0f))
        assertEquals(GestureSector.RIGHT, OrbGestureClassifier.sectorOf(10f, 0f))
        assertNull(OrbGestureClassifier.sectorOf(0f, 0f))

        val (x30, y30) = vector(30.0, 100f)
        assertEquals(GestureSector.RIGHT, OrbGestureClassifier.sectorOf(x30, y30))
        val (x60, y60) = vector(60.0, 100f)
        assertEquals(GestureSector.UP, OrbGestureClassifier.sectorOf(x60, y60))
        val (x120, y120) = vector(120.0, 100f)
        assertEquals(GestureSector.UP, OrbGestureClassifier.sectorOf(x120, y120))
        val (x150, y150) = vector(150.0, 100f)
        assertEquals(GestureSector.LEFT, OrbGestureClassifier.sectorOf(x150, y150))
        val (x240, y240) = vector(240.0, 100f)
        assertEquals(GestureSector.DOWN, OrbGestureClassifier.sectorOf(x240, y240))
        val (x300, y300) = vector(300.0, 100f)
        assertEquals(GestureSector.DOWN, OrbGestureClassifier.sectorOf(x300, y300))
        val (x330, y330) = vector(330.0, 100f)
        assertEquals(GestureSector.RIGHT, OrbGestureClassifier.sectorOf(x330, y330))

        // 8 个角度 × 3 个距离（贴边右侧）
        val angles = listOf(0.0, 30.0, 60.0, 90.0, 120.0, 150.0, 180.0, 270.0)
        val expected = mapOf(
            0.0 to listOf(NavigationIntent.NONE, NavigationIntent.NONE, NavigationIntent.NONE),
            30.0 to listOf(NavigationIntent.NONE, NavigationIntent.NONE, NavigationIntent.NONE),
            60.0 to listOf(NavigationIntent.NONE, NavigationIntent.NONE, NavigationIntent.OPEN_APP),
            90.0 to listOf(NavigationIntent.NONE, NavigationIntent.NONE, NavigationIntent.OPEN_APP),
            120.0 to listOf(NavigationIntent.NONE, NavigationIntent.NONE, NavigationIntent.OPEN_APP),
            150.0 to listOf(NavigationIntent.BACK, NavigationIntent.HOME, NavigationIntent.HOME),
            180.0 to listOf(NavigationIntent.BACK, NavigationIntent.HOME, NavigationIntent.HOME),
            270.0 to listOf(NavigationIntent.NONE, NavigationIntent.NONE, NavigationIntent.RECENTS)
        )
        for (angle in angles) {
            for ((idx, distance) in listOf(99f, 100f, 101f).withIndex()) {
                val (dx, dy) = vector(angle, distance)
                assertEquals(
                    "angle=$angle distance=$distance",
                    expected.getValue(angle)[idx],
                    OrbGestureClassifier.classify(dx, dy, EdgeSide.RIGHT)
                )
            }
        }
    }

    @Test
    fun t5_leftEdgeSwapsHorizontalActions() {
        val (left99x, left99y) = vector(180.0, 99f)
        val (left101x, left101y) = vector(180.0, 101f)
        val (right99x, right99y) = vector(0.0, 99f)
        val (right101x, right101y) = vector(0.0, 101f)
        // 贴边右侧：左向内，右向外；贴边左侧反之
        assertEquals(NavigationIntent.BACK, OrbGestureClassifier.classify(left99x, left99y, EdgeSide.RIGHT))
        assertEquals(NavigationIntent.HOME, OrbGestureClassifier.classify(left101x, left101y, EdgeSide.RIGHT))
        assertEquals(NavigationIntent.NONE, OrbGestureClassifier.classify(right99x, right99y, EdgeSide.RIGHT))
        assertEquals(NavigationIntent.NONE, OrbGestureClassifier.classify(right101x, right101y, EdgeSide.RIGHT))
        assertEquals(NavigationIntent.NONE, OrbGestureClassifier.classify(left99x, left99y, EdgeSide.LEFT))
        assertEquals(NavigationIntent.BACK, OrbGestureClassifier.classify(right99x, right99y, EdgeSide.LEFT))
        assertEquals(NavigationIntent.HOME, OrbGestureClassifier.classify(right101x, right101y, EdgeSide.LEFT))
    }

    @Test
    fun t6_allNavigationIntentsReachable() {
        val produced = mutableSetOf<NavigationIntent>()
        produced.add(OrbGestureClassifier.classify(0f, -120f, EdgeSide.RIGHT))
        produced.add(OrbGestureClassifier.classify(0f, 120f, EdgeSide.RIGHT))
        produced.add(OrbGestureClassifier.classify(-50f, 0f, EdgeSide.RIGHT))
        produced.add(OrbGestureClassifier.classify(-150f, 0f, EdgeSide.RIGHT))
        produced.add(OrbGestureClassifier.classify(0f, -10f, EdgeSide.RIGHT))
        assertEquals(
            setOf(NavigationIntent.OPEN_APP, NavigationIntent.RECENTS, NavigationIntent.BACK, NavigationIntent.HOME, NavigationIntent.NONE),
            produced
        )
        assertEquals(5, NavigationIntent.entries.size)
        assertNotNull(PressOutcome.Click)
    }

    @Test
    fun t7_expandAndFocusLossAreIdempotent() {
        for (ratio in listOf(40, 90)) {
            val snap = snapshot(ratio = ratio)
            assertTrue(snap.isHalfHidden)
            val rest = OrbGeometryCalculator.compute(snap, screen, expanded = false)
            assertEquals(rest.diameterDp * ratio / 100f, rest.visibleWidthDp, 0.001f)

            val controller = OrbRevealController()
            assertTrue(controller.onClick(snap))
            val expanded = OrbGeometryCalculator.compute(snap, screen, expanded = controller.expanded)
            assertEquals(expanded.diameterDp, expanded.visibleWidthDp, 0.001f)
            assertEquals(expanded.diameterDp, expanded.visibleRect.width, 0.01f)
            assertEquals(snap.ratioPercent, 40 + (ratio - 40)) // 设置比例本身不变
            assertTrue(controller.onClick(snap).not())

            // 三种失焦源分别单独触发一次
            for (source in FocusLossSource.entries) {
                val c = OrbRevealController()
                c.onClick(snap)
                assertTrue(c.onFocusLost(source))
                assertFalse(c.expanded)
                assertFalse(c.onFocusLost(source))
                val collapsed = OrbGeometryCalculator.compute(snap, screen, expanded = c.expanded)
                assertEquals(rest.visibleWidthDp, collapsed.visibleWidthDp, 0.001f)
                assertEquals(rest.centerXDp, collapsed.centerXDp, 0.001f)
            }
        }
        // 已完整显示时点击无动作
        val full = OrbRevealController()
        assertFalse(full.onClick(snapshot(ratio = 100)))
        assertFalse(full.expanded)
    }

    @Test
    fun t8_reboundParamsSameForAllPaths() {
        val reference = OrbRebound.paramsFor(ReboundTrigger.GESTURE_END)
        assertEquals(200L, reference.durationMs)
        assertEquals(0.2f, reference.controlX1, 0f)
        assertEquals(0f, reference.controlY1, 0f)
        assertEquals(0f, reference.controlX2, 0f)
        assertEquals(1f, reference.controlY2, 0f)
        for (trigger in ReboundTrigger.entries) {
            assertEquals(reference, OrbRebound.paramsFor(trigger))
            assertEquals(reference, OrbRebound.PARAMS)
        }
    }

    @Test
    fun fr2_sixteenCombinationsFitScreenAndAvoidSystemBars() {
        for (size in listOf(60, 100, 200)) {
            for (ratio in listOf(40, 100)) {
                for (side in EdgeSide.entries) {
                    for (height in OrbHeightSlot.entries) {
                        val geo = OrbGeometryCalculator.compute(snapshot(size, ratio, side, height), screen)
                        val rect = geo.visibleRect
                        assertTrue(rect.left >= 0f)
                        assertTrue(rect.top >= screen.statusBarInsetDp - 0.01f)
                        assertTrue(rect.right <= screen.widthDp + 0.01f)
                        assertTrue(rect.bottom <= screen.heightDp - screen.gestureBottomInsetDp + 0.01f)
                        assertFalse(rect.isEmpty)
                    }
                }
            }
        }
    }

    @Test
    fun fr2_recomputeAfterRotationAndDensityChange() {
        val snap = snapshot(size = 100, ratio = 60, side = EdgeSide.RIGHT)
        val landscape = ScreenMetrics(widthDp = 2000f, heightDp = 1000f, statusBarInsetDp = 24f, gestureBottomInsetDp = 16f)
        val g = OrbGeometryCalculator.compute(snap, landscape)
        assertEquals(2000f - g.visibleWidthDp, g.windowRect.left, 0.001f)
        assertTrue(g.visibleRect.top >= 24f)
        assertTrue(g.visibleRect.bottom <= 1000f - 16f)
    }

    @Test
    fun fr3_hitZoneCoversWholeBallAndEdgesAndDeadzoneIndependentOfBallSize() {
        // 完整球（100%）右贴边：可见球 (950,975)-(1000,1025)，热区 (930,963)-(1000,1037)
        val full = OrbGeometryCalculator.compute(snapshot(size = 100), screen)
        assertEquals(RectD(930f, 963f, 1000f, 1037f), full.hitZoneRect)
        assertTrue(full.hitZoneContains(975f, 1000f))
        assertTrue(full.hitZoneContains(952f, 1000f))
        assertTrue(full.hitZoneContains(1000f, 1000f))
        assertTrue(full.hitZoneContains(930f, 963f))
        assertFalse(full.hitZoneContains(929.9f, 1000f))
        assertFalse(full.hitZoneContains(975f, 962.9f))

        // 半隐藏 40%：球心 x=1005，可见球 (980,975)-(1000,1025)，热区 (960,963)-(1000,1037)
        val half = OrbGeometryCalculator.compute(snapshot(size = 100, ratio = 40), screen)
        assertEquals(RectD(960f, 963f, 1000f, 1037f), half.hitZoneRect)
        assertTrue(half.hitZoneContains(1000f, 1000f))
        assertTrue(half.hitZoneContains(985f, 1000f))
        assertTrue(half.hitZoneContains(960f, 1000f))
        assertFalse(half.hitZoneContains(959.9f, 1000f))

        // 左贴边对称：可见球 (0,975)-(50,1025)，热区 (0,963)-(70,1037)
        val left = OrbGeometryCalculator.compute(snapshot(size = 100, side = EdgeSide.LEFT), screen)
        assertEquals(RectD(0f, 963f, 70f, 1037f), left.hitZoneRect)
        assertTrue(left.hitZoneContains(0f, 1000f))
        assertTrue(left.hitZoneContains(70f, 1000f))
        assertFalse(left.hitZoneContains(70.1f, 1000f))

        // 60% / 200% 尺寸下整个球体可见区域都在热区内
        for (size in listOf(60, 200)) {
            val g = OrbGeometryCalculator.compute(snapshot(size = size), screen)
            assertTrue(g.hitZoneContains(g.centerXDp, g.centerYDp))
            assertTrue(g.hitZoneContains(g.visibleRect.left + 0.1f, g.centerYDp))
            assertTrue(g.hitZoneContains(g.visibleRect.right - 0.1f, g.centerYDp))
        }

        // 位移死区仍为绝对 12dp，不随尺寸缩放：12dp 内不定态，13dp 起拖
        for (size in listOf(60, 200)) {
            val tracker = OrbPressTracker()
            tracker.onDown(0f, 0f, 0L)
            assertNull(tracker.onMove(12f, 0f, 100L))
            assertEquals(DragMode.QUICK_GESTURE, tracker.onMove(13f, 0f, 100L))
        }
    }

    @Test
    fun fr4_cancelEndsTrackingWithoutOutcome() {
        val tracker = OrbPressTracker()
        tracker.onDown(0f, 0f, 0L)
        assertEquals(DragMode.QUICK_GESTURE, tracker.onMove(20f, 0f, 100L))
        tracker.onCancel()
        assertFalse(tracker.isTracking)
        assertNull(tracker.mode)
        assertEquals(PressOutcome.None, tracker.onUp(20f, 0f, 200L))
    }
}
