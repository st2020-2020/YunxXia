package app.yunxia.feature.preview

import app.yunxia.core.data.AppException
import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.FileDetails
import app.yunxia.core.data.ObjectRepository
import app.yunxia.core.data.ReadingProgress
import app.yunxia.core.data.RenameResult
import app.yunxia.core.data.UiError
import app.yunxia.core.data.fake.FakeAccountRepository
import app.yunxia.core.data.fake.FakeData
import app.yunxia.core.data.fake.FakeDataGraph
import app.yunxia.core.data.fake.FakeObjectRepository
import app.yunxia.core.oss.BucketRef
import app.yunxia.feature.preview.xlsx.testWorkbook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class PreviewViewModelTest {
    @get:Rule val cache = TemporaryFolder()
    private val account = FakeData.account
    private val bucket = FakeData.bucket
    private val key = "2026/notes.md"
    private val objects = PreviewObjects()
    private val graph = FakeDataGraph(
        accounts = FakeAccountRepository(listOf(account, account.copy(id = "another"))),
        objects = objects,
    )
    private val history = graph.history.observe(account.id)

    @Before fun setUp() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private fun viewer(fileKey: String = key) = PreviewViewModel(graph, account.id, bucket, fileKey, cache.root)

    private suspend fun textViewer(): PreviewViewModel {
        val vm = viewer()
        withTimeout(5_000) { vm.state.first { it.content is ContentState.Text } }
        return vm
    }

    @Test fun successfullyOpenedTextResumesOnlyWithinTheSameAccount() = runBlocking {
        val vm = textViewer()
        withTimeout(5_000) { history.first { it.files.any { file -> file.key == key } } }
        vm.saveReading(ReadingProgress(fraction = .41f))
        val saved = ReadingProgress(fraction = .41f, eTag = objects.version)
        assertEquals(saved, history.value.progress(bucket, key))
        val reopened = textViewer()
        assertEquals(saved, reopened.state.value.initialProgress)
        assertFalse(reopened.state.value.versionPending)
        graph.accounts.switchTo("another")
        reopened.saveReading(ReadingProgress(fraction = .84f))
        reopened.setFavorite(true)
        assertEquals(saved, history.value.progress(bucket, key))
        assertTrue(graph.history.observe("another").value.files.isEmpty())
        assertTrue(graph.buckets.favorites.value.none { it.fileKey == key })
    }

    @Test fun versionChangeDoesNotOverwritePositionBeforeUserChooses() = runBlocking {
        for (choice in listOf(0f, .62f)) {
            val old = ReadingProgress(fraction = .62f, eTag = "before")
            graph.history.openFile(account.id, bucket, key)
            graph.history.saveProgress(account.id, bucket, key, old)
            val vm = textViewer()
            assertTrue(vm.state.value.versionPending)
            vm.saveReading(ReadingProgress(fraction = .1f))
            assertEquals(old, history.value.progress(bucket, key))
            vm.acceptVersion(ReadingProgress(fraction = choice))
            assertFalse(vm.state.value.versionPending)
            assertEquals(ReadingProgress(fraction = choice, eTag = objects.version), history.value.progress(bucket, key))
        }
    }

    @Test fun loadFailureDoesNotEraseProgressOrPromoteFileInRecents() = runBlocking {
        val old = ReadingProgress(fraction = .33f, eTag = "before")
        graph.history.openFile(account.id, bucket, key)
        graph.history.saveProgress(account.id, bucket, key, old)
        graph.history.openFile(account.id, bucket, "other.txt")
        graph.buckets.setFileFavorite(bucket, key, true)
        objects.readError = ErrorKind.Network
        val vm = viewer()
        assertEquals(ErrorKind.Network, vm.state.value.failure?.kind)
        vm.opened(key)
        vm.saveReading(ReadingProgress())
        vm.setFavorite(false)
        assertEquals("other.txt", history.value.files.first().key)
        assertEquals(old, history.value.progress(bucket, key))
        assertTrue(graph.buckets.favorites.value.any { it.fileKey == key })
        objects.readError = null
        vm.retryContent()
        withTimeout(5_000) { history.first { it.files.first().key == key } }
        assertEquals(old, vm.state.value.initialProgress)
    }

    @Test fun unavailableFavoriteIsKeptUntilExplicitlyRemovedForNotFound() = runBlocking {
        graph.buckets.setFileFavorite(bucket, key, true)
        objects.detailsError = ErrorKind.AccessDenied
        val vm = viewer()
        vm.setFavorite(false)
        assertTrue(graph.buckets.favorites.value.any { it.fileKey == key })
        objects.detailsError = ErrorKind.NotFound
        vm.retry()
        assertEquals(ErrorKind.NotFound, vm.state.value.failure?.kind)
        assertTrue(graph.buckets.favorites.value.any { it.fileKey == key })
        vm.setFavorite(false)
        assertTrue(graph.buckets.favorites.value.none { it.fileKey == key })
        assertTrue(graph.buckets.favorites.value.any { it.location == FakeData.root && it.fileKey == null })
        assertTrue(history.value.files.isEmpty())
    }

    @Test fun disabledHistoryDoesNotResumeOrStoreReading() = runBlocking {
        graph.history.setEnabled(account.id, false)
        val vm = textViewer()
        assertNull(vm.state.value.initialProgress)
        vm.saveReading(ReadingProgress(fraction = .55f))
        graph.history.setEnabled(account.id, true)
        assertTrue(history.value.files.isEmpty())
    }

    @Test fun imageMetadataAndAdjacentPreloadsDoNotCountAsOpened() {
        val imageKey = "2026/IMG_2041.jpg"
        val vm = viewer(imageKey)
        assertTrue(history.value.files.isEmpty())
        vm.opened("2026/other.jpg")
        assertTrue(history.value.files.isEmpty())
        vm.opened(imageKey)
        assertEquals(imageKey, history.value.files.single().key)
    }

    @Test fun pdfDoesNotCountAsReadBeforeFirstPageRenders() = runBlocking {
        val path = "2026/report.pdf"
        val file = objects.details(bucket, path).file
        val name = previewCacheName(account.id, file)
        assertFalse(name == previewCacheName("another", file))
        assertFalse(name == previewCacheName(account.id, file.copy(eTag = "updated")))
        File(cache.newFolder("preview-pdf"), "$name.pdf").writeBytes(ByteArray(file.size.toInt()))
        val vm = viewer(path)
        assertTrue(vm.state.value.content is ContentState.PdfReady)
        vm.saveReading(ReadingProgress(page = 1))
        assertTrue(history.value.files.isEmpty())
        vm.opened(path)
        vm.saveReading(ReadingProgress(page = 13))
        val reopened = viewer(path)
        val last = ReadingProgress(page = 13, eTag = objects.version)
        assertEquals(last, reopened.state.value.initialProgress)
        reopened.saveReading(ReadingProgress(page = 1))
        assertEquals(last, history.value.progress(bucket, path))
    }

    @Test fun spreadsheetCacheOpensOnlyCurrentVersionAndCanBeHandedOff() = runBlocking {
        val key = "2026/report.xlsx"
        val temp = testWorkbook(cache.newFile())
        objects.sheetSize = temp.length()
        val file = objects.details(bucket, key).file
        val path = File(cache.root, "preview-open/${previewCacheName(account.id, file)}/document.xlsx")
        temp.copyTo(path)
        val vm = viewer(key)
        val ready = withTimeout(5_000) { vm.state.first { it.content is ContentState.WorkbookReady } }
        assertEquals(PreviewKind.Spreadsheet, ready.kind)
        assertTrue(history.value.files.isEmpty())
        (ready.content as ContentState.WorkbookReady).book.readSheet(0)
        vm.opened(key)
        assertEquals(key, history.value.files.single().key)
        vm.openWithExternalApp()
        assertEquals(path.absolutePath, vm.state.value.externalOpenPath)
        vm.externalOpenHandled()
        graph.accounts.switchTo("another")
        vm.openWithExternalApp()
        assertNull(vm.state.value.externalOpenPath)
    }

    @Test fun brokenAndOversizeSpreadsheetsDoNotEnterHistory() = runBlocking {
        val key = "2026/bad.xlsx"
        objects.sheetSize = XLSX_PREVIEW_LIMIT_BYTES + 1
        val big = viewer(key)
        assertEquals("文件太大，无法预览", big.state.value.failure?.title)
        objects.sheetSize = 20
        val file = objects.details(bucket, key).file
        val folder = cache.newFolder("preview-open", previewCacheName(account.id, file))
        File(folder, "document.xlsx").writeBytes(ByteArray(20))
        val failed = viewer(key)
        val state = withTimeout(5_000) { failed.state.first { it.failure != null } }
        assertEquals("无法预览表格", state.failure?.title)
        assertTrue(history.value.files.isEmpty())
    }

    @Test fun queuedRenameKeepsTheOriginalPathAndAvoidsPrematureSuccess() = runBlocking {
        val vm = textViewer()
        vm.requestRename()
        vm.confirmRename("renamed.md")
        val result = vm.state.value
        assertEquals(key, result.file?.key)
        assertFalse(result.returnToBrowser)
        assertFalse(result.busy)
        assertTrue(result.message.orEmpty().contains("重命名队列"))
    }

    private class PreviewObjects : ObjectRepository by FakeObjectRepository() {
        val version = "current"
        var sheetSize: Long? = null
        var detailsError: ErrorKind? = null
        var readError: ErrorKind? = null

        override suspend fun details(bucket: BucketRef, key: String): FileDetails {
            detailsError?.let { throw AppException(UiError(it, "失败", "不可访问")) }
            val details = FakeObjectRepository().details(bucket, key)
            return details.copy(file = details.file.copy(eTag = version, size = sheetSize ?: details.file.size))
        }

        override suspend fun readText(bucket: BucketRef, key: String, maxBytes: Long): String {
            readError?.let { throw AppException(UiError(it, "失败", "无法读取")) }
            return "# 标题\n\n正文\n\n## 第二节"
        }

        override suspend fun rename(bucket: BucketRef, key: String, newName: String) =
            RenameResult(parentPrefix(key) + newName, "job")
    }
}
