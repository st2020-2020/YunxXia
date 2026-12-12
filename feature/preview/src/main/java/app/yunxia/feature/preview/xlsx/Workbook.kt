package app.yunxia.feature.preview.xlsx

import java.io.File
import java.io.IOException
import java.util.zip.ZipFile
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

internal class WorkbookProblem(message: String) : IOException(message)
internal fun invalid(): Nothing = throw WorkbookProblem("文件可能已损坏或格式不符。请下载后用其他应用打开。")
internal fun tooLarge(): Nothing = throw WorkbookProblem("表格内容过多，超出手机预览范围。请下载后用其他应用打开。")

internal data class SheetRef(val title: String, val part: String)

/** Immutable workbook index. Each sheet opens and closes its own ZIP; switching tabs cancels the previous read. */
internal class Workbook private constructor(
    val file: File,
    val sheets: List<SheetRef>,
    val active: Int,
    val strings: List<String>,
    val formats: List<CellFormat>,
    val date1904: Boolean,
) {
    suspend fun readSheet(index: Int): Worksheet = ZipFile(file).use { zip ->
        SheetReader(this).read(zip, sheets[index].part)
    }

    companion object {
        suspend fun open(file: File): Workbook {
            // Encrypted OOXML is an OLE container. It is never sent to an online converter.
            if (file.inputStream().use { it.read() } == 0xd0) {
                throw WorkbookProblem("文件可能已加密或是旧版 Excel 格式。请用其他应用打开。")
            }
            return ZipFile(file).use { zip ->
                if (zip.size() > 4096) tooLarge()
                val book = "xl/workbook.xml"
                val links = hashMapOf<String, Pair<String, String>>()
                zip.readXml("xl/_rels/workbook.xml.rels", 1) { tag, event ->
                    if (tag == "Relationship" && event == XmlPullParser.START_TAG && attr("TargetMode") != "External") {
                        val kind = attr("Type")?.substringAfterLast('/') ?: return@readXml true
                        if (kind in setOf("worksheet", "styles", "sharedStrings")) {
                            val target = attr("Target") ?: invalid()
                            val path = if (target.startsWith('/')) target.drop(1) else "xl/$target"
                            if (!path.startsWith("xl/") || '\\' in path || ':' in path ||
                                path.split('/').any { it == ".." || it == "." || it.isBlank() }
                            ) invalid()
                            if (links.put(attr("Id") ?: invalid(), kind to path) != null) invalid()
                        }
                    }
                    true
                }
                val sheets = mutableListOf<SheetRef>()
                var date1904 = false
                var selected = 0
                var active = 0
                var number = 0
                var inSheets = false
                zip.readXml(book, 1) { tag, event ->
                    val start = event == XmlPullParser.START_TAG
                    when {
                        tag == "sheets" -> inSheets = start
                        start && tag == "workbookPr" -> date1904 = flag("date1904")
                        start && tag == "workbookView" -> selected = attr("activeTab")?.toIntOrNull() ?: 0
                        start && tag == "sheet" && inSheets -> {
                            if (++number > 512) tooLarge()
                            if (attr("state").orEmpty() in listOf("", "visible")) {
                                val link = links[attr("id")]
                                if (link?.first == "worksheet") {
                                    val name = attr("name")?.takeIf { it.length in 1..255 } ?: invalid()
                                    if (number - 1 == selected) active = sheets.size
                                    sheets += SheetRef(name, link.second)
                                }
                            }
                        }
                    }
                    true
                }
                if (sheets.isEmpty()) throw WorkbookProblem("找不到可显示的工作表。请用其他应用查看原文件。")
                fun part(type: String) = links.values.firstOrNull { it.first == type }?.second
                    ?: zip.getEntry("xl/$type.xml")?.name
                val strings = part("sharedStrings")?.let { zip.sharedStrings(it) }.orEmpty()
                val formats = part("styles")?.let { zip.styles(it) }.orEmpty()
                Workbook(file, sheets, active, strings, formats, date1904)
            }
        }
    }
}

internal fun XmlPullParser.attr(key: String): String? {
    for (i in 0 until attributeCount) if (getAttributeName(i) == key) return getAttributeValue(i)
    return null
}

internal fun XmlPullParser.flag(name: String) = when (attr(name)) {
    "1", "true" -> true
    else -> false
}

/** Only parse requested package parts, never extract files. Bound both advertised and actual expanded bytes. */
internal suspend fun ZipFile.readXml(
    part: String,
    maxMiB: Int,
    consume: XmlPullParser.(tag: String?, event: Int) -> Boolean,
) {
    val entry = getEntry(part) ?: invalid()
    val limit = maxMiB * 1024L * 1024L
    if (entry.size !in 0..limit) tooLarge()
    val job = currentCoroutineContext()
    val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }.newPullParser()
    if (parser.getFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL)) {
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
    }
    val input = object : java.io.FilterInputStream(getInputStream(entry)) {
        var count = 0L
        private fun checkSize(amount: Int) {
            if (amount > 0) count += amount
            if (count > limit) tooLarge()
            job.ensureActive()
        }
        override fun read() = super.read().also { checkSize(if (it == -1) 0 else 1) }
        override fun read(buffer: ByteArray, offset: Int, length: Int) =
            super.read(buffer, offset, length).also(::checkSize)
    }
    input.use {
        parser.setInput(it, null)
        var ticks = 0
        while (true) {
            if (ticks++ % 512 == 0) job.ensureActive()
            val event = parser.nextToken()
            if (parser.depth > 64) tooLarge()
            when (event) {
                XmlPullParser.END_DOCUMENT -> {
                    if (input.count != entry.size) invalid()
                    return
                }
                XmlPullParser.DOCDECL -> invalid()
                XmlPullParser.ENTITY_REF -> if (parser.text == null) invalid()
                XmlPullParser.START_TAG, XmlPullParser.END_TAG, XmlPullParser.TEXT, XmlPullParser.CDSECT -> Unit
                else -> continue
            }
            if (!parser.consume(parser.name, event)) return
        }
    }
}

internal fun StringBuilder.addText(parser: XmlPullParser) {
    val text = parser.text ?: return
    if (length + text.length > 65_536) tooLarge()
    append(text)
}

private val escaped = Regex("_x([0-9a-fA-F]{4})_")
internal fun String.excelText(): String =
    if ("_x" !in this) this else escaped.replace(this) { it.groupValues[1].toInt(16).toChar().toString() }

private suspend fun ZipFile.sharedStrings(part: String): List<String> {
    val strings = ArrayList<String>()
    val buffer = StringBuilder()
    var total = 0
    var phonetic = false
    var reading = false
    readXml(part, 12) { tag, event ->
        val start = event == XmlPullParser.START_TAG
        when (tag) {
            "si" -> if (start) buffer.clear() else {
                total += buffer.length
                if (strings.size >= 150_000 || total > 3_000_000) tooLarge()
                strings += buffer.toString().excelText()
            }
            "rPh" -> phonetic = start
            "t" -> reading = start && !phonetic
            else -> if (reading) buffer.addText(this)
        }
        true
    }
    return strings
}
