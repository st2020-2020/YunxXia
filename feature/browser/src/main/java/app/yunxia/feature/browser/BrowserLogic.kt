package app.yunxia.feature.browser

import app.yunxia.core.data.DeleteEstimate
import app.yunxia.core.data.FileItem
import app.yunxia.core.data.FileKind
import app.yunxia.core.data.Location
import app.yunxia.core.data.SortField
import app.yunxia.core.data.SortOrder
import app.yunxia.core.oss.BucketRef
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Pure, unit-tested logic for the browser screens (no Android, no Compose). */

enum class TypeFilter(val label: String) {
    All("全部"), Images("图片"), Videos("视频"), Documents("文档")
}

enum class ViewMode { List, Grid }

/** Stable identity of a row, used for selection. Folders and files never collide. */
fun FileItem.selectionKey(): String = when (this) {
    is FileItem.Folder -> "d:" + location.prefix
    is FileItem.File -> "f:$key"
}

internal fun FileItem.parentLocation(): Location = when (this) {
    is FileItem.File -> Location(bucket, key.take(key.lastIndexOf('/') + 1))
    is FileItem.Folder -> location.parent ?: Location(location.bucket)
}

/** Folders always stay visible so the user can keep navigating while a type filter is on. */
fun matchesFilter(item: FileItem, filter: TypeFilter): Boolean = when (item) {
    is FileItem.Folder -> true
    is FileItem.File -> when (filter) {
        TypeFilter.All -> true
        TypeFilter.Images -> item.kind == FileKind.Image
        TypeFilter.Videos -> item.kind == FileKind.Video
        TypeFilter.Documents -> item.kind == FileKind.Pdf || item.kind == FileKind.Text || item.kind == FileKind.Spreadsheet
    }
}

private val nameOrder: Comparator<String> =
    Comparator<String> { a, b -> String.CASE_INSENSITIVE_ORDER.compare(a, b) }.thenComparing { a, b -> a.compareTo(b) }

/**
 * Applies [filter] and [order]. Folders come first (sorted by name; they carry no size or time, so only
 * the Name field honours the direction for them), then files.
 */
fun arrangeItems(items: List<FileItem>, filter: TypeFilter, order: SortOrder): List<FileItem> {
    val folders = items.filterIsInstance<FileItem.Folder>()
    val files = items.filterIsInstance<FileItem.File>().filter { matchesFilter(it, filter) }

    var folderCmp = Comparator<FileItem.Folder> { a, b -> nameOrder.compare(a.name, b.name) }
    if (order.field == SortField.Name && !order.ascending) folderCmp = folderCmp.reversed()

    var fileCmp: Comparator<FileItem.File> = when (order.field) {
        SortField.Name -> Comparator { a, b -> nameOrder.compare(a.name, b.name) }
        SortField.Modified -> compareBy<FileItem.File> { it.lastModifiedMillis ?: 0L }
            .thenComparing { a, b -> nameOrder.compare(a.name, b.name) }
        SortField.Size -> compareBy<FileItem.File> { it.size }
            .thenComparing { a, b -> nameOrder.compare(a.name, b.name) }
    }
    if (!order.ascending) fileCmp = fileCmp.reversed()
    return folders.sortedWith(folderCmp) + files.sortedWith(fileCmp)
}

/** Sorting by time or size only sees what is loaded; tell the user when more pages remain. */
fun showPartialSortHint(order: SortOrder, hasMore: Boolean): Boolean =
    hasMore && order.field != SortField.Name

fun partialSortHint(order: SortOrder, loaded: Int): String {
    val by = if (order.field == SortField.Size) "大小" else "时间"
    return "按${by}排序只作用于已加载的 $loaded 项"
}

fun sortFieldLabel(field: SortField): String = when (field) {
    SortField.Name -> "名称"
    SortField.Modified -> "修改时间"
    SortField.Size -> "大小"
}

// ---------- Grid sections ----------

data class ItemSection(val key: String, val title: String, val items: List<FileItem>)

private val weekdays = mapOf(
    DayOfWeek.MONDAY to "周一", DayOfWeek.TUESDAY to "周二", DayOfWeek.WEDNESDAY to "周三",
    DayOfWeek.THURSDAY to "周四", DayOfWeek.FRIDAY to "周五", DayOfWeek.SATURDAY to "周六",
    DayOfWeek.SUNDAY to "周日",
)

/** 「12月8日 周一」; other years include the year; unknown time → 「更早」. */
fun dateSectionTitle(millis: Long?, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    if (millis == null) return "更早"
    val d = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val day = "${d.monthValue}月${d.dayOfMonth}日 ${weekdays.getValue(d.dayOfWeek)}"
    return if (d.year == today.year) day else "${d.year}年$day"
}

/**
 * Grid sections: a 「文件夹」 section, then files grouped by day when sorting by time (the order of
 * [items] is kept), otherwise a single 「文件」 section.
 */
fun buildSections(items: List<FileItem>, order: SortOrder, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<ItemSection> {
    val out = mutableListOf<ItemSection>()
    val folders = items.filterIsInstance<FileItem.Folder>()
    val files = items.filterIsInstance<FileItem.File>()
    if (folders.isNotEmpty()) out += ItemSection("s:folders", "文件夹", folders)
    if (files.isEmpty()) return out
    if (order.field == SortField.Modified) {
        var title: String? = null
        var bucket = mutableListOf<FileItem>()
        fun flush() {
            val t = title ?: return
            out += ItemSection("s:$t:${out.size}", t, bucket)
        }
        for (f in files) {
            val t = dateSectionTitle(f.lastModifiedMillis, now, zone)
            if (t != title) {
                flush()
                title = t
                bucket = mutableListOf()
            }
            bucket += f
        }
        flush()
    } else {
        out += ItemSection("s:files", "文件", files)
    }
    return out
}

// ---------- Selection ----------

fun selectedBytes(items: List<FileItem>, selected: Set<String>): Long =
    items.sumOf { if (it is FileItem.File && it.selectionKey() in selected) it.size else 0L }

fun selectedItems(items: List<FileItem>, selected: Set<String>): List<FileItem> =
    items.filter { it.selectionKey() in selected }

/** Keys between [anchor] and [current] (inclusive) in [ordered], or empty when either is unknown. */
fun dragRange(ordered: List<String>, anchor: String, current: String): List<String> {
    val a = ordered.indexOf(anchor)
    val c = ordered.indexOf(current)
    if (a < 0 || c < 0) return emptyList()
    return ordered.subList(minOf(a, c), maxOf(a, c) + 1)
}

// ---------- Delete ----------

const val TYPED_CONFIRM_THRESHOLD = 100L

fun needsTypedConfirmation(objectCount: Long): Boolean = objectCount > TYPED_CONFIRM_THRESHOLD

/** The 删除 button stays disabled until the estimate is known and, above 100 objects, the count is typed. */
fun isDeleteConfirmEnabled(estimate: DeleteEstimate?, typed: String): Boolean {
    if (estimate == null) return false
    if (!needsTypedConfirmation(estimate.objectCount)) return true
    return typed.trim() == estimate.objectCount.toString()
}

// ---------- Names & paths ----------

/** Returns an error message, or null when [name] is usable as a file or folder name. */
fun validateName(name: String, current: String? = null): String? {
    val n = name.trim()
    return when {
        n.isEmpty() -> "名称不能为空"
        n.contains('/') -> "名称不能包含 /"
        n == "." || n == ".." -> "名称不能是 . 或 .."
        current != null && n == current -> "名称没有变化"
        else -> null
    }
}

/** Range to preselect when renaming: the name without its extension (dotfiles select everything). */
fun renameSelection(name: String): IntRange {
    val dot = name.lastIndexOf('.')
    val end = if (dot > 0) dot else name.length
    return 0 until end
}

sealed interface PathParse {
    data class Ok(val location: Location) : PathParse
    data class Invalid(val message: String) : PathParse
}

/** Parses `oss://bucket/prefix` and accepts only paths inside [bucket]. */
fun parseOssPath(input: String, bucket: BucketRef): PathParse {
    val text = input.trim()
    if (!text.startsWith("oss://", ignoreCase = true)) return PathParse.Invalid("路径需要以 oss:// 开头")
    val rest = text.substring("oss://".length)
    val name = rest.substringBefore('/')
    if (name.isEmpty()) return PathParse.Invalid("缺少 Bucket 名称")
    if (name != bucket.name) return PathParse.Invalid("只能在当前 Bucket（${bucket.name}）内跳转")
    val segments = rest.substringAfter('/', "").split('/').filter { it.isNotEmpty() }
    if (segments.any { it == "." || it == ".." }) return PathParse.Invalid("路径不能包含 . 或 ..")
    val prefix = if (segments.isEmpty()) "" else segments.joinToString("/") + "/"
    return PathParse.Ok(Location(bucket, prefix))
}

/** True when moving folder [folderPrefix] into [target] would put it inside itself. */
fun isMoveIntoSelf(folderPrefix: String, target: Location, source: Location): Boolean =
    target.bucket == source.bucket && target.prefix.startsWith(folderPrefix)

// ---------- Presentation helpers ----------

private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

fun fileKindLabel(name: String, contentType: String?): String {
    val ext = name.substringAfterLast('.', "")
    if (ext.isNotEmpty() && ext.length <= 5) return ext.uppercase(Locale.US)
    return contentType?.substringAfter('/')?.uppercase(Locale.US) ?: "文件"
}

fun fullDateTime(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US).format(Instant.ofEpochMilli(millis).atZone(zone))

fun timeOfDay(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    TIME.format(Instant.ofEpochMilli(millis).atZone(zone))
