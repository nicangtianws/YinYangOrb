package top.himenosena.yinyangorb.core.capture

import top.himenosena.yinyangorb.core.common.RectD

/** 节点布局类型：常规流式 / 表格 / 多列。 */
enum class CaptureLayout { FLOW, TABLE, MULTI_COLUMN }

/** 已过滤可见性的节点值类型（dp 坐标）。 */
data class CaptureNode(
    val id: Int,
    val parentId: Int? = null,
    val text: String = "",
    val bounds: RectD = RectD.EMPTY,
    val packageName: String = "",
    val depth: Int = 0,
    val indexInParent: Int = 0,
    val layout: CaptureLayout = CaptureLayout.FLOW
)

/** 定位点解析结果：合并文本 + 目标红框（已裁剪到屏幕）。 */
data class CaptureResolution(
    val text: String,
    val targetBounds: RectD
)

/** 十字准星几何（dp）。 */
data class CrosshairGeometry(
    val xDp: Float,
    val yDp: Float,
    val sizeDp: Float
)
