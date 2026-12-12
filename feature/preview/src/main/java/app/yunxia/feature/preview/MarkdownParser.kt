package app.yunxia.feature.preview

/** Block-level elements parsed from a Markdown document. */
internal sealed interface MdBlock {
    data class Heading(val level: Int, val inlines: List<MdInline>) : MdBlock
    data class Paragraph(val inlines: List<MdInline>) : MdBlock
    data class CodeBlock(val language: String?, val code: String) : MdBlock
    data class Quote(val lines: List<List<MdInline>>) : MdBlock
    data class ListItem(
        val ordered: Boolean,
        val number: Int?,
        val checked: Boolean?,
        val indent: Int,
        val inlines: List<MdInline>,
    ) : MdBlock
    data class Table(
        val headers: List<List<MdInline>>,
        val rows: List<List<List<MdInline>>>,
    ) : MdBlock
    data class Image(val alt: String, val url: String) : MdBlock
    data object Divider : MdBlock
}

/** Inline spans inside a Markdown block. */
internal sealed interface MdInline {
    data class Text(val text: String) : MdInline
    data class Bold(val text: String) : MdInline
    data class Italic(val text: String) : MdInline
    data class BoldItalic(val text: String) : MdInline
    data class Strike(val text: String) : MdInline
    data class Code(val code: String) : MdInline
    data class Link(val label: String, val url: String) : MdInline
}

/**
 * Pure-Kotlin GitHub-Flavored Markdown parser tailored for mobile document preview.
 * Supports headings, paragraphs, fenced code blocks, blockquotes, nested lists, task lists,
 * pipe tables, standalone images, horizontal rules, and common inline formatting.
 */
internal object MarkdownParser {
    private val HEADING = Regex("""^(#{1,6})\s+(.+?)\s*#*$""")
    private val FENCE = Regex("""^(`{3,}|~{3,})\s*([^\s`~]*).*$""")
    private val DIVIDER = Regex("""^\s{0,3}([-*_])(\s*\1){2,}\s*$""")
    private val TASK_ITEM = Regex("""^(\s*)[-*+]\s+\[([ xX])]\s+(.*)$""")
    private val UNORDERED_ITEM = Regex("""^(\s*)[-*+]\s+(.*)$""")
    private val ORDERED_ITEM = Regex("""^(\s*)(\d+)[.)]\s+(.*)$""")
    private val STANDALONE_IMAGE = Regex("""^\s*!\[([^\]]*)]\(([^)\s]+)(?:\s+"[^"]*")?\)\s*$""")
    private val TABLE_SEP = Regex("""^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)+\|?\s*$""")

    /** [sourceLines] receives the start of each block in the chunked source view. */
    fun parse(markdown: String, sourceLines: MutableList<Int>? = null): List<MdBlock> {
        val rawLines = markdown.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val blocks = ArrayList<MdBlock>()
        var sourceIndex = 0
        var chunks = 0
        var i = 0
        while (i < rawLines.size) {
            val line = rawLines[i]
            if (line.isBlank()) {
                i++
                continue
            }

            val start = i
            fun add(block: MdBlock) {
                blocks.add(block)
                if (sourceLines == null) return
                while (sourceIndex < start) {
                    val length = rawLines[sourceIndex++].length
                    chunks += ((length - 1) / MAX_LINE_CHARS) + 1
                }
                sourceLines.add(chunks)
            }

            // 1. Fenced code block
            val fence = FENCE.matchEntire(line.trimStart())
            if (fence != null) {
                val markerChar = fence.groupValues[1][0]
                val markerLen = fence.groupValues[1].length
                val lang = fence.groupValues[2].takeIf { it.isNotBlank() }
                val codeLines = ArrayList<String>()
                i++
                while (i < rawLines.size) {
                    val trimmed = rawLines[i].trim()
                    if (trimmed.length >= markerLen && trimmed.all { it == markerChar }) {
                        i++
                        break
                    }
                    codeLines += rawLines[i]
                    i++
                }
                add(MdBlock.CodeBlock(lang, codeLines.joinToString("\n")))
                continue
            }

            // 2. Heading
            val heading = HEADING.matchEntire(line.trimStart())
            if (heading != null) {
                add(MdBlock.Heading(heading.groupValues[1].length, parseInlines(heading.groupValues[2])))
                i++
                continue
            }

            // 3. Divider
            if (DIVIDER.matches(line)) {
                add(MdBlock.Divider)
                i++
                continue
            }

            // 4. Standalone image
            val img = STANDALONE_IMAGE.matchEntire(line)
            if (img != null) {
                add(MdBlock.Image(img.groupValues[1].trim(), img.groupValues[2].trim()))
                i++
                continue
            }

            // 5. Blockquote
            if (line.trimStart().startsWith(">")) {
                val quoteLines = ArrayList<List<MdInline>>()
                while (i < rawLines.size && rawLines[i].trimStart().startsWith(">")) {
                    val stripped = rawLines[i].trimStart().removePrefix(">").removePrefix(" ")
                    if (stripped.isNotBlank()) quoteLines += parseInlines(stripped)
                    i++
                }
                if (quoteLines.isNotEmpty()) add(MdBlock.Quote(quoteLines))
                continue
            }

            // 6. GFM Pipe Table (header + separator + body rows)
            if (line.contains('|') && i + 1 < rawLines.size && TABLE_SEP.matches(rawLines[i + 1])) {
                val headers = splitTableRow(line).map { parseInlines(it) }
                i += 2
                val rows = ArrayList<List<List<MdInline>>>()
                while (i < rawLines.size && rawLines[i].isNotBlank() && rawLines[i].contains('|')) {
                    val cells = splitTableRow(rawLines[i])
                    val padded = List(headers.size) { idx -> parseInlines(cells.getOrElse(idx) { "" }) }
                    rows += padded
                    i++
                }
                add(MdBlock.Table(headers, rows))
                continue
            }

            // 7. Task / Unordered / Ordered list item
            val task = TASK_ITEM.matchEntire(line)
            if (task != null) {
                val indent = task.groupValues[1].length / 2
                val checked = task.groupValues[2].equals("x", ignoreCase = true)
                add(MdBlock.ListItem(false, null, checked, indent, parseInlines(task.groupValues[3])))
                i++
                continue
            }
            val ul = UNORDERED_ITEM.matchEntire(line)
            if (ul != null) {
                val indent = ul.groupValues[1].length / 2
                add(MdBlock.ListItem(false, null, null, indent, parseInlines(ul.groupValues[2])))
                i++
                continue
            }
            val ol = ORDERED_ITEM.matchEntire(line)
            if (ol != null) {
                val indent = ol.groupValues[1].length / 2
                add(MdBlock.ListItem(true, ol.groupValues[2].toIntOrNull() ?: 1, null, indent, parseInlines(ol.groupValues[3])))
                i++
                continue
            }

            // 8. Paragraph (coalesce consecutive plain lines)
            val para = StringBuilder(line.trim())
            i++
            while (i < rawLines.size) {
                val next = rawLines[i]
                if (next.isBlank() || isBlockStarter(next, rawLines.getOrNull(i + 1))) break
                para.append(' ').append(next.trim())
                i++
            }
            add(MdBlock.Paragraph(parseInlines(para.toString())))
        }
        return blocks
    }

    private fun isBlockStarter(line: String, nextLine: String?): Boolean {
        val t = line.trimStart()
        return HEADING.matches(t) ||
            FENCE.matches(t) ||
            DIVIDER.matches(line) ||
            STANDALONE_IMAGE.matches(line) ||
            t.startsWith(">") ||
            TASK_ITEM.matches(line) ||
            UNORDERED_ITEM.matches(line) ||
            ORDERED_ITEM.matches(line) ||
            (line.contains('|') && nextLine != null && TABLE_SEP.matches(nextLine))
    }

    private fun splitTableRow(line: String): List<String> {
        var trimmed = line.trim()
        if (trimmed.startsWith("|")) trimmed = trimmed.substring(1)
        if (trimmed.endsWith("|")) trimmed = trimmed.substring(0, trimmed.length - 1)
        return trimmed.split('|').map { it.trim() }
    }

    fun parseInlines(text: String): List<MdInline> {
        val out = ArrayList<MdInline>()
        val plain = StringBuilder()
        fun flush() {
            if (plain.isNotEmpty()) {
                out += MdInline.Text(plain.toString())
                plain.clear()
            }
        }

        var i = 0
        val n = text.length
        while (i < n) {
            val c = text[i]

            // Backslash escape
            if (c == '\\' && i + 1 < n && text[i + 1] in "\\`*_{}[]()#+-.!|~") {
                plain.append(text[i + 1])
                i += 2
                continue
            }

            // Inline code `...`
            if (c == '`') {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    flush()
                    out += MdInline.Code(text.substring(i + 1, end))
                    i = end + 1
                    continue
                }
            }

            // Link [label](url) or inline image ![alt](url)
            if (c == '[' || (c == '!' && i + 1 < n && text[i + 1] == '[')) {
                val isImg = c == '!'
                val labelStart = if (isImg) i + 2 else i + 1
                val closeBracket = text.indexOf(']', labelStart)
                if (closeBracket >= labelStart && closeBracket + 1 < n && text[closeBracket + 1] == '(') {
                    val closeParen = text.indexOf(')', closeBracket + 2)
                    if (closeParen > closeBracket + 2) {
                        val label = text.substring(labelStart, closeBracket)
                        val url = text.substring(closeBracket + 2, closeParen).trim().substringBefore(' ')
                        flush()
                        out += MdInline.Link(label.ifEmpty { if (isImg) "图片" else url }, url)
                        i = closeParen + 1
                        continue
                    }
                }
            }

            // BoldItalic ***...***
            if (i + 2 < n && text.startsWith("***", i)) {
                val end = text.indexOf("***", i + 3)
                if (end > i + 3) {
                    flush()
                    out += MdInline.BoldItalic(text.substring(i + 3, end))
                    i = end + 3
                    continue
                }
            }

            // Bold **...** or __...__
            if (i + 1 < n && (text.startsWith("**", i) || text.startsWith("__", i))) {
                val delim = text.substring(i, i + 2)
                val end = text.indexOf(delim, i + 2)
                if (end > i + 2) {
                    flush()
                    out += MdInline.Bold(text.substring(i + 2, end))
                    i = end + 2
                    continue
                }
            }

            // Strikethrough ~~...~~
            if (i + 1 < n && text.startsWith("~~", i)) {
                val end = text.indexOf("~~", i + 2)
                if (end > i + 2) {
                    flush()
                    out += MdInline.Strike(text.substring(i + 2, end))
                    i = end + 2
                    continue
                }
            }

            // Italic *...* (require non-space after opening *)
            if (c == '*' && i + 1 < n && !text[i + 1].isWhitespace()) {
                val end = text.indexOf('*', i + 1)
                if (end > i + 1 && !text[end - 1].isWhitespace()) {
                    flush()
                    out += MdInline.Italic(text.substring(i + 1, end))
                    i = end + 1
                    continue
                }
            }

            // Autolink https://... or http://...
            if ((text.startsWith("https://", i) || text.startsWith("http://", i)) &&
                (i == 0 || text[i - 1].isWhitespace() || text[i - 1] in "(（[【")
            ) {
                var end = i
                while (end < n && !text[end].isWhitespace() && text[end] !in "()<>[]\"'") end++
                while (end > i && text[end - 1] in ".,;:!?") end--
                if (end > i + 8) {
                    val url = text.substring(i, end)
                    flush()
                    out += MdInline.Link(url, url)
                    i = end
                    continue
                }
            }

            plain.append(c)
            i++
        }
        flush()
        return out
    }
}
