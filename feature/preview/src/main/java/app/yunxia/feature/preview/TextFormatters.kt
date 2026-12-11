package app.yunxia.feature.preview

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

internal enum class TextKind { Markdown, Json, Csv, Code, Plain }

internal fun textKindOf(fileName: String): TextKind {
    return when (fileName.substringAfterLast('.', "").lowercase()) {
        "md", "markdown", "mdx" -> TextKind.Markdown
        "json" -> TextKind.Json
        "csv", "tsv" -> TextKind.Csv
        "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "vue", "go", "rs",
        "c", "cpp", "h", "hpp", "swift", "dart", "rb", "php", "sh", "bash", "zsh",
        "sql", "xml", "html", "htm", "css", "scss", "less", "yml", "yaml", "toml",
        "gradle", "properties", "ini", "conf", "cfg" -> TextKind.Code
        else -> TextKind.Plain
    }
}

internal fun csvDelimiterOf(fileName: String): Char =
    if (fileName.substringAfterLast('.', "").equals("tsv", ignoreCase = true)) '\t' else ','

/**
 * Formats compact JSON with 2-space indentation. Returns null if the input does not look like
 * valid JSON structure or exceeds [maxChars] (to keep mobile rendering instantaneous).
 */
internal fun prettyPrintJson(raw: String, maxChars: Int = 256 * 1024): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || trimmed.length > maxChars) return null
    val first = trimmed.first()
    if (first != '{' && first != '[') return null

    val out = StringBuilder(trimmed.length + trimmed.length / 4)
    var indent = 0
    var inString = false
    var escape = false
    var depthCheck = 0

    for (ch in trimmed) {
        if (inString) {
            out.append(ch)
            if (escape) {
                escape = false
            } else if (ch == '\\') {
                escape = true
            } else if (ch == '"') {
                inString = false
            }
            continue
        }
        when (ch) {
            '"' -> {
                inString = true
                out.append(ch)
            }
            '{', '[' -> {
                depthCheck++
                indent++
                out.append(ch).append('\n').append("  ".repeat(indent))
            }
            '}', ']' -> {
                depthCheck--
                if (depthCheck < 0) return null
                indent = (indent - 1).coerceAtLeast(0)
                // Collapse empty {} or []
                val back = out.length - 1
                var ws = back
                while (ws >= 0 && (out[ws] == ' ' || out[ws] == '\n')) ws--
                if (ws >= 0 && ((ch == '}' && out[ws] == '{') || (ch == ']' && out[ws] == '['))) {
                    out.setLength(ws + 1)
                    out.append(ch)
                } else {
                    out.append('\n').append("  ".repeat(indent)).append(ch)
                }
            }
            ',' -> out.append(",\n").append("  ".repeat(indent))
            ':' -> out.append(": ")
            ' ', '\t', '\n', '\r' -> Unit
            else -> out.append(ch)
        }
    }
    if (inString || depthCheck != 0) return null
    return out.toString()
}

/** RFC-4180 CSV/TSV parser capped at [maxRows] rows for responsive mobile table rendering. */
internal data class CsvData(val headers: List<String>, val rows: List<List<String>>, val truncatedRows: Boolean)

internal fun parseCsv(raw: String, delimiter: Char = ',', maxRows: Int = 400): CsvData? {
    val clean = raw.removePrefix("\uFEFF")
    if (clean.isBlank()) return null

    val rows = ArrayList<List<String>>()
    val currentRow = ArrayList<String>()
    val cell = StringBuilder()
    var inQuotes = false
    var i = 0
    val n = clean.length
    var truncated = false

    fun endRow() {
        currentRow += cell.toString().trim()
        cell.clear()
        if (currentRow.any { it.isNotEmpty() }) {
            rows += currentRow.toList()
        }
        currentRow.clear()
    }

    while (i < n) {
        val ch = clean[i]
        if (inQuotes) {
            if (ch == '"') {
                if (i + 1 < n && clean[i + 1] == '"') {
                    cell.append('"')
                    i += 2
                } else {
                    inQuotes = false
                    i++
                }
            } else {
                cell.append(ch)
                i++
            }
        } else {
            when (ch) {
                '"' -> {
                    if (cell.isEmpty()) inQuotes = true else cell.append(ch)
                    i++
                }
                delimiter -> {
                    currentRow += cell.toString().trim()
                    cell.clear()
                    i++
                }
                '\r' -> {
                    endRow()
                    i += if (i + 1 < n && clean[i + 1] == '\n') 2 else 1
                    if (rows.size > maxRows) { truncated = true; break }
                }
                '\n' -> {
                    endRow()
                    i++
                    if (rows.size > maxRows) { truncated = true; break }
                }
                else -> {
                    cell.append(ch)
                    i++
                }
            }
        }
    }
    if (!truncated && (cell.isNotEmpty() || currentRow.isNotEmpty())) endRow()
    if (rows.isEmpty()) return null

    val colCount = rows.maxOf { it.size }.coerceAtLeast(1)
    val headers = List(colCount) { idx -> rows[0].getOrElse(idx) { "" } }
    val body = rows.drop(1).map { r -> List(colCount) { idx -> r.getOrElse(idx) { "" } } }
    return CsvData(headers, body, truncated)
}

/** Lightweight Tokyo-Night inspired syntax highlighter for single code/JSON/YAML/XML lines. */
internal object CodeHighlighter {
    private val ColorKeyword = Color(0xFFC678DD)
    private val ColorString = Color(0xFF98C379)
    private val ColorNumber = Color(0xFFE5C07B)
    private val ColorComment = Color(0xFF7B8499)
    private val ColorKey = Color(0xFF61AFEF)
    private val ColorTag = Color(0xFFE06C75)
    private val ColorLiteral = Color(0xFFD19A66)

    private val KEYWORDS = setOf(
        "fun", "val", "var", "class", "interface", "object", "enum", "sealed", "data", "override",
        "private", "public", "protected", "internal", "open", "abstract", "final", "const", "let",
        "function", "return", "if", "else", "when", "switch", "case", "default", "for", "while",
        "do", "break", "continue", "try", "catch", "finally", "throw", "throws", "import", "package",
        "export", "from", "as", "in", "is", "suspend", "async", "await", "def", "lambda", "pass",
        "with", "yield", "struct", "impl", "trait", "fn", "pub", "use", "mod", "mut", "match",
        "type", "void", "int", "long", "float", "double", "boolean", "bool", "string", "new",
        "select", "where", "order", "group", "by", "join", "left", "right", "inner", "insert",
        "into", "update", "delete", "create", "table", "drop", "alter", "and", "or", "not", "limit",
    )
    private val LITERALS = setOf("true", "false", "null", "nil", "none", "undefined", "this", "super", "self")

    private val JSON_LINE = Regex("""^(\s*)("(?:\\.|[^"\\])*")(\s*:\s*)(.*)$""")
    private val YAML_KEY = Regex("""^(\s*[-\s]*)([A-Za-z0-9_.-]+)(\s*:\s*)(.*)$""")
    private val XML_TAG = Regex("""</?[A-Za-z0-9_:-]+|/?>""")

    fun highlight(line: String, ext: String): AnnotatedString {
        if (line.isEmpty()) return AnnotatedString(" ")
        val lower = ext.lowercase()
        if (lower == "txt" || lower == "log" || lower == "csv" || lower == "tsv") {
            return AnnotatedString(line)
        }
        if (lower == "xml" || lower == "html" || lower == "htm") {
            return highlightXml(line)
        }
        if (lower == "yml" || lower == "yaml" || lower == "properties" || lower == "ini" || lower == "conf" || lower == "toml") {
            return highlightKeyValue(line)
        }
        if (lower == "json") {
            return highlightJson(line)
        }
        return highlightGenericCode(line, lower)
    }

    private fun highlightJson(line: String): AnnotatedString = buildAnnotatedString {
        val m = JSON_LINE.matchEntire(line)
        if (m != null) {
            append(m.groupValues[1])
            withStyle(SpanStyle(color = ColorKey)) { append(m.groupValues[2]) }
            append(m.groupValues[3])
            appendValue(m.groupValues[4])
        } else {
            appendValue(line)
        }
    }

    private fun highlightKeyValue(line: String): AnnotatedString = buildAnnotatedString {
        val trimmed = line.trimStart()
        if (trimmed.startsWith("#") || trimmed.startsWith(";")) {
            withStyle(SpanStyle(color = ColorComment, fontStyle = FontStyle.Italic)) { append(line) }
            return@buildAnnotatedString
        }
        val m = YAML_KEY.matchEntire(line)
        if (m != null) {
            append(m.groupValues[1])
            withStyle(SpanStyle(color = ColorKey)) { append(m.groupValues[2]) }
            append(m.groupValues[3])
            appendValue(m.groupValues[4])
        } else {
            appendValue(line)
        }
    }

    private fun highlightXml(line: String): AnnotatedString = buildAnnotatedString {
        val trimmed = line.trimStart()
        if (trimmed.startsWith("<!--")) {
            withStyle(SpanStyle(color = ColorComment, fontStyle = FontStyle.Italic)) { append(line) }
            return@buildAnnotatedString
        }
        var pos = 0
        for (match in XML_TAG.findAll(line)) {
            if (match.range.first > pos) appendStrings(line.substring(pos, match.range.first))
            withStyle(SpanStyle(color = ColorTag)) { append(match.value) }
            pos = match.range.last + 1
        }
        if (pos < line.length) appendStrings(line.substring(pos))
    }

    private fun AnnotatedString.Builder.appendStrings(segment: String) {
        var i = 0
        while (i < segment.length) {
            val ch = segment[i]
            if (ch == '"' || ch == '\'') {
                var end = i + 1
                while (end < segment.length && segment[end] != ch) {
                    if (segment[end] == '\\') end++
                    end++
                }
                val to = (end + 1).coerceAtMost(segment.length)
                withStyle(SpanStyle(color = ColorString)) { append(segment.substring(i, to)) }
                i = to
            } else {
                append(ch)
                i++
            }
        }
    }

    private fun AnnotatedString.Builder.appendValue(rest: String) {
        val t = rest.trim()
        val core = t.trimEnd(',')
        when {
            core.startsWith("\"") || core.startsWith("'") -> {
                val idx = rest.indexOf(core[0])
                if (idx > 0) append(rest.substring(0, idx))
                appendStrings(rest.substring(idx.coerceAtLeast(0)))
            }
            core.equals("true", true) || core.equals("false", true) || core.equals("null", true) -> {
                withStyle(SpanStyle(color = ColorLiteral, fontWeight = FontWeight.Medium)) { append(rest) }
            }
            core.toDoubleOrNull() != null -> {
                withStyle(SpanStyle(color = ColorNumber)) { append(rest) }
            }
            else -> append(rest)
        }
    }

    private fun highlightGenericCode(line: String, ext: String): AnnotatedString = buildAnnotatedString {
        val hashComment = ext in setOf("py", "sh", "bash", "zsh", "rb")
        val dashComment = ext == "sql"
        var i = 0
        val n = line.length
        while (i < n) {
            val ch = line[i]
            // Line comments
            if ((ch == '/' && i + 1 < n && line[i + 1] == '/') ||
                (hashComment && ch == '#') ||
                (dashComment && ch == '-' && i + 1 < n && line[i + 1] == '-')
            ) {
                withStyle(SpanStyle(color = ColorComment, fontStyle = FontStyle.Italic)) { append(line.substring(i)) }
                break
            }
            // Strings
            if (ch == '"' || ch == '\'' || ch == '`') {
                var end = i + 1
                while (end < n && line[end] != ch) {
                    if (line[end] == '\\') end++
                    end++
                }
                val to = (end + 1).coerceAtMost(n)
                withStyle(SpanStyle(color = ColorString)) { append(line.substring(i, to)) }
                i = to
                continue
            }
            // Identifiers & keywords
            if (ch.isLetter() || ch == '_') {
                var end = i + 1
                while (end < n && (line[end].isLetterOrDigit() || line[end] == '_')) end++
                val word = line.substring(i, end)
                val lower = word.lowercase()
                when {
                    lower in KEYWORDS -> withStyle(SpanStyle(color = ColorKeyword, fontWeight = FontWeight.Medium)) { append(word) }
                    lower in LITERALS -> withStyle(SpanStyle(color = ColorLiteral)) { append(word) }
                    else -> append(word)
                }
                i = end
                continue
            }
            // Numbers
            if (ch.isDigit() && (i == 0 || !line[i - 1].isLetterOrDigit())) {
                var end = i + 1
                while (end < n && (line[end].isDigit() || line[end] in ".xXaAbBcCdDeEfFlL_")) end++
                withStyle(SpanStyle(color = ColorNumber)) { append(line.substring(i, end)) }
                i = end
                continue
            }
            append(ch)
            i++
        }
    }
}
