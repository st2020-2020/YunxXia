package app.yunxia.feature.browser

import app.yunxia.core.data.FileItem
import app.yunxia.core.data.FileKind
import app.yunxia.core.data.Location
import app.yunxia.core.data.ObjectRepository
import app.yunxia.core.data.RenameResult
import app.yunxia.core.data.fake.FakeBucketRepository
import app.yunxia.core.data.fake.FakeObjectRepository
import app.yunxia.core.data.fake.FakeSettingsRepository
import app.yunxia.core.data.fake.FakeTransferRepository
import app.yunxia.core.oss.BucketRef
import app.yunxia.core.oss.StorageClass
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
class RenameFeedbackTest {
    private val bucket = BucketRef("photos", "cn-shanghai")
    private val location = Location(bucket, "photos/")
    private val file = FileItem.File(
        "a.mp4", bucket, "photos/a.mp4", 2_000_000_000, null, null, StorageClass.Standard, FileKind.Video,
    )

    @Before fun setup() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun browser(objects: ObjectRepository) = BrowserViewModel(
        location, objects, FakeTransferRepository(emptyList()), FakeSettingsRepository(), FakeBucketRepository(),
    )

    @Test fun queuedFileAndFolderNeverAnnouncePrematureCompletion() = runTest {
        val requested = mutableListOf<String>()
        val objects = object : ObjectRepository by FakeObjectRepository() {
            override suspend fun rename(bucket: BucketRef, key: String, newName: String): RenameResult {
                requested += key
                return RenameResult("photos/$newName", "queued")
            }
        }
        val vm = browser(objects)
        for (item in listOf(file, FileItem.Folder("album", location.child("album")))) {
            vm.rename(item, "revised")
            val message = vm.effects.first() as BrowserEffect.Message
            assertTrue(message.viewTransfers)
            assertTrue(message.text.contains("重命名队列"))
            assertFalse(message.text.contains("已重命名为"))
        }
        assertEquals(listOf("photos/a.mp4", "photos/album/"), requested)
    }

    @Test fun synchronousResultAnnouncesTheFinalName() = runTest {
        val vm = browser(FakeObjectRepository())
        vm.rename(file, "b.mp4")
        assertEquals(BrowserEffect.Message("已重命名为「b.mp4」"), vm.effects.first())
    }
}
