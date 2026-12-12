package app.yunxia.feature.preview

import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.ReadingProgress
import app.yunxia.core.data.UiError
import kotlin.math.roundToInt

/** A missing ETag is not evidence of a changed document. */
internal fun ReadingProgress?.hasChanged(current: String?): Boolean {
    val old = this?.eTag?.trim()?.trim('"')
    val new = current?.trim()?.trim('"')
    return !old.isNullOrEmpty() && !new.isNullOrEmpty() && old != new
}

internal fun Float.safeFraction(): Float = if (isFinite()) coerceIn(0f, 1f) else 0f
internal fun Float.percent(): String = "${(safeFraction() * 100).roundToInt()}%"
internal fun Int.safePage(pageCount: Int) = coerceIn(1, pageCount.coerceAtLeast(1))

/** Only a confirmed missing object may offer removal of an unreachable favorite. */
internal fun UiError?.mayRemoveFavorite(): Boolean = this == null || kind == ErrorKind.NotFound

internal data class Section(val title: String, val level: Int, val index: Int)

internal fun List<MdBlock>.sections(): List<Section> = mapIndexedNotNull { index, block ->
    val heading = block as? MdBlock.Heading ?: return@mapIndexedNotNull null
    val title = heading.inlines.joinToString("") {
        when (it) {
            is MdInline.Text -> it.text
            is MdInline.Bold -> it.text
            is MdInline.Italic -> it.text
            is MdInline.BoldItalic -> it.text
            is MdInline.Strike -> it.text
            is MdInline.Code -> it.code
            is MdInline.Link -> it.label
        }
    }.trim()
    if (title.isEmpty()) null else Section(title, heading.level, index)
}

internal data class TextAnchor(val index: Int, val withinItem: Float)

/**
 * Store one logical position for both Markdown and its source. A paragraph, table or code
 * fence can cover many source lines. Keep a fractional offset inside such blocks so a font
 * change, a different display width or a long single-line document don't reset the reader.
 */
internal class TextPositions(
    private val count: Int,
    private val blockLines: List<Int> = emptyList(),
    private val sourceSize: Int = count,
) {
    private val mapped = count > 0 && blockLines.size == count && sourceSize > 0
    private val size = (if (mapped) sourceSize else count).coerceAtLeast(1)

    private fun start(index: Int): Int = when {
        index <= 0 -> 0
        index >= count -> size
        mapped -> blockLines[index]
        else -> index
    }

    fun fraction(index: Int, withinItem: Float = 0f): Float {
        if (count == 0 || index < 0) return 0f
        if (index >= count) return 1f
        val first = start(index)
        return ((first + (start(index + 1) - first) * withinItem.safeFraction()) / size).safeFraction()
    }

    fun anchor(fraction: Float): TextAnchor {
        if (count <= 0) return TextAnchor(0, 0f)
        val offset = fraction.safeFraction() * size
        // Undo sub-pixel rounding at the exact start of a chapter.
        val line = (offset + 0.0001f).toInt().coerceIn(0, size - 1)
        val index = if (mapped) {
            val found = blockLines.binarySearch(line)
            if (found >= 0) found else (-found - 2).coerceAtLeast(0)
        } else line
        val first = start(index)
        return TextAnchor(index, ((offset - first) / (start(index + 1) - first).coerceAtLeast(1)).safeFraction())
    }
}

internal fun ContentState.Text.positions(rich: Boolean): TextPositions = when {
    rich && textKind == TextKind.Markdown -> TextPositions(markdownBlocks.size, blockLines, lines.size)
    rich && csv != null -> TextPositions(csv.rows.size + 1)
    rich && prettyJsonLines != null -> TextPositions(prettyJsonLines.size)
    else -> TextPositions(lines.size)
}
