package app.yunxia.feature.upload

import app.yunxia.core.data.AppSettings
import app.yunxia.core.data.ConflictPolicy
import app.yunxia.core.data.Location
import app.yunxia.core.data.NamingRule
import app.yunxia.core.data.SettingsRepository
import app.yunxia.core.data.TransferRepository
import app.yunxia.core.data.UploadItem
import app.yunxia.core.data.UploadOptions
import app.yunxia.core.data.fake.FakeAccountRepository
import app.yunxia.core.data.fake.FakeData
import app.yunxia.core.data.fake.FakeDataGraph
import app.yunxia.core.data.fake.FakeObjectRepository
import app.yunxia.core.data.fake.FakeSettingsRepository
import app.yunxia.core.data.fake.FakeTransferRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UploadViewModelTest {
    private val first = FakeData.account
    private val second = first.copy(id = "second", manualBuckets = listOf(FakeData.blogBucket))
    private val accounts = FakeAccountRepository(listOf(first, second))
    private val start = UploadDestination(first.id, FakeData.root)
    private val other = UploadDestination(second.id, Location(FakeData.blogBucket, "assets/"))
    private val one = UploadItem("content://test/a", "a.jpg", 10, "image/jpeg")
    private val two = UploadItem("content://test/b", "b.md", 30, "text/plain")
    private val three = UploadItem("content://test/c", "c.pdf", -1, "application/pdf")

    private data class Batch(val files: List<UploadItem>, val destination: UploadDestination, val options: UploadOptions)
    private val batches = mutableListOf<Batch>()
    private var hold: CompletableDeferred<Unit>? = null
    private var failOnce = false
    private val transfers = object : TransferRepository by FakeTransferRepository(emptyList()) {
        override suspend fun enqueueUploads(
            items: List<UploadItem>, target: Location, options: UploadOptions, expectedAccountId: String?,
        ): List<String> {
            assertEquals(accounts.current.value?.id, expectedAccountId)
            hold?.await()
            if (failOnce) {
                failOnce = false
                error("Could not stage files")
            }
            batches += Batch(items, UploadDestination(checkNotNull(expectedAccountId), target), options)
            return items.map { it.uri }
        }
    }

    private fun model(
        files: List<UploadItem> = listOf(one),
        settings: SettingsRepository = FakeSettingsRepository(),
    ) = UploadViewModel(FakeObjectRepository(), transfers, settings, accounts, start, files)

    @Before fun setup() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun previewDoesNotSwitchAccountsAndOnlyTheReviewedDestinationCanBeSubmitted() = runTest {
        val vm = model(emptyList())
        vm.select(listOf(two, one, two, three))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        vm.toggleIncoming(one.uri)
        vm.toggleIncoming(two.uri)
        vm.toggleIncoming(two.uri)
        assertEquals(listOf(two, three), vm.uiState.value.selected)
        assertEquals(30L, vm.uiState.value.incomingBytes)
        vm.setTarget(other)
        vm.submit(start)
        assertEquals(first, accounts.current.value)
        assertTrue(batches.isEmpty())
        vm.submit(other)
        assertEquals(UploadEvent.Started(2, other), vm.events.first())
        assertEquals(second, accounts.current.value)
        assertEquals(Batch(listOf(two, three), other, UploadOptions()), batches.single())
    }

    @Test fun emptySelectionAndRepeatedTapsNeverCreateAnotherBatch() = runTest {
        val vm = model()
        vm.toggleIncoming(one.uri)
        vm.submit(start)
        assertTrue(batches.isEmpty())
        vm.toggleIncoming(one.uri)
        hold = CompletableDeferred()
        vm.submit(start)
        vm.setTarget(other)
        vm.submit(start)
        hold?.complete(Unit)
        vm.submit(start)
        assertEquals(UploadEvent.Started(1, start), vm.events.first())
        assertEquals(start, batches.single().destination)
    }

    @Test fun missingAccountOrUnlistedManualSpaceCannotReceiveFiles() = runTest {
        val vm = model()
        val invalid = other.copy(location = start.location)
        vm.setTarget(invalid)
        vm.submit(invalid)
        assertTrue(vm.events.first() is UploadEvent.Failed)
        vm.setTarget(other)
        accounts.remove(second.id)
        vm.submit(other)
        assertTrue(vm.events.first() is UploadEvent.Failed)
        assertEquals(first, accounts.current.value)
        assertTrue(batches.isEmpty())
    }

    @Test fun anotherActiveAccountInvalidatesTheConfirmation() = runTest {
        val vm = model()
        accounts.switchTo(second.id)
        vm.submit(start)
        assertTrue(vm.events.first() is UploadEvent.Failed)
        assertEquals(second, accounts.current.value)
        assertTrue(batches.isEmpty())
    }

    @Test fun failedStagingCanRetryWithoutLosingTheConfirmedOptions() = runTest {
        val write = CompletableDeferred<Unit>()
        val slowSettings = object : SettingsRepository by FakeSettingsRepository() {
            override suspend fun update(transform: (AppSettings) -> AppSettings) = write.await()
        }
        val vm = model(settings = slowSettings)
        vm.setTarget(other)
        vm.setConflict(ConflictPolicy.Skip)
        vm.setNaming(NamingRule.Random)
        failOnce = true
        vm.submit(other)
        assertTrue(vm.events.first() is UploadEvent.Failed)
        vm.submit(other)
        assertEquals(UploadEvent.Started(1, other), vm.events.first())
        assertEquals(ConflictPolicy.Skip, batches.single().options.conflict)
        assertEquals(NamingRule.Random, batches.single().options.naming)
        write.complete(Unit)
    }

    @Test fun defaultTargetUsesOnlyVisibleHistoryAndAnAvailableSpace() {
        val history = FakeDataGraph().history
        val spaces = FakeData.buckets
        fun target(shared: Boolean, count: Int = spaces.size) =
            defaultUploadDestination(spaces.take(count), history.observe(first.id).value, shared)
        history.rememberUpload(first.id, other.location)
        history.selectSpace(first.id, FakeData.bucket)
        history.openDirectory(first.id, start.location)
        assertEquals(other.location, target(true))
        assertEquals(start.location, target(false))
        assertEquals(start.location, target(true, 1))
        assertNull(target(true, 0))
        history.setEnabled(first.id, false)
        assertEquals(Location(FakeData.bucket), target(true))
        history.clear(first.id)
        history.setEnabled(first.id, true)
        assertEquals(Location(FakeData.bucket), target(true))
    }
}
