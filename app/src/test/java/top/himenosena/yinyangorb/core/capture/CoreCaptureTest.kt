package top.himenosena.yinyangorb.core.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.himenosena.yinyangorb.core.common.RectD
import top.himenosena.yinyangorb.core.orb.NavigationIntent
import top.himenosena.yinyangorb.core.orb.OrbGestureClassifier
import top.himenosena.yinyangorb.core.orb.OrbPressTracker
import top.himenosena.yinyangorb.core.orb.PressOutcome
import top.himenosena.yinyangorb.core.settings.EdgeSide

class CoreCaptureTest {
    private val ownPkg = "top.himenosena.yinyangorb"

    private fun node(
        id: Int,
        text: String = "",
        l: Float = 0f,
        t: Float = 0f,
        r: Float = 0f,
        b: Float = 0f,
        parentId: Int? = null,
        pkg: String = "com.example.target",
        depth: Int = 0,
        index: Int = 0,
        layout: CaptureLayout = CaptureLayout.FLOW
    ) = CaptureNode(id, parentId, text, RectD(l, t, r, b), pkg, depth, index, layout)

    @Test
    fun t1_emptySingleAndEmptyTextInputsDoNotThrow() {
        assertEquals("", CaptureTextMerger.merge(emptyList(), ownPkg))
        val single = node(1, text = "Hello", l = 0f, t = 0f, r = 100f, b = 20f)
        assertEquals("Hello", CaptureTextMerger.merge(listOf(single), ownPkg))
        val emptyText = node(2, text = "   ", l = 0f, t = 0f, r = 50f, b = 20f)
        assertEquals("", CaptureTextMerger.merge(listOf(emptyText), ownPkg))
    }

    @Test
    fun t2_ownPackageSubtreeIsFullyExcluded() {
        val nodes = listOf(
            node(1, text = "OWN", l = 0f, t = 0f, r = 50f, b = 20f, pkg = ownPkg),
            node(2, text = "ownChild", l = 0f, t = 0f, r = 50f, b = 20f, parentId = 1, depth = 1),
            node(3, text = "ownGrandChild", l = 0f, t = 0f, r = 50f, b = 20f, parentId = 2, depth = 2),
            node(4, text = "Visible", l = 0f, t = 100f, r = 100f, b = 120f, pkg = "com.other")
        )
        assertEquals("Visible", CaptureTextMerger.merge(nodes, ownPkg))
        val onlyOwn = nodes.take(3)
        assertEquals("", CaptureTextMerger.merge(onlyOwn, ownPkg))
    }

    @Test
    fun t3_flowMergeTopToBottomOuterToInnerStableOnShuffledInput() {
        val nodes = listOf(
            node(1, "第一段第一行", 0f, 100f, 300f, 130f, index = 0),
            node(2, "第一段第二行", 0f, 150f, 300f, 180f, index = 1),
            node(3, "第二段", 0f, 250f, 300f, 280f, index = 2)
        )
        val expected = "第一段第一行\n第一段第二行\n第二段"
        assertEquals(expected, CaptureTextMerger.merge(nodes, ownPkg))
        assertEquals(expected, CaptureTextMerger.merge(nodes.reversed(), ownPkg))
        assertEquals(expected, CaptureTextMerger.merge(listOf(nodes[2], nodes[0], nodes[1]), ownPkg))

        // 同层从外到内
        val nested = listOf(
            node(11, "外层", 0f, 10f, 300f, 100f, depth = 0, index = 0),
            node(12, "内层", 10f, 10f, 200f, 50f, parentId = 11, depth = 1, index = 0),
            node(13, "下一行", 0f, 200f, 300f, 230f, depth = 0, index = 1)
        )
        assertEquals("外层\n内层\n下一行", CaptureTextMerger.merge(nested.reversed(), ownPkg))

        // 同一行两段按 indexInParent
        val sameLine = listOf(
            node(21, "左段", 0f, 10f, 100f, 40f, depth = 1, index = 0),
            node(22, "右段", 120f, 10f, 220f, 40f, depth = 1, index = 1)
        )
        assertEquals("左段\n右段", CaptureTextMerger.merge(sameLine, ownPkg))
    }

    @Test
    fun t4_tableRowMajorAndMixedLayout() {
        val table = listOf(
            node(1, "", 0f, 100f, 300f, 200f, layout = CaptureLayout.TABLE),
            node(2, "A", 0f, 100f, 90f, 140f, parentId = 1, depth = 1, index = 0),
            node(3, "B", 100f, 100f, 190f, 140f, parentId = 1, depth = 1, index = 1),
            node(4, "C", 200f, 100f, 290f, 140f, parentId = 1, depth = 1, index = 2),
            node(5, "D", 0f, 150f, 90f, 190f, parentId = 1, depth = 1, index = 3),
            node(6, "E", 100f, 150f, 190f, 190f, parentId = 1, depth = 1, index = 4),
            node(7, "F", 200f, 150f, 290f, 190f, parentId = 1, depth = 1, index = 5)
        )
        assertEquals("A B C\nD E F", CaptureTextMerger.merge(table, ownPkg))
        assertEquals("A B C\nD E F", CaptureTextMerger.merge(table.reversed(), ownPkg))

        // 混合布局：外层段落保持流式，表格整体插入
        val mixed = listOf(
            node(10, "P1", 0f, 0f, 300f, 30f, index = 0),
            node(11, "", 0f, 100f, 300f, 200f, index = 1, layout = CaptureLayout.TABLE),
            node(12, "A", 0f, 100f, 90f, 140f, parentId = 11, depth = 1, index = 0),
            node(13, "B", 100f, 100f, 190f, 140f, parentId = 11, depth = 1, index = 1),
            node(14, "C", 200f, 100f, 290f, 140f, parentId = 11, depth = 1, index = 2),
            node(15, "D", 0f, 150f, 90f, 190f, parentId = 11, depth = 1, index = 3),
            node(16, "E", 100f, 150f, 190f, 190f, parentId = 11, depth = 1, index = 4),
            node(17, "F", 200f, 150f, 290f, 190f, parentId = 11, depth = 1, index = 5),
            node(18, "P2", 0f, 300f, 300f, 330f, index = 2)
        )
        assertEquals("P1\nA B C\nD E F\nP2", CaptureTextMerger.merge(mixed, ownPkg))

        // 多列布局走同样行列规则
        val columns = listOf(
            node(30, "", 0f, 0f, 300f, 100f, layout = CaptureLayout.MULTI_COLUMN),
            node(31, "C1R1", 200f, 0f, 300f, 40f, parentId = 30, depth = 1, index = 1),
            node(32, "C2R1", 0f, 0f, 100f, 40f, parentId = 30, depth = 1, index = 0),
            node(33, "C1R2", 200f, 50f, 300f, 90f, parentId = 30, depth = 1, index = 3),
            node(34, "C2R2", 0f, 50f, 100f, 90f, parentId = 30, depth = 1, index = 2)
        )
        assertEquals("C2R1 C1R1\nC2R2 C1R2", CaptureTextMerger.merge(columns, ownPkg))
    }

    @Test
    fun t5_normalizationTrimsCollapsesAndHandlesFullWidthSpace() {
        assertEquals("", CaptureTextNormalizer.normalize(""))
        assertEquals("", CaptureTextNormalizer.normalize("   \n\t\n  "))
        assertEquals("", CaptureTextNormalizer.normalize("\u3000\u3000\n\u3000"))
        assertEquals("a\nb", CaptureTextNormalizer.normalize("  a  \n\n\n   b  \n"))
        assertEquals("第一行\n第二行", CaptureTextNormalizer.normalize("\u3000第一行\u3000\r\n\r\n第二行"))
    }

    @Test
    fun t6_crosshairOffsetAndEdgeProgressiveOffset() {
        val center = CaptureCrosshair.compute(500f, 500f, 50f, 1000f, 2000f)
        assertEquals(500f - 25f - 15f, center.xDp, 0.001f)
        assertEquals(500f - 25f - 15f, center.yDp, 0.001f)
        assertEquals(5f, center.sizeDp, 0f)

        // 距右 101/100/99dp：仅 99 产生 +1dp 渐进偏移
        fun crosshairByRightMargin(margin: Float): CrosshairGeometry {
            val cx = 1000f - margin + 40f
            return CaptureCrosshair.compute(cx, 500f, 50f, 1000f, 2000f)
        }
        val m101 = crosshairByRightMargin(101f)
        val m100 = crosshairByRightMargin(100f)
        val m99 = crosshairByRightMargin(99f)
        assertEquals(899f, m101.xDp, 0.001f)
        assertEquals(900f, m100.xDp, 0.001f)
        assertEquals(902f, m99.xDp, 0.001f)

        // 距下 101/100/99dp
        fun crosshairByBottomMargin(margin: Float): CrosshairGeometry {
            val cy = 2000f - margin + 40f
            return CaptureCrosshair.compute(500f, cy, 50f, 1000f, 2000f)
        }
        assertEquals(1899f, crosshairByBottomMargin(101f).yDp, 0.001f)
        assertEquals(1900f, crosshairByBottomMargin(100f).yDp, 0.001f)
        assertEquals(1902f, crosshairByBottomMargin(99f).yDp, 0.001f)

        // 推到最右/最下时被 clamp 在屏幕内（准星完整可见）
        val clamped = CaptureCrosshair.compute(1500f, 2500f, 50f, 1000f, 2000f)
        assertEquals(1000f - 2.5f, clamped.xDp, 0.001f)
        assertEquals(2000f - 2.5f, clamped.yDp, 0.001f)
    }

    @Test
    fun t7_redBoxClipsToScreenAndEmptyWhenOutside() {
        val inside = CaptureRedBox.compute(RectD(10f, 20f, 110f, 120f), 500f, 1000f)
        assertEquals(RectD(10f, 20f, 110f, 120f), inside)
        val crossingBoth = CaptureRedBox.compute(RectD(-50f, -50f, 600f, 1200f), 500f, 1000f)
        assertEquals(RectD(0f, 0f, 500f, 1000f), crossingBoth)
        val crossingLeft = CaptureRedBox.compute(RectD(-20f, 10f, 50f, 60f), 500f, 1000f)
        assertEquals(RectD(0f, 10f, 50f, 60f), crossingLeft)
        val outside = CaptureRedBox.compute(RectD(600f, 1100f, 700f, 1200f), 500f, 1000f)
        assertTrue(outside.isEmpty)
        assertEquals(RectD.EMPTY, outside)
    }

    @Test
    fun t8_targetResolverSelectsSmallestNodeAndMergesSubtree() {
        val nodes = listOf(
            node(1, "", 0f, 0f, 500f, 1000f, index = 0),
            node(2, "段落一", 0f, 100f, 400f, 140f, parentId = 1, depth = 1, index = 0),
            node(3, "段落二", 0f, 160f, 400f, 200f, parentId = 1, depth = 1, index = 1),
            node(4, "自身覆盖层", 0f, 0f, 500f, 1000f, pkg = ownPkg, depth = 1, index = 2)
        )
        val res = CaptureTargetResolver.resolve(nodes, ownPkg, 200f, 120f, 500f, 1000f)
        assertNotNull(res)
        assertEquals("段落一", res!!.text)
        assertEquals(RectD(0f, 100f, 400f, 140f), res.targetBounds)

        // 定位点落在容器但无子文本命中
        val res2 = CaptureTargetResolver.resolve(nodes, ownPkg, 200f, 500f, 500f, 1000f)
        assertNotNull(res2)
        assertEquals("段落一\n段落二", res2!!.text)
        assertNull(CaptureTargetResolver.resolve(emptyList(), ownPkg, 0f, 0f, 500f, 1000f))
        assertNull(CaptureTargetResolver.resolve(nodes, ownPkg, 900f, 900f, 500f, 1000f))
    }

    @Test
    fun fr5_acceptancePressBoundaryAimOnlyAfter500ms() {
        // 按住 <500ms 起拖不进入取词
        val quick = OrbPressTracker()
        quick.onDown(0f, 0f, 0f, 0f, 0L)
        assertEquals(top.himenosena.yinyangorb.core.orb.DragMode.QUICK_GESTURE, quick.onMove(20f, 0f, 499L))
        // ≥500ms 起拖必进入取词
        val aim = OrbPressTracker()
        aim.onDown(0f, 0f, 0f, 0f, 0L)
        assertEquals(top.himenosena.yinyangorb.core.orb.DragMode.AIM_CAPTURE, aim.onMove(20f, 0f, 500L))
        assertTrue(quick.onUp(20f, 0f, 499L) is PressOutcome.Drag)
    }

    @Test
    fun fr5_acceptanceCrosshairAtTopLeftOffset() {
        val g = CaptureCrosshair.compute(300f, 600f, 100f, 1080f, 2400f)
        assertEquals(300f - 50f - 15f, g.xDp, 0.001f)
        assertEquals(600f - 50f - 15f, g.yDp, 0.001f)
        assertEquals(5f, g.sizeDp, 0f)
    }

    @Test
    fun fr5_acceptanceOwnTextNeverLeaksAndEmptyNeverCrashes() {
        val nodes = listOf(
            node(1, "阴阳玉", 0f, 0f, 100f, 100f, pkg = ownPkg),
            node(2, "可读文本", 0f, 100f, 100f, 150f)
        )
        val res = CaptureTargetResolver.resolve(nodes, ownPkg, 50f, 50f, 300f, 300f)
        assertNull(res)
        val res2 = CaptureTargetResolver.resolve(nodes, ownPkg, 50f, 120f, 300f, 300f)
        assertEquals("可读文本", res2?.text)
        assertFalse(res2?.text?.contains("阴阳玉") ?: false)
    }
}
