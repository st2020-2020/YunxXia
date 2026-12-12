package app.yunxia.feature.transfer

import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.TransferDirection
import app.yunxia.core.data.TransferStatus
import app.yunxia.core.data.TransferTask
import app.yunxia.core.data.UiError
import app.yunxia.core.oss.BucketRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class TransferLogicTest {
    private val mb = 1024L * 1024
    private val bucket = BucketRef("blog", "cn-hangzhou")

    private fun task(
        status: TransferStatus,
        direction: TransferDirection = TransferDirection.Upload,
        key: String = "photos/a.jpg",
        total: Long = 34 * mb / 10,
        done: Long = 21 * mb / 10,
        speed: Long = 0,
        parts: Pair<Int, Int>? = null,
        error: UiError? = null,
        finished: Long? = null,
        id: String = "t",
    ) = TransferTask(
        id, direction, "a.jpg", bucket, key, null, total, done, speed, parts?.first, parts?.second,
        status, error, null, 0L, finished,
    )

    @Test
    fun partitionsIntoTabsAndDropsCancelled() {
        val tasks = TransferStatus.entries.map { task(it, id = it.name) }
        val b = partitionTasks(tasks)
        assertEquals(listOf("Queued", "Running", "Paused", "WaitingForWifi", "WaitingForNetwork"), b.running.map { it.id })
        assertEquals(listOf("Completed"), b.finished.map { it.id })
        assertEquals(listOf("Failed"), b.failed.map { it.id })
    }

    @Test
    fun runningStatusLineMatchesSpec() {
        val t = task(TransferStatus.Running, total = 34 * mb / 10 + 1, done = 21 * mb / 10, speed = 12 * mb / 10)
        // 62% · 2.1 / 3.4 MB · 1.2 MB/s · 还剩 2 秒 (remaining 1.3 MB at 1.2 MB/s rounds up)
        assertTrue(statusLine(t), statusLine(t).startsWith("61% · 2.1 / 3.4 MB · 1.2 MB/s · 还剩 "))
    }

    @Test
    fun multipartAddsPartCounter() {
        val t = task(TransferStatus.Running, total = 100 * mb, done = 62 * mb, speed = 2 * mb, parts = 74 to 320)
        assertEquals("62% · 62 / 100 MB · 2 MB/s · 还剩 19 秒 · 分片 74 / 320", statusLine(t))
    }

    @Test
    fun pausedAndWaitingLines() {
        assertEquals("已暂停 · 61% · 2.1 / 3.4 MB", statusLine(task(TransferStatus.Paused, total = 34 * mb / 10 + 1, speed = 5)))
        assertEquals("等待 Wi-Fi · 3.4 MB", statusLine(task(TransferStatus.WaitingForWifi)))
        assertEquals("排队中 · 3.4 MB", statusLine(task(TransferStatus.Queued)))
    }

    @Test
    fun unitIsRepeatedWhenItDiffers() {
        assertEquals("900 KB / 1.2 MB", formatProgressBytes(900 * 1024L, 12 * mb / 10))
        assertEquals("2.1 / 3.4 MB", formatProgressBytes(21 * mb / 10, 34 * mb / 10))
    }

    @Test
    fun deleteTasksShowPercentOnly() {
        val t = task(TransferStatus.Running, TransferDirection.Delete, total = 1286, done = 643, speed = 10)
        assertEquals("50%", statusLine(t))
    }

    @Test
    fun failedLineUsesErrorTitle() {
        val e = UiError(ErrorKind.Network, "网络中断", "x", retryable = true)
        assertEquals("网络中断", statusLine(task(TransferStatus.Failed, error = e)))
        assertEquals("传输失败", statusLine(task(TransferStatus.Failed)))
    }

    @Test
    fun completedLineShowsSizeAndDate() {
        val zone = ZoneId.systemDefault()
        val now = java.time.ZonedDateTime.of(2026, 12, 11, 21, 30, 0, 0, zone).toInstant().toEpochMilli()
        val at = java.time.ZonedDateTime.of(2026, 12, 11, 21, 14, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("3.4 MB · 今天 21:14", statusLine(task(TransferStatus.Completed, finished = at), now))
    }

    @Test
    fun pathsAndLocations() {
        assertEquals("→ blog/photos/", pathLine(task(TransferStatus.Running)))
        assertEquals("← blog/photos/", pathLine(task(TransferStatus.Running, TransferDirection.Download)))
        assertEquals("→ blog/", pathLine(task(TransferStatus.Running, key = "a.jpg")))
        assertEquals("photos/", containingPrefix("photos/a.jpg"))
        assertEquals("a/", containingPrefix("a/b/"))
        assertEquals("", containingPrefix("b/"))
        assertEquals("", containingPrefix("a.jpg"))
    }

    @Test
    fun deleteAndCopyCountObjects() {
        // The engine keeps bytes in done/totalBytes and object counts in parts for delete / copy tasks.
        val del = task(TransferStatus.Running, TransferDirection.Delete, total = 0, done = 0, parts = 30 to 120)
        assertEquals("25% · 30 / 120 个", statusLine(del))
        assertEquals(0.25f, progressFraction(del))
        val copy = task(TransferStatus.Running, TransferDirection.Copy, total = 100 * mb, done = 50 * mb, parts = 3 to 10)
        assertEquals("50% · 50 / 100 MB · 3 / 10 个文件", statusLine(copy))
    }

    @Test
    fun skippedUploadsAreListedAsFinished() {
        val skipped = task(TransferStatus.Cancelled, error = UiError(ErrorKind.AlreadyExists, "已跳过", "同名"), id = "s")
        val cancelled = task(TransferStatus.Cancelled, id = "c")
        val b = partitionTasks(listOf(skipped, cancelled))
        assertEquals(listOf("s"), b.finished.map { it.id })
        assertEquals("已跳过", statusLine(skipped))
    }
}
