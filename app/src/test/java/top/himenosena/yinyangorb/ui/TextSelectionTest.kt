package top.himenosena.yinyangorb.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextSelectionTest {

    @Test
    fun dragFromUnselectedCharacterSelectsWholeCoveredRange() {
        val text = "abcdef"
        // 从未选中的字符开始拖动，覆盖 0..5 全部字符，即使中间未选中也全部设为目标状态
        val selected = applySelectionRange(
            text = text,
            initialSelected = emptySet(),
            anchorIndex = 0,
            currentIndex = 5,
            targetSelected = true
        )
        assertEquals((0..5).toSet(), selected)

        // 反向拖动同样覆盖 anchor..current 连续区间
        val reverse = applySelectionRange(
            text = text,
            initialSelected = emptySet(),
            anchorIndex = 4,
            currentIndex = 1,
            targetSelected = true
        )
        assertEquals(setOf(1, 2, 3, 4), reverse)
    }

    @Test
    fun dragFromSelectedCharacterDeselectsWholeRangeRegardlessOfEachCharState() {
        val text = "abcdef"
        // 初始仅 1、4 被选中；从已选中的 1 开始拖动到 4：区间 1..4 全部设为目标状态（取消），
        // 不会因为 2/3 原本未选中而反向选中，区间外字符保持不变
        val initial = setOf(0, 1, 4)
        val selected = applySelectionRange(
            text = text,
            initialSelected = initial,
            anchorIndex = 1,
            currentIndex = 4,
            targetSelected = false
        )
        assertEquals(setOf(0), selected)
    }

    @Test
    fun targetStateFixedByAnchorWhileCoverageExpandsAndShrinks() {
        val text = "abcdef"
        val initial = setOf(1)
        // 从已选中的 1 开始，向右拖到 4：取消 1..4
        val extended = applySelectionRange(text, initial, 1, 4, false)
        assertEquals(emptySet<Int>(), extended)
        // 拖回 2：覆盖区间缩小为 1..2，3..4 恢复手势开始前状态（未选中）
        val shrunk = applySelectionRange(text, initial, 1, 2, false)
        assertEquals(emptySet<Int>(), shrunk)
        // 若初始选中 3..4，拖回后 3..4 应恢复为选中
        val initialWithTail = setOf(1, 3, 4)
        val shrunkRestore = applySelectionRange(text, initialWithTail, 1, 2, false)
        assertEquals(setOf(3, 4), shrunkRestore)
    }

    @Test
    fun lineBreaksAreNeverSelected() {
        val text = "ab\ncd"
        val selected = applySelectionRange(
            text = text,
            initialSelected = emptySet(),
            anchorIndex = 0,
            currentIndex = 4,
            targetSelected = true
        )
        assertEquals(setOf(0, 1, 3, 4), selected)
        assertEquals(listOf(TextSelectionRun(0, 2), TextSelectionRun(3, 5)), selectionRuns(text, selected))
        assertEquals("abcd", selectedText(text, selected))
        assertEquals("", selectedText(text, emptySet()))
        assertTrue(selectionRuns(text, emptySet()).isEmpty())
    }
}
