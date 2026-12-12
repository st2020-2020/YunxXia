package app.yunxia.feature.browser

import app.yunxia.core.data.FileItem
import app.yunxia.core.data.FileKind
import app.yunxia.core.data.FileKinds
import app.yunxia.core.data.Location
import app.yunxia.core.data.RecentFile
import app.yunxia.core.data.VisitHistory
import kotlin.math.roundToInt

internal fun searchPrefix(query: String): String = query.trim().trimStart('/')

internal fun pathExample(rows: List<FileItem>): String? {
    rows.filterIsInstance<FileItem.Folder>().firstOrNull { it.name.isNotBlank() }?.let {
        return (it.name + "/").takeIf { path -> path.length <= 160 }
    }
    val name = rows.filterIsInstance<FileItem.File>().firstOrNull { it.name.isNotBlank() }?.name ?: return null
    val stem = name.substringBeforeLast('.').ifBlank { name }
    val end = stem.offsetByCodePoints(0, minOf(3, stem.codePointCount(0, stem.length)))
    return stem.take(end).trim().takeIf { it.isNotEmpty() }
}

/** Suggest a real, relative key from this scope. Never leak another space into the cloud query. */
internal fun Matches.pathHint(scope: Location, query: String): String? =
    files.asSequence()
        .filter { it.bucket == scope.bucket && it.key.startsWith(scope.prefix) }
        .map { it.key.removePrefix(scope.prefix) }
        .firstOrNull { it != query && it.length in 1..160 && it.contains(query, ignoreCase = true) }

internal data class Matches(val files: List<RecentFile>, val directories: List<Location>) {
    val isEmpty get() = files.isEmpty() && directories.isEmpty()
}

/** Local matching spans this account's spaces. Cloud matching is always relative to the selected scope. */
internal fun VisitHistory.matches(query: String): Matches {
    val q = searchPrefix(query)
    if (!enabled || q.isBlank()) return Matches(emptyList(), emptyList())
    return Matches(
        files.filter { it.key.contains(q, ignoreCase = true) },
        directories.filter { it.prefix.contains(q, ignoreCase = true) },
    )
}

internal fun RecentFile.readingLabel(): String? {
    val progress = position ?: return null
    return when (FileKinds.of(name)) {
        FileKind.Pdf -> "第 ${progress.page} 页"
        FileKind.Text -> if (progress.fraction > 0) "读到 ${(progress.fraction * 100).roundToInt()}%" else null
        else -> null
    }
}
