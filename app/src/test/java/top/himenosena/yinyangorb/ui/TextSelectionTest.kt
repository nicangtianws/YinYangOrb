package top.himenosena.yinyangorb.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextSelectionTest {

    @Test
    fun togglesCharactersAndSupportsMultipleDisjointSelections() {
        var selected = emptySet<Int>()
        selected = toggledSelection(selected, 0, 5)
        selected = toggledSelection(selected, 2, 5)
        assertEquals(setOf(0, 2), selected)
        // 再次点击同一字符取消
        selected = toggledSelection(selected, 0, 5)
        assertEquals(setOf(2), selected)
        // 越界忽略
        assertEquals(selected, toggledSelection(selected, -1, 5))
        assertEquals(selected, toggledSelection(selected, 5, 5))
    }

    @Test
    fun runsMergeAdjacentCharsAndSelectedTextKeepsOriginalOrder() {
        val text = "ab\ncd"
        val selected = setOf(0, 1, 2, 3, 4)
        // 换行索引 2 不参与选区渲染，区间 0-2 与 3-5 分开
        assertEquals(listOf(TextSelectionRun(0, 2), TextSelectionRun(3, 5)), selectionRuns(text, selected))
        assertEquals("abcd", selectedText(text, selected))
        assertEquals("", selectedText(text, emptySet()))
        assertTrue(selectionRuns(text, emptySet()).isEmpty())
    }
}
