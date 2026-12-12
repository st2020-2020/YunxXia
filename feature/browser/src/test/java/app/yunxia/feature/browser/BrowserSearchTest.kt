package app.yunxia.feature.browser

import app.yunxia.core.data.BucketRepository
import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.FileItem
import app.yunxia.core.data.FilePage
import app.yunxia.core.data.Location
import app.yunxia.core.data.ObjectRepository
import app.yunxia.core.data.UiError
import app.yunxia.core.data.fake.FakeBucketRepository
import app.yunxia.core.data.fake.FakeData
import app.yunxia.core.data.fake.FakeDataGraph
import app.yunxia.core.data.fake.FakeObjectRepository
import app.yunxia.core.data.fake.FakeSettingsRepository
import app.yunxia.core.data.fake.FakeTransferRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BrowserSearchTest {
    private val root = Location(FakeData.bucket)
    private val docs = root.child("docs")
    private val notes = FakeData.file("notes.md", 40, docs.prefix)

    @Before fun setup() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.browser(
        objects: ObjectRepository,
        location: Location = root,
        search: Boolean = true,
        query: String = "",
        prefix: String = location.prefix,
    ): BrowserViewModel {
        val vm = BrowserViewModel(
            location, objects, FakeTransferRepository(emptyList()), FakeSettingsRepository(), FakeBucketRepository(),
            searchMode = search, initialQuery = query, initialPrefix = prefix,
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        return vm
    }

    @Test fun localHistoryIncludesOtherSpacesButSuggestionsStayRelativeToTheCloudScope() {
        val history = FakeDataGraph().history
        val id = FakeData.account.id
        history.openDirectory(id, docs)
        history.openFile(id, FakeData.bucket, notes.key)
        history.openFile(id, FakeData.blogBucket, "archive/NOTES.txt")
        val matches = history.observe(id).value.matches(" /NoteS ")
        assertEquals(listOf("archive/NOTES.txt", "docs/notes.md"), matches.files.map { it.key })
        assertEquals("docs/notes.md", matches.pathHint(root, "notes"))
        assertEquals("notes.md", matches.pathHint(docs, "notes"))
        assertNull(matches.pathHint(root.child("other"), "notes"))
        assertEquals(listOf(docs), history.observe(id).value.matches("DOC").directories)
        history.setEnabled(id, false)
        assertTrue(history.observe(id).value.matches("notes").isEmpty)
    }

    @Test fun idleOrSlashOnlyDoesNotListAndChangingFolderReusesTheQuery() = runTest {
        val calls = mutableListOf<Pair<Location, String>>()
        val backend = FakeObjectRepository(FilePage(listOf(notes), null))
        val objects = object : ObjectRepository by backend {
            override suspend fun search(location: Location, query: String, token: String?): FilePage {
                calls += location to query
                return backend.search(location, query, token)
            }
        }
        val vm = browser(objects)
        vm.setQuery(" /// ")
        advanceTimeBy(500)
        assertTrue(calls.isEmpty())
        assertFalse(vm.uiState.value.searching)
        vm.setQuery("n")
        vm.setQuery("notes")
        advanceTimeBy(299)
        assertTrue(calls.isEmpty())
        advanceTimeBy(2)
        assertEquals(listOf(root to "notes"), calls)
        assertTrue(vm.uiState.value.items.isEmpty())
        vm.setSearchLocation(Location(FakeData.blogBucket))
        assertEquals(root, vm.uiState.value.searchLocation)
        vm.setSearchLocation(docs)
        assertEquals("notes", vm.uiState.value.query)
        assertEquals(listOf(notes), vm.uiState.value.items)
        assertEquals(listOf(root to "notes", docs to "notes"), calls)
        vm.setQuery(" /docs/no ")
        vm.setSearchLocation(root)
        assertEquals(root to "docs/no", calls.last())
        assertEquals(listOf(notes), vm.uiState.value.items)
    }

    @Test fun latePagesCannotReplaceOrAppendToANewerSearch() = runTest {
        val first = CompletableDeferred<FilePage>()
        val next = CompletableDeferred<FilePage>()
        val objects = object : ObjectRepository by FakeObjectRepository() {
            override suspend fun search(location: Location, query: String, token: String?) = when {
                query == "old" -> withContext(NonCancellable) { first.await() }
                token != null -> withContext(NonCancellable) { next.await() }
                query == "docs/" -> FilePage(listOf(notes), "more")
                else -> FilePage(emptyList(), null)
            }
        }
        val vm = browser(objects, query = "old")
        advanceTimeBy(301)
        vm.setQuery("docs/")
        advanceTimeBy(301)
        first.complete(FilePage(emptyList(), null))
        runCurrent()
        assertEquals(listOf(notes), vm.uiState.value.items)
        assertTrue(vm.uiState.value.hasMore)
        vm.loadMore()
        assertTrue(vm.uiState.value.loadingMore)
        vm.setQuery("other")
        advanceTimeBy(301)
        next.complete(FilePage(listOf(notes), "stale"))
        runCurrent()
        assertTrue(vm.uiState.value.items.isEmpty())
        assertFalse(vm.uiState.value.hasMore)
        assertFalse(vm.uiState.value.loadingMore)
        assertFalse(vm.uiState.value.searching)
    }

    @Test fun restoredScopeAndQuerySurviveFailureAndRetry() = runTest {
        var offline = true
        val objects = object : ObjectRepository by FakeObjectRepository() {
            override suspend fun search(location: Location, query: String, token: String?): FilePage {
                assertEquals(docs, location)
                assertEquals("no", query)
                if (offline) error("offline")
                return FilePage(listOf(notes), null)
            }
        }
        val vm = browser(objects, query = "no", prefix = docs.prefix)
        advanceTimeBy(301)
        assertNotNull(vm.uiState.value.error)
        assertFalse(vm.uiState.value.searching)
        offline = false
        vm.refresh()
        assertNull(vm.uiState.value.error)
        assertEquals(listOf(notes), vm.uiState.value.items)
        assertEquals("no", vm.uiState.value.query)
        assertEquals(docs, vm.uiState.value.searchLocation)
    }

    @Test fun emptyFolderMarkerAndEmptyRootAreNotMissingShortcuts() = runTest {
        val missing = FakeObjectRepository(FilePage(emptyList(), null))
        val marker = FakeObjectRepository(FilePage(emptyList(), null, hasFolderMarker = true))
        assertFalse(browser(missing, root, search = false).uiState.value.missingFolder)
        assertFalse(browser(marker, docs, search = false).uiState.value.missingFolder)
        assertTrue(browser(missing, docs, search = false).uiState.value.missingFolder)
    }

    @Test fun refreshedDirectoryRejectsLatePagesAndOverlappingRows() = runTest {
        val delayed = CompletableDeferred<FilePage>()
        var refreshCount = 0
        val objects = object : ObjectRepository by FakeObjectRepository() {
            override suspend fun listPage(location: Location, token: String?, pageSize: Int): FilePage = when (token) {
                null -> FilePage(listOf(notes), (++refreshCount).toString())
                "1" -> withContext(NonCancellable) { delayed.await() }
                else -> FilePage(listOf(notes, FakeData.file("b.md", 2, docs.prefix)), token)
            }
        }
        val vm = browser(objects, docs, search = false)
        vm.loadMore()
        assertTrue(vm.uiState.value.loadingMore)
        vm.refresh(silent = true)
        delayed.complete(FilePage(listOf(FakeData.file("old.md", 1)), null))
        runCurrent()
        assertEquals(listOf(notes), vm.uiState.value.items)
        assertTrue(vm.uiState.value.hasMore)
        vm.loadMore()
        assertFalse(vm.uiState.value.hasMore)
        assertEquals(listOf("b.md", "notes.md"), vm.uiState.value.items.map { it.name })
    }

    @Test fun spacePickerShowsTheRealFailureAndRetriesTheActiveAccount() = runTest {
        val store = FakeBucketRepository(emptyList())
        var attempts = 0
        val repo = object : BucketRepository by store {
            override suspend fun refresh() {
                if (++attempts == 1) store.error.value = UiError(ErrorKind.Network, "网络不可用", "请重试")
                else {
                    store.buckets.value = FakeData.buckets
                    store.error.value = null
                }
            }
        }
        val vm = FolderPickerViewModel(null, FakeObjectRepository(), repo)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        assertEquals(ErrorKind.Network, vm.uiState.value.error?.kind)
        vm.retry()
        assertEquals(FakeData.buckets, vm.uiState.value.buckets)
        assertNull(vm.uiState.value.error)
        assertEquals(2, attempts)
    }

    @Test fun pathExamplesUseExistingFoldersOrWholeUnicodeCodePoints() {
        assertEquals("docs/", pathExample(listOf(notes, FileItem.Folder("docs", docs))))
        assertEquals("ab📄", pathExample(listOf(FakeData.file("ab📄01.txt", 1))))
        assertNull(pathExample(emptyList()))
    }
}
