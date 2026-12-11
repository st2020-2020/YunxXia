package app.yunxia.feature.transfer

import app.yunxia.core.data.Location
import app.yunxia.core.data.TransferDirection
import app.yunxia.core.data.TransferStatus
import app.yunxia.core.data.TransferTask
import app.yunxia.core.designsystem.format.formatBytes
import app.yunxia.core.designsystem.format.formatEta
import app.yunxia.core.designsystem.format.formatShortDate
import app.yunxia.core.designsystem.format.formatSpeed

/**
 * Tasks split into the three tabs. Cancelled tasks are not shown, except uploads that were skipped
 * because of a name clash (Cancelled with an error such as 「已跳过」): those are listed as finished.
 */
internal data class TaskBuckets(
    val running: List<TransferTask>,
    val finished: List<TransferTask>,
    val failed: List<TransferTask>,
)

internal fun partitionTasks(tasks: List<TransferTask>): TaskBuckets = TaskBuckets(
    running = tasks.filter {
        when (it.status) {
            TransferStatus.Queued, TransferStatus.Running, TransferStatus.Paused, TransferStatus.WaitingForWifi -> true
            else -> false
        }
    },
    finished = tasks.filter { it.status == TransferStatus.Completed || isSkipped(it) },
    failed = tasks.filter { it.status == TransferStatus.Failed },
)

/** Upload skipped by the 跳过 conflict policy (the engine records it as Cancelled with an error). */
internal fun isSkipped(task: TransferTask): Boolean = task.status == TransferStatus.Cancelled && task.error != null

/**
 * Object counts (done, total) of delete / copy / move tasks; the engine keeps bytes in done/totalBytes
 * and the number of objects in partsDone/partsTotal for these.
 */
private fun objectCounts(task: TransferTask): Pair<Long, Long>? {
    if (task.direction != TransferDirection.Delete && task.direction != TransferDirection.Copy) return null
    val total = task.partsTotal?.takeIf { it > 0 } ?: return null
    return (task.partsDone ?: 0).toLong() to total.toLong()
}

/** (done, total) the progress bar follows: bytes, or object counts for deletes / byte-less copies. */
private fun progressUnits(task: TransferTask): Pair<Long, Long> {
    val counts = objectCounts(task)
    return if (counts != null && (task.direction == TransferDirection.Delete || task.totalBytes <= 0)) counts
    else task.doneBytes to task.totalBytes
}

internal fun progressFraction(task: TransferTask): Float {
    val (done, total) = progressUnits(task)
    return if (total <= 0) 0f else (done.toDouble() / total).toFloat().coerceIn(0f, 1f)
}

/** Whole percent, rounded down so "100%" only shows when the transfer is really complete. */
internal fun progressPercent(task: TransferTask): Int {
    val (done, total) = progressUnits(task)
    return if (total <= 0) 0 else (done * 100 / total).toInt().coerceIn(0, 100)
}

/** "2.1 / 3.4 MB" — the unit is written once when both sides share it, otherwise "900 KB / 1.2 MB". */
internal fun formatProgressBytes(done: Long, total: Long): String {
    val d = formatBytes(done)
    val t = formatBytes(total)
    val dUnit = d.substringAfterLast(' ')
    val tUnit = t.substringAfterLast(' ')
    return if (dUnit == tUnit) "${d.substringBeforeLast(' ')} / $t" else "$d / $t"
}

private fun progressParts(task: TransferTask, withSpeed: Boolean): String {
    val parts = mutableListOf("${progressPercent(task)}%")
    val counts = objectCounts(task)
    if (task.direction == TransferDirection.Delete || task.totalBytes <= 0) {
        if (counts != null) parts += "${counts.first} / ${counts.second} 个"
        return parts.joinToString(" · ")
    }
    parts += formatProgressBytes(task.doneBytes, task.totalBytes)
    if (withSpeed && task.bytesPerSecond > 0) {
        parts += formatSpeed(task.bytesPerSecond)
        val remaining = task.totalBytes - task.doneBytes
        if (remaining > 0) parts += formatEta((remaining + task.bytesPerSecond - 1) / task.bytesPerSecond)
    }
    val total = task.partsTotal
    val done = task.partsDone
    if (counts != null) {
        if (counts.second > 1) parts += "${counts.first} / ${counts.second} 个文件"
    } else if (total != null && total > 1 && done != null) {
        parts += "分片 $done / $total"
    }
    return parts.joinToString(" · ")
}

/** The grey line under the progress bar, e.g. `62% · 2.1 / 3.4 MB · 1.2 MB/s · 还剩 3 秒 · 分片 74 / 320`. */
internal fun statusLine(task: TransferTask, now: Long = System.currentTimeMillis()): String = when (task.status) {
    TransferStatus.Running -> progressParts(task, withSpeed = true)
    TransferStatus.Queued -> if (task.totalBytes > 0) "排队中 · ${formatBytes(task.totalBytes)}" else "排队中"
    TransferStatus.Paused -> "已暂停 · ${progressParts(task, withSpeed = false)}"
    TransferStatus.WaitingForWifi ->
        if (task.totalBytes > 0) "等待 Wi-Fi · ${formatBytes(task.totalBytes)}" else "等待 Wi-Fi"
    TransferStatus.Completed -> listOfNotNull(
        task.totalBytes.takeIf { it > 0 && task.direction != TransferDirection.Delete }?.let { formatBytes(it) },
        formatShortDate(task.finishedAtMillis ?: task.createdAtMillis, now),
    ).joinToString(" · ")
    TransferStatus.Failed -> task.error?.title ?: "传输失败"
    TransferStatus.Cancelled -> task.error?.title ?: "已取消"
}

/** Folder prefix (ending in "/", "" at the root) that contains [key]; a trailing "/" key is treated as a folder itself. */
internal fun containingPrefix(key: String): String {
    val parent = key.trimEnd('/').substringBeforeLast('/', "")
    return if (parent.isEmpty()) "" else "$parent/"
}

internal fun containingLocation(task: TransferTask): Location = Location(task.bucket, containingPrefix(task.key))

/** Mono path line: 「→ bucket/prefix/」 for uploads, 「← bucket/prefix/」 for downloads. */
internal fun pathLine(task: TransferTask): String {
    val path = "${task.bucket.name}/${containingPrefix(task.key)}"
    return when (task.direction) {
        TransferDirection.Upload, TransferDirection.Copy -> "→ $path"
        TransferDirection.Download -> "← $path"
        TransferDirection.Delete -> path
    }
}
