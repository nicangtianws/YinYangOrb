package top.himenosena.yinyangorb.ui

internal data class TextSelectionRun(val start: Int, val endExclusive: Int)

/** 切换单个字符的选中状态（越界索引忽略）。 */
internal fun toggledSelection(current: Set<Int>, index: Int, length: Int): Set<Int> {
    if (index !in 0 until length) return current
    return if (index in current) current - index else current + index
}

/** 将已选字符索引整理为连续区间，忽略换行与越界索引。 */
internal fun selectionRuns(text: String, selected: Set<Int>): List<TextSelectionRun> {
    val valid = selected
        .filter { it in text.indices && text[it] != '\n' }
        .sorted()
    if (valid.isEmpty()) return emptyList()
    val runs = ArrayList<TextSelectionRun>()
    var start = valid.first()
    var previous = start
    for (i in 1 until valid.size) {
        val current = valid[i]
        if (current == previous + 1) {
            previous = current
        } else {
            runs.add(TextSelectionRun(start, previous + 1))
            start = current
            previous = current
        }
    }
    runs.add(TextSelectionRun(start, previous + 1))
    return runs
}

/** 按原文顺序拼接已选字符；未选择返回空串。 */
internal fun selectedText(text: String, selected: Set<Int>): String {
    if (selected.isEmpty() || text.isEmpty()) return ""
    val builder = StringBuilder()
    for (index in text.indices) {
        if (index in selected && text[index] != '\n') builder.append(text[index])
    }
    return builder.toString()
}
