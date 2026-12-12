package app.yunxia.feature.transfer

import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.TransferDirection
import app.yunxia.core.data.TransferStatus
import app.yunxia.core.data.TransferTask
import app.yunxia.core.data.UiError
import app.yunxia.core.data.fake.FakeSettingsRepository
import app.yunxia.core.data.fake.FakeTransferRepository
import app.yunxia.core.oss.BucketRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TransferGroupTest {
    private val bucket = BucketRef("test", "cn-shanghai")
    private fun task(id: Int, status: TransferStatus, batch: String? = "batch") = TransferTask(
        "$id", TransferDirection.Upload, "$id.jpg", bucket, "docs/$id.jpg", null,
        100, 20, 10, null, null, status, null, null, id.toLong(), null, batchId = batch,
    )

    @Before fun setup() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun batchSpansStatusesAndPreservesPickerOrder() {
        val tasks = listOf(task(3, TransferStatus.Failed), task(2, TransferStatus.Running), task(1, TransferStatus.Completed))
        val group = groupTransfers(tasks).single()
        assertEquals(listOf("1", "2", "3"), group.tasks.map { it.id })
        assertEquals(TransferSection.Running, group.section)
        assertEquals(46, group.percent)
        assertEquals("docs/", containingLocation(group.first).prefix)
        assertEquals("成功 1 项，失败 1 项", group.result)
    }

    @Test fun onlyFailedFilesAreRetriedAndSkippedRemainDistinct() = runTest {
        val skipped = task(4, TransferStatus.Cancelled).copy(error = UiError(ErrorKind.AlreadyExists, "已跳过", "同名文件"))
        val tasks = listOf(skipped, task(3, TransferStatus.Failed), task(2, TransferStatus.Completed), task(1, TransferStatus.Completed))
        val group = groupTransfers(tasks).single()
        assertEquals(TransferSection.Attention, group.section)
        assertEquals("成功 2 项，失败 1 项，跳过 1 项", group.result)
        val repo = FakeTransferRepository(tasks)
        TransfersViewModel(repo, FakeSettingsRepository()).retryFailed(group)
        assertEquals(listOf("Cancelled", "Queued", "Completed", "Completed"), repo.tasks.first().map { it.status.name })
    }

    @Test fun waitingAndPauseActionsNeverRestartSuccesses() = runTest {
        val tasks = listOf(task(1, TransferStatus.WaitingForNetwork), task(2, TransferStatus.Completed))
        val group = groupTransfers(tasks).single()
        assertTrue(group.offline)
        assertEquals("等待网络", group.status)
        val repo = FakeTransferRepository(tasks)
        val vm = TransfersViewModel(repo, FakeSettingsRepository())
        vm.toggle(group)
        val paused = groupTransfers(repo.tasks.first()).single()
        assertTrue(paused.paused)
        vm.toggle(paused)
        assertEquals(listOf("Queued", "Completed"), repo.tasks.first().map { it.status.name })
    }

    @Test fun cleanupIsNotAvailableThroughOrdinaryRetryOrSwipe() = runTest {
        val task = task(1, TransferStatus.Failed, null).copy(direction = TransferDirection.Rename, pendingSourceDelete = true)
        val group = groupTransfers(listOf(task)).single()
        assertTrue(group.partial)
        assertEquals("重命名未完成", group.status)
        val repo = FakeTransferRepository(listOf(task))
        val vm = TransfersViewModel(repo, FakeSettingsRepository())
        vm.retryFailed(group)
        vm.remove(group)
        assertEquals(task, repo.tasks.first().single())
        vm.keepBoth(task.id)
        val finished = groupTransfers(repo.tasks.first()).single()
        assertFalse(finished.partial)
        assertEquals("已保留两份", finished.status)
    }

    @Test fun unrelatedTasksDoNotCollapseIntoOneBatch() {
        val input = listOf(
            task(1, TransferStatus.Completed, null), task(2, TransferStatus.Completed, null),
            task(3, TransferStatus.Failed).copy(direction = TransferDirection.Download),
            task(4, TransferStatus.Completed), task(5, TransferStatus.Cancelled),
        )
        assertEquals(listOf("4", "3", "2", "1"), groupTransfers(input).map { it.first.id })
    }
}
