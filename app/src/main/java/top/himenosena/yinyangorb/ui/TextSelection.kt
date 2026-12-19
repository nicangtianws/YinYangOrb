package top.himenosena.yinyangorb.ui

internal data class TextSelectionRun(val start: Int, val endExclusive: Int)

/**
 * 根据本次手势首字符按下前的状态决定目标状态（取反），
 * 将 anchorIndex 到 currentIndex 的连续区间（跳过换行）统一设为目标状态，区间外保持手势开始前状态。
 */
internal fun applySelectionRange(
    text: String,
    initialSelected: Set<Int>,
    anchorIndex: Int,
    currentIndex: Int,
    targetSelected: Boolean
): Set<Int> {
    if (text.isEmpty()) return initialSelected
    val anchor = anchorIndex.coerceIn(0, text.lastIndex)
    val current = currentIndex.coerceIn(0, text.lastIndex)
    val start = minOf(anchor, current)
    val end = maxOf(anchor, current)
    val result = initialSelected.toMutableSet()
    for (index in start..end) {
        if (text[index] == '\n') {
            result.remove(index)
        } else if (targetSelected) {
            result.add(index)
        } else {
            result.remove(index)
        }
    }
    return result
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
