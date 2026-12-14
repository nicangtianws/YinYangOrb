package top.himenosena.yinyangorb.platform.syscap

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale
import top.himenosena.yinyangorb.core.capture.CaptureLayout
import top.himenosena.yinyangorb.core.capture.CaptureNode
import top.himenosena.yinyangorb.core.common.RectD

/**
 * 无障碍节点读取：结构化列表（文本、包围盒、包名、层级、序号），
 * 在此层完成可见性过滤（不可见、零尺寸剔除）。
 */
class AccessibilityNodeReader(private val density: Float) {

    private data class NodeTask(
        val node: AccessibilityNodeInfo,
        val parentId: Int?,
        val depth: Int,
        val index: Int,
        val forcedParentLayout: CaptureLayout?
    )

    fun read(root: AccessibilityNodeInfo): List<CaptureNode> {
        val result = ArrayList<CaptureNode>()
        val queue = ArrayDeque<NodeTask>()
        queue.add(NodeTask(root, null, 0, 0, null))
        var nextId = 0
        while (queue.isNotEmpty() && result.size < MAX_NODES) {
            val task = queue.removeFirst()
            val node = task.node
            val bounds = Rect()
            try {
                node.getBoundsInScreen(bounds)
            } catch (_: Throwable) {
                bounds.setEmpty()
            }
            val visible = try {
                node.isVisibleToUser && !bounds.isEmpty && bounds.width() > 0 && bounds.height() > 0
            } catch (_: Throwable) {
                false
            }
            val id = nextId++
            if (visible && density > 0f) {
                val text = extractText(node)
                val pkg = try {
                    node.packageName?.toString() ?: ""
                } catch (_: Throwable) {
                    ""
                }
                val layout = task.forcedParentLayout ?: classifyLayout(node)
                val dpBounds = RectD(
                    bounds.left / density,
                    bounds.top / density,
                    bounds.right / density,
                    bounds.bottom / density
                )
                result.add(
                    CaptureNode(
                        id = id,
                        parentId = task.parentId,
                        text = text,
                        bounds = dpBounds,
                        packageName = pkg,
                        depth = task.depth,
                        indexInParent = task.index,
                        layout = layout
                    )
                )
                val childCount = try {
                    node.childCount
                } catch (_: Throwable) {
                    0
                }
                for (i in 0 until childCount) {
                    val child = try {
                        node.getChild(i)
                    } catch (_: Throwable) {
                        null
                    } ?: continue
                    queue.add(NodeTask(child, id, task.depth + 1, i, null))
                }
            }
            try {
                if (node !== root) node.recycle()
            } catch (_: Throwable) {
                // 忽略回收异常
            }
        }
        return result
    }

    private fun extractText(node: AccessibilityNodeInfo): String {
        return try {
            val text = node.text?.toString()
            if (!text.isNullOrBlank()) {
                text
            } else {
                node.contentDescription?.toString() ?: ""
            }
        } catch (_: Throwable) {
            ""
        }
    }

    private fun classifyLayout(node: AccessibilityNodeInfo): CaptureLayout {
        val className = try {
            node.className?.toString()?.lowercase(Locale.US) ?: ""
        } catch (_: Throwable) {
            ""
        }
        val collection = try {
            node.collectionInfo
        } catch (_: Throwable) {
            null
        }
        if (collection != null && (collection.rowCount > 1 || collection.columnCount > 1)) {
            return CaptureLayout.TABLE
        }
        return when {
            className.contains("tablelayout") || className.contains("gridview") -> CaptureLayout.TABLE
            else -> CaptureLayout.FLOW
        }
    }

    companion object {
        private const val MAX_NODES = 2000
    }
}
