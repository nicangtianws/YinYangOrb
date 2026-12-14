package top.himenosena.yinyangorb.core.common

/** 纯值类型矩形（dp 坐标系），禁止使用 Android Rect。 */
data class RectD(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val isEmpty: Boolean get() = width <= 0f || height <= 0f
    val area: Float get() = if (isEmpty) 0f else width * height
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f

    fun contains(x: Float, y: Float): Boolean = x >= left && x <= right && y >= top && y <= bottom

    fun intersects(other: RectD): Boolean =
        !isEmpty && !other.isEmpty && left < other.right && other.left < right && top < other.bottom && other.top < bottom

    fun clipTo(clipLeft: Float, clipTop: Float, clipRight: Float, clipBottom: Float): RectD {
        val l = maxOf(left, clipLeft)
        val t = maxOf(top, clipTop)
        val r = minOf(right, clipRight)
        val b = minOf(bottom, clipBottom)
        return if (r <= l || b <= t) EMPTY else RectD(l, t, r, b)
    }

    companion object {
        val EMPTY = RectD(0f, 0f, 0f, 0f)

        fun fromLTRB(left: Float, top: Float, right: Float, bottom: Float): RectD = RectD(left, top, right, bottom)

        fun normalized(x1: Float, y1: Float, x2: Float, y2: Float): RectD =
            RectD(minOf(x1, x2), minOf(y1, y2), maxOf(x1, x2), maxOf(y1, y2))
    }
}
