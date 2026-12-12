package app.yunxia.feature.preview.xlsx

import java.util.zip.ZipFile
import org.xmlpull.v1.XmlPullParser

internal const val MAX_COLUMNS = 16_384
internal const val MAX_ROWS = 1_048_576
internal const val CELL_LIMIT = 100_000

internal data class Address(val row: Int, val col: Int) {
    val label get() = columnName(col) + (row + 1)

    companion object {
        fun parse(reference: String): Address? {
            if (reference.length !in 2..10) return null
            var column = 0
            var i = 0
            while (i < reference.length) {
                val c = reference[i].uppercaseChar()
                if (c !in 'A'..'Z') break
                column = column * 26 + (c - 'A') + 1
                if (column > MAX_COLUMNS) return null
                i++
            }
            if (column == 0 || reference.getOrNull(i) !in '1'..'9') return null
            val row = reference.substring(i).toIntOrNull() ?: return null
            if (row !in 1..MAX_ROWS) return null
            return Address(row - 1, column - 1)
        }
    }
}

internal fun columnName(index: Int): String = buildString {
    var n = index + 1
    while (n > 0) {
        insert(0, 'A' + ((n - 1) % 26))
        n = (n - 1) / 26
    }
}

internal data class Cell(
    val text: String,
    val style: CellFormat = plain,
    val numeric: Boolean = false,
    val formula: String? = null,
    val hasResult: Boolean = true,
    val id: Int = 0,
)

internal data class Merge(val first: Address, val last: Address)

/** No dense row × column matrix. Only the populated cells and actual merge ranges occupy storage. */
internal class Worksheet(
    val cells: Map<Address, Cell>,
    val columns: Axis,
    val rows: Axis,
    private val merges: Map<Int, List<Merge>>,
    val partial: Boolean,
    val frozenRows: Int,
    val frozenColumns: Int,
) {
    fun merge(at: Address): Merge? {
        val ranges = merges[at.row] ?: return null
        val i = ranges.binarySearch {
            when {
                it.last.col < at.col -> -1
                it.first.col > at.col -> 1
                else -> 0
            }
        }
        return ranges.getOrNull(i)
    }

    fun anchor(at: Address) = merge(at)?.first ?: at
}

/** Positions in unscaled dp. Repeated boundaries skip hidden rows/columns without changing Excel addresses. */
internal class Axis(size: Int, length: (Int) -> Float) {
    private val offsets = FloatArray(size + 1).apply {
        for (i in 0 until size) this[i + 1] = this[i] + length(i)
    }
    val count get() = offsets.size - 1
    val total get() = offsets.last()
    operator fun get(index: Int) = offsets[index]

    fun indexAt(offset: Float): Int {
        if (offset < 0f) return -1
        var lo = 0
        var hi = count
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (offsets[mid + 1] > offset) hi = mid else lo = mid + 1
        }
        return lo
    }
}

/** Keep the preview finite even for sheets whose declared dimension is the entire Excel grid. */
internal class SheetReader(private val book: Workbook) {
    private val cells = linkedMapOf<Address, Cell>()
    private val merges = hashMapOf<Int, MutableList<Merge>>()
    private val widths = FloatArray(MAX_COLUMNS) { 96f }
    private val heights = hashMapOf<Int, Float>()
    private val formatter = ValueFormatter(book.date1904)
    private var mergedRows = 0
    private var columnDefinitions = 0
    private var maxCol = -1
    private var maxRow = -1
    private var characters = 0
    private var partial = false

    suspend fun read(zip: ZipFile, part: String): Worksheet {
        var frozenRows = 0
        var frozenColumns = 0
        var worksheet = false
        var data = false
        var row = -1
        var col = -1
        var hidden = false
        var type = ""
        var format = plain
        val raw = StringBuilder()
        val formula = StringBuilder()
        var formulaCell = false
        var valueElement = false
        var reading: StringBuilder? = null
        var phonetic = false
        var inCell = false
        zip.readXml(part, 24) { tag, event ->
            when (event) {
                XmlPullParser.START_TAG -> when (tag) {
                    "worksheet" -> worksheet = depth == 1
                    "pane" -> if (attr("state") == "frozen" || attr("state") == "frozenSplit") {
                        frozenRows = attr("ySplit")?.toDoubleOrNull()?.toInt() ?: 0
                        frozenColumns = attr("xSplit")?.toDoubleOrNull()?.toInt() ?: 0
                    }
                    "col" -> readWidth(this)
                    "sheetData" -> data = true
                    "row" -> if (data) {
                        row = attr("r")?.let { (it.toIntOrNull() ?: invalid()) - 1 } ?: row + 1
                        if (row !in 0 until MAX_ROWS) invalid()
                        col = -1
                        hidden = flag("hidden")
                        if (hidden) heights[row] = 0f
                        else attr("ht")?.toFloatOrNull()?.takeIf { it.isFinite() }?.let {
                            heights[row] = (it * 1.70f).coerceIn(35f, 100f)
                        }
                        if (heights.size > 100_000) tooLarge()
                    }
                    "c" -> if (data && !hidden) {
                        val ref = attr("r")?.let { Address.parse(it) ?: invalid() }
                        col = ref?.col ?: col + 1
                        if (row !in 0 until MAX_ROWS || col !in 0 until MAX_COLUMNS || (ref != null && row != ref.row)) invalid()
                        inCell = widths[col] > 0
                        type = attr("t") ?: "n"
                        format = book.formats.getOrNull(attr("s")?.toIntOrNull() ?: 0) ?: plain
                        raw.clear()
                        formula.clear()
                        formulaCell = false
                        valueElement = false
                    }
                    "rPh" -> phonetic = true
                    "f" -> if (inCell) {
                        reading = formula
                        formulaCell = true
                    }
                    "v" -> if (inCell) {
                        valueElement = true
                        reading = raw
                    }
                    "t" -> if (inCell && type == "inlineStr" && !phonetic) reading = raw
                    "mergeCell" -> readMerge(attr("ref") ?: invalid())
                }
                XmlPullParser.END_TAG -> when (tag) {
                    "sheetData" -> data = false
                    "rPh" -> phonetic = false
                    "v", "f", "t" -> reading = null
                    "c" -> if (inCell) {
                        inCell = false
                        if (raw.isNotEmpty() || formulaCell) {
                            val cell = decode(raw.toString(), type, format, if (formulaCell) formula.toString() else null, valueElement)
                            if (cell.text.isNotEmpty() || formulaCell) {
                                characters += cell.text.length + (cell.formula?.length ?: 0)
                                if (cells.size >= CELL_LIMIT || characters > 5_000_000) {
                                    partial = true
                                    return@readXml false
                                }
                                heights.putIfAbsent(row, 38f)
                                cells[Address(row, col)] = cell.copy(id = cells.size + 1)
                                maxCol = maxOf(maxCol, col)
                                maxRow = maxOf(maxRow, row)
                            }
                        }
                    }
                }
                else -> reading?.addText(this)
            }
            true
        }
        if (!worksheet) invalid()
        for (list in merges.values) {
            list.sortBy { it.first.col }
            for (i in 1 until list.size) if (list[i].first.col <= list[i - 1].last.col) invalid()
        }
        val columns = Axis(maxCol + 1) { widths[it] }
        // Preserve empty row numbers without spending a full touch target on each spacer.
        val rows = Axis(maxRow + 1) { heights[it] ?: 23f }
        return Worksheet(
            cells, columns, rows, merges, partial,
            frozenRows.coerceIn(0, rows.count), frozenColumns.coerceIn(0, columns.count),
        )
    }

    private fun readWidth(parser: XmlPullParser) {
        val first = parser.attr("min")?.toIntOrNull() ?: return
        val last = parser.attr("max")?.toIntOrNull() ?: first
        if (first !in 1..MAX_COLUMNS || last !in first..MAX_COLUMNS) invalid()
        columnDefinitions += last - first + 1
        if (columnDefinitions > MAX_COLUMNS * 4) tooLarge()
        val w = parser.attr("width")?.toFloatOrNull()?.takeIf { it.isFinite() } ?: 12f
        val width = if (parser.flag("hidden") || w <= 0f) 0f else (w * 7.3f + 8f).coerceIn(26f, 260f)
        widths.fill(width, first - 1, last)
    }

    private fun readMerge(range: String) {
        val first = Address.parse(range.substringBefore(':')) ?: invalid()
        val last = Address.parse(range.substringAfter(':')) ?: invalid()
        if (first.row > last.row || first.col > last.col) invalid()
        if (heights[first.row] == 0f || widths[first.col] == 0f) return
        mergedRows += last.row - first.row + 1
        if (mergedRows > 20_000) tooLarge()
        val merge = Merge(first, last)
        for (i in first.row..last.row) merges.getOrPut(i) { mutableListOf() }.add(merge)
        maxRow = maxOf(last.row, maxRow)
        maxCol = maxOf(last.col, maxCol)
    }

    private fun decode(raw: String, type: String, style: CellFormat, formula: String?, valueElement: Boolean): Cell {
        // A string formula may deliberately cache an empty string. Missing <v> is a different case.
        if (raw.isEmpty() && formula != null && !(type == "str" && valueElement)) {
            val fallback = if (formula.isEmpty()) "未保存结果" else "=$formula"
            return Cell(fallback, style, formula = formula, hasResult = false)
        }
        val text = when (type) {
            "s" -> book.strings.getOrNull(raw.trim().toIntOrNull() ?: invalid()) ?: invalid()
            "b" -> if (raw == "1" || raw.equals("true", true)) "TRUE" else "FALSE"
            "n" -> formatter.number(raw.trim(), style.format)
            "d" -> formatter.isoDate(raw.trim(), style.format)
            "inlineStr", "str" -> raw.excelText()
            else -> raw
        }
        return Cell(text, style, type == "n" || type == "d", formula)
    }
}
