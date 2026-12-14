package top.himenosena.yinyangorb.core.capture

import kotlin.math.abs
import top.himenosena.yinyangorb.core.common.Thresholds

/** 取词文本规整。 */
object CaptureTextNormalizer {
    fun normalize(raw: String): String {
        if (raw.isEmpty()) return ""
        val normalizedNewlines = raw.replace("\r\n", "\n").replace('\r', '\n')
        val result = ArrayList<String>()
        for (line in normalizedNewlines.split('\n')) {
            val trimmed = line.trim { it.isWhitespace() || it == '\u3000' }
            if (trimmed.isNotEmpty()) result.add(trimmed)
        }
        return result.joinToString("\n")
    }
}

/**
 * 多节点合并（纯函数）：
 * - 常规流式布局：从上到下（bounds.top），同层从外到内（depth 升序、indexInParent、id）。
 * - 表格 / 多列布局：表格整体作为一块，内部从左到右、再从上到下（行优先），行内以空格连接、行间换行。
 * - 混合布局：表格块按外层位置插入，外层段落保持流式顺序。
 * - 排除本应用包名节点及其整棵子树；空集合、全空文本、纯空白不抛异常。
 */
object CaptureTextMerger {
    private data class Block(
        val top: Float,
        val depth: Int,
        val order: Int,
        val text: String
    )

    fun merge(nodes: List<CaptureNode>, ownPackageName: String): String {
        if (nodes.isEmpty()) return ""
        val excluded = excludedIds(nodes, ownPackageName)
        val allowed = nodes.filter { it.id !in excluded }
        if (allowed.isEmpty()) return ""

        val byId = allowed.associateBy { it.id }
        val orderIndex = allowed.withIndex().associate { (index, node) -> node.id to index }
        val tableRoots = allowed
            .filter { it.layout != CaptureLayout.FLOW }
            .sortedWith(compareBy({ it.bounds.top }, { it.bounds.left }, { it.id }))

        val assignedTableRoot = mutableMapOf<Int, Int>()
        for (node in allowed) {
            var current: CaptureNode? = node
            while (current != null) {
                if (current.layout != CaptureLayout.FLOW) {
                    assignedTableRoot[node.id] = current.id
                    break
                }
                current = current.parentId?.let { byId[it] }
            }
        }

        val blocks = ArrayList<Block>()

        for (root in tableRoots) {
            // 只处理最外层表格容器（嵌套表格由外层统一行列排序）
            if (assignedTableRoot[root.id] != root.id) continue
            val members = allowed.filter { assignedTableRoot[it.id] == root.id }
            val tableText = formatTable(members)
            if (tableText.isNotBlank()) {
                blocks.add(Block(root.bounds.top, root.depth, orderIndex[root.id] ?: Int.MAX_VALUE, tableText))
            }
        }

        val flowNodes = allowed
            .filter { it.id !in assignedTableRoot }
            .sortedWith(
                compareBy<CaptureNode>(
                    { it.bounds.top },
                    { it.depth },
                    { it.indexInParent },
                    { it.id }
                )
            )
        for (node in flowNodes) {
            val text = node.text.trim { it.isWhitespace() || it == '\u3000' }
            if (text.isNotEmpty()) {
                blocks.add(Block(node.bounds.top, node.depth, orderIndex[node.id] ?: Int.MAX_VALUE, text))
            }
        }

        blocks.sortWith(
            compareBy<Block>(
                { it.top },
                { it.depth },
                { it.order }
            )
        )
        return CaptureTextNormalizer.normalize(blocks.joinToString("\n") { it.text })
    }

    private fun formatTable(members: List<CaptureNode>): String {
        if (members.isEmpty()) return ""
        val sorted = members.sortedWith(
            compareBy<CaptureNode>(
                { it.bounds.top },
                { it.bounds.left },
                { it.depth },
                { it.indexInParent },
                { it.id }
            )
        )
        val rows = ArrayList<MutableList<CaptureNode>>()
        for (node in sorted) {
            if (node.text.isBlank()) continue
            val lastRow = rows.lastOrNull()
            if (lastRow == null) {
                rows.add(mutableListOf(node))
            } else {
                val rowTop = lastRow.minOf { it.bounds.top }
                if (abs(node.bounds.top - rowTop) <= Thresholds.TABLE_ROW_TOLERANCE_DP) {
                    lastRow.add(node)
                } else {
                    rows.add(mutableListOf(node))
                }
            }
        }
        val lines = rows.mapNotNull { row ->
            val line = row.sortedWith(
                compareBy<CaptureNode>(
                    { it.bounds.left },
                    { it.depth },
                    { it.indexInParent },
                    { it.id }
                )
            ).mapNotNull { it.text.trim { c -> c.isWhitespace() || c == '\u3000' }.takeIf { s -> s.isNotEmpty() } }
                .joinToString(" ")
            line.takeIf { it.isNotBlank() }
        }
        return lines.joinToString("\n")
    }

    internal fun excludedIds(nodes: List<CaptureNode>, ownPackageName: String): Set<Int> {
        if (ownPackageName.isEmpty()) return emptySet()
        val byId = nodes.associateBy { it.id }
        val excluded = HashSet<Int>()
        for (node in nodes) {
            if (node.packageName == ownPackageName) {
                excluded.add(node.id)
                continue
            }
            var parentId = node.parentId
            while (parentId != null) {
                val parent = byId[parentId] ?: break
                if (parent.packageName == ownPackageName) {
                    excluded.add(node.id)
                    break
                }
                parentId = parent.parentId
            }
        }
        return excluded
    }
}

/** 定位点解析：找定位点所在最小文本节点，合并其子树文本并给出红框。 */
object CaptureTargetResolver {
    fun resolve(
        nodes: List<CaptureNode>,
        ownPackageName: String,
        pointXDp: Float,
        pointYDp: Float,
        screenWidthDp: Float,
        screenHeightDp: Float
    ): CaptureResolution? {
        if (nodes.isEmpty()) return null
        val excluded = CaptureTextMerger.excludedIds(nodes, ownPackageName)
        val allowed = nodes.filter { it.id !in excluded }
        if (allowed.isEmpty()) return null
        val hits = allowed.filter { it.bounds.contains(pointXDp, pointYDp) }
        if (hits.isEmpty()) return null
        val textHits = hits.filter { it.text.isNotBlank() }
        val candidates = textHits.ifEmpty { hits }
        val target = candidates.minWithOrNull(
            compareBy<CaptureNode>(
                { if (it.bounds.area <= 0f) Float.MAX_VALUE else it.bounds.area },
                { -it.depth },
                { it.id }
            )
        ) ?: return null

        val subtreeIds = collectSubtreeIds(target.id, allowed)
        val subtree = allowed.filter { it.id in subtreeIds }
        val text = CaptureTextMerger.merge(subtree, ownPackageName)
        val box = CaptureRedBox.compute(target.bounds, screenWidthDp, screenHeightDp)
        return CaptureResolution(text = text, targetBounds = box)
    }

    private fun collectSubtreeIds(rootId: Int, nodes: List<CaptureNode>): Set<Int> {
        val childrenByParent = nodes.groupBy { it.parentId }
        val result = HashSet<Int>()
        val stack = ArrayDeque<Int>()
        stack.add(rootId)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            if (!result.add(current)) continue
            childrenByParent[current]?.forEach { stack.add(it.id) }
        }
        return result
    }
}
