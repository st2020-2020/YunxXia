package app.yunxia.feature.preview.xlsx

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import java.util.zip.ZipFile
import kotlin.math.roundToLong
import org.xmlpull.v1.XmlPullParser

internal enum class Align { Auto, Left, Right, Center }

internal data class CellFormat(
    val format: String = "",
    val align: Align = Align.Auto,
    val bold: Boolean = false,
    val size: Float = 10f,
    val ink: Int? = null,
    val fill: Int? = null,
)

internal val plain = CellFormat()

private fun XmlPullParser.rgb(): Int? {
    val hex = attr("rgb") ?: return null
    if (hex.length != 6 && hex.length != 8) return null
    return hex.takeLast(6).toIntOrNull(16)?.or(0xff000000.toInt())
}

internal suspend fun ZipFile.styles(part: String): List<CellFormat> {
    val custom = hashMapOf<Int, String>()
    val fonts = ArrayList<CellFormat>()
    val fills = ArrayList<Int?>()
    val formats = ArrayList<CellFormat>()
    var section: String? = null
    var style = plain
    var fill: Int? = null
    readXml(part, 4) { tag, event ->
        val start = event == XmlPullParser.START_TAG
        if (!start && event != XmlPullParser.END_TAG) return@readXml true
        if (depth == 2) section = if (start) tag else null
        if (fonts.size + fills.size + custom.size + formats.size > 24_000) tooLarge()
        when (section) {
            "numFmts" -> if (tag == "numFmt" && start) {
                val id = attr("numFmtId")?.toIntOrNull()
                val code = attr("formatCode")
                if (id != null && code != null && code.length <= 256) custom[id] = code
            }
            "fonts" -> when {
                tag == "font" -> if (start) style = plain else fonts.add(style)
                tag == "b" && start -> style = style.copy(bold = attr("val") == null || flag("val"))
                tag == "color" && start -> style = style.copy(ink = rgb())
                tag == "sz" && start -> attr("val")?.toFloatOrNull()?.takeIf { it in 1f..200f }?.let {
                    style = style.copy(size = it)
                }
            }
            "fills" -> when {
                tag == "fill" -> if (start) fill = null else fills.add(fill)
                tag == "fgColor" && start -> fill = rgb()
            }
            "cellXfs" -> when {
                tag == "xf" && start -> {
                    val id = attr("numFmtId")?.toIntOrNull() ?: 0
                    val font = fonts.getOrNull(attr("fontId")?.toIntOrNull() ?: 0) ?: plain
                    style = font.copy(
                        format = custom[id] ?: builtinFormat(id),
                        fill = fills.getOrNull(attr("fillId")?.toIntOrNull() ?: 0),
                    )
                }
                tag == "alignment" && start -> style = style.copy(align = when (attr("horizontal")) {
                    "center", "centerContinuous" -> Align.Center
                    "left" -> Align.Left
                    "right" -> Align.Right
                    else -> Align.Auto
                })
                tag == "xf" && !start -> formats.add(style)
            }
        }
        true
    }
    return formats
}

private fun builtinFormat(id: Int): String = when (id) {
    1 -> "0"
    2 -> "0.00"
    // Built-in accounting symbols depend on the writer's locale. Only show an explicit currency.
    3, 5, 6, 37, 38, 41, 42 -> "#,##0"
    4, 7, 8, 39, 40, 43, 44 -> "#,##0.00"
    9 -> "0%"
    10 -> "0.00%"
    11, 48 -> "0.00E+00"
    14, 15, in 27..31, 36, in 50..58 -> "yyyy-mm-dd"
    16 -> "m-d"
    17 -> "yyyy-mm"
    18, 20 -> "hh:mm"
    19, 21, 32, 33 -> "hh:mm:ss"
    22 -> "yyyy-mm-dd hh:mm"
    45, 47 -> "mm:ss"
    46 -> "[h]:mm:ss"
    else -> ""
}

/** One per sheet read. Only translate common numeric patterns, never run spreadsheet expressions. */
internal class ValueFormatter(private val date1904: Boolean) {
    private val printers = hashMapOf<String, (BigDecimal) -> String>()

    /** OOXML t="d" is local spreadsheet time, even when the writer appends a UTC suffix. */
    fun isoDate(raw: String, format: String): String {
        if ('T' !in raw || raw.length > 60) return raw
        val time = try {
            LocalDateTime.parse(raw, DateTimeFormatter.ISO_DATE_TIME)
        } catch (_: DateTimeParseException) {
            return raw
        }
        val pattern = format.replace(brackets, "").replace(literals, "").lowercase()
        val date = time.toLocalDate().toString()
        val showTime = 'h' in pattern || 's' in pattern
        if (!showTime && ('y' in pattern || 'd' in pattern || time.toLocalTime().toSecondOfDay() == 0)) return date
        val clock = pad(time.hour.toLong()) + ":" + pad(time.minute.toLong()) +
            if ('s' in pattern || !showTime) ":${pad(time.second.toLong())}" else ""
        return if (showTime && 'd' !in pattern && 'y' !in pattern) clock else "$date $clock"
    }

    fun number(raw: String, format: String): String {
        if (raw.length > 80 || raw.isEmpty()) return raw
        val value = raw.toBigDecimalOrNull() ?: return raw
        if (value.scale() !in -308..330) return raw
        if (format.isEmpty() || format == "General" || format == "@") {
            return if (raw.endsWith(".0")) raw.dropLast(2) else raw
        }
        return printers.getOrPut(format) { printer(format) }(value)
    }

    private fun printer(format: String): (BigDecimal) -> String {
        val section = format.substringBefore(';')
        val duration = section.contains("[h]", ignoreCase = true)
        val cleaned = section.replace(brackets, "").replace(literals, "").lowercase()
        val day = 'd' in cleaned
        val year = 'y' in cleaned
        val hour = 'h' in cleaned || duration
        val seconds = 's' in cleaned
        if (day || year || hour || seconds) {
            return { value ->
                val serial = value.toDouble()
                if (serial !in 0.0..2958465.99999) value.toString()
                else {
                    val ticks = (serial * 86400).roundToLong()
                    val whole = if (hour || seconds) ticks / 86400 else serial.toLong()
                    val date = if (day || year) excelDate(whole, year, day) else ""
                    val time = if (hour || seconds) buildString {
                        if (hour) {
                            append(pad(if (duration) ticks / 3600 else ticks / 3600 % 24))
                            append(':')
                        }
                        append(pad(ticks / 60 % 60))
                        if (seconds) append(":${pad(ticks % 60)}")
                    } else ""
                    if (date.isEmpty() || time.isEmpty()) date + time else "$date $time"
                }
            }
        }
        val pattern = numeric.find(cleaned)?.value
        if (pattern == null || pattern.length > 40 || "e+" in cleaned || '/' in cleaned) return { it.toString() }
        val currency = section.firstOrNull { it in "¥￥€£" }?.toString()
            ?: if ("$" in section.replace(brackets, "") || "[$$" in section) "$" else ""
        val decimal = try {
            DecimalFormat(pattern + if ('%' in cleaned) "%" else "", DecimalFormatSymbols(Locale.US))
        } catch (_: IllegalArgumentException) {
            return { it.toString() }
        }
        decimal.roundingMode = RoundingMode.HALF_UP
        decimal.positivePrefix = currency
        decimal.negativePrefix = "-$currency"
        return { decimal.format(it) }
    }

    private fun excelDate(days: Long, year: Boolean, day: Boolean): String {
        // Excel includes a fictitious leap day in the 1900 date system.
        val date = if (date1904) macBase.plusDays(days)
        else windowsBase.plusDays(if (days >= 60) days - 1 else days)
        val d = if (!date1904 && days == 60L) 29 else date.dayOfMonth
        return (if (year) "${date.year}-" else "") + pad(date.monthValue.toLong()) +
            if (day) "-${pad(d.toLong())}" else ""
    }

    private fun pad(number: Long) = number.toString().padStart(2, '0')

    private companion object {
        val windowsBase = LocalDate.of(1899, 12, 31)
        val macBase = LocalDate.of(1904, 1, 1)
        val brackets = Regex("""\[[^\]]*]""")
        val literals = Regex(""""[^"]*"|\\.|_.|\*.""")
        val numeric = Regex("""(?:#,##)?0+(?:\.[0#]+)?""")
    }
}
