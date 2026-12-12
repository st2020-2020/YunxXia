package app.yunxia.feature.preview.xlsx

/** A frozen area and the scrolling portion share the same workbook coordinates.
 * A very tall or wide freeze would cover the data on a phone. Temporarily release just that axis.
 */
internal class GridAxis(
    private val axis: Axis,
    frozen: Int,
    private val start: Float,
    length: Float,
    private val scale: Float,
    private val scroll: Float,
) {
    private val end = start + length
    private val fixed = axis[frozen] * scale
    private val locked = frozen > 0 && frozen < axis.count && fixed <= length * .45f
    private val split = if (locked) start + fixed else start
    private val freezeIndex = if (locked) frozen else 0

    inner class Slice(val from: Float, val until: Float, val shift: Float, first: Int, limit: Int) {
        fun edge(index: Int) = start + axis[index] * scale - shift
        val indices = buildList {
            var index = axis.indexAt(maxOf(axis[first], (from - start + shift) / scale))
            while (index < limit && edge(index) < until) {
                if (edge(index + 1) > from && edge(index + 1) > edge(index)) add(index)
                index = if (index + 2 < axis.count && axis[index + 1] == axis[index + 2]) {
                    axis.indexAt(axis[index + 1])
                } else index + 1
            }
        }
    }

    fun slices() = buildList {
        if (locked) add(Slice(start, split, 0f, 0, freezeIndex))
        add(Slice(split, end, scroll, freezeIndex, axis.count))
    }.filter { it.indices.isNotEmpty() }

    fun index(pixel: Float): Int {
        if (pixel < start) return -1
        // Clamp in workbook coordinates before the binary search so a fractional zoom cannot hit a hidden column.
        val boundary = axis[freezeIndex]
        val offset = if (pixel < split) minOf(Math.nextDown(boundary), (pixel - start) / scale)
        else maxOf(boundary, (pixel - start + scroll) / scale)
        return axis.indexAt(offset)
    }

    fun offsetToReveal(first: Int, last: Int): Float {
        if (first < freezeIndex) return scroll
        val low = start + axis[first] * scale
        val high = start + axis[last + 1] * scale
        return when {
            low - scroll < split || high - low > end - split -> low - split
            high - scroll > end -> high - end
            else -> scroll
        }
    }

    fun edge(index: Int, anchor: Int) = start + axis[index] * scale - if (anchor < freezeIndex) 0f else scroll
}
