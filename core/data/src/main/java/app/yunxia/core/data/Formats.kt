package app.yunxia.core.data

object FileKinds {
    private val image = setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "bmp", "avif", "svg")
    private val video = setOf("mp4", "mov", "m4v", "webm", "mkv", "avi", "3gp")
    private val audio = setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "opus")
    private val text = setOf(
        "txt", "md", "markdown", "mdx", "json", "xml", "yml", "yaml", "csv", "tsv", "log",
        "ini", "conf", "cfg", "properties", "env", "html", "htm", "css", "scss", "less",
        "js", "jsx", "ts", "tsx", "vue", "kt", "kts", "java", "py", "go", "rs", "c", "cpp",
        "h", "hpp", "swift", "dart", "rb", "php", "sh", "bash", "zsh", "sql", "toml",
        "gradle", "diff", "patch",
    )
    private val archive = setOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "apk")

    fun of(name: String): FileKind {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when {
            ext in image -> FileKind.Image
            ext in video -> FileKind.Video
            ext in audio -> FileKind.Audio
            ext == "pdf" -> FileKind.Pdf
            ext == "xlsx" -> FileKind.Spreadsheet
            ext in text -> FileKind.Text
            ext in archive -> FileKind.Archive
            else -> FileKind.Other
        }
    }
}

object LinkFormatter {
    fun format(url: String, fileName: String, format: LinkFormat): String {
        val image = FileKinds.of(fileName) == FileKind.Image
        val label = if (image) fileName.substringBeforeLast('.') else fileName
        return when (format) {
            LinkFormat.Url -> url
            LinkFormat.Markdown -> {
                val text = buildString {
                    for (c in label) {
                        if (c in "\\[]*_<>`") append('\\')
                        append(if (c == '\n' || c == '\r') ' ' else c)
                    }
                }
                if (image) "![$text]($url)" else "[$text]($url)"
            }
            LinkFormat.Html -> {
                val text = escapeHtml(label)
                val href = escapeHtml(url)
                if (image) "<img src=\"$href\" alt=\"$text\">" else "<a href=\"$href\">$text</a>"
            }
        }
    }

    private fun escapeHtml(value: String): String = value.replace("&", "&amp;")
        .replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")
}

/** Parsing of user-typed "oss://bucket/path" strings (breadcrumb long-press path field). */
object OssPaths {
    /** "oss://photos/2026/12" → ("photos", "2026/12/"). The "oss://" scheme is optional. Null when no bucket. */
    fun parse(text: String): Pair<String, String>? {
        val body = text.trim().removePrefix("oss://").trimStart('/')
        val bucket = body.substringBefore('/').trim()
        if (bucket.isEmpty()) return null
        val segments = body.substringAfter('/', "").split('/').filter { it.isNotBlank() }
        return bucket to segments.joinToString("") { "$it/" }
    }

    /** Resolves the bucket against [buckets] (by name) to get its region; null when unknown. */
    fun toLocation(text: String, buckets: List<app.yunxia.core.oss.BucketRef>): Location? {
        val (name, prefix) = parse(text) ?: return null
        val ref = buckets.firstOrNull { it.name == name } ?: return null
        return Location(ref, prefix)
    }
}
