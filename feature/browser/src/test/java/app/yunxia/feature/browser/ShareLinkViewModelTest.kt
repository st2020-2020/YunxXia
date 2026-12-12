package app.yunxia.feature.browser

import app.yunxia.core.data.AppException
import app.yunxia.core.data.AppSettings
import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.LinkFormat
import app.yunxia.core.data.ObjectRepository
import app.yunxia.core.data.ShareLink
import app.yunxia.core.data.ShareRequest
import app.yunxia.core.data.UiError
import app.yunxia.core.data.fake.FakeObjectRepository
import app.yunxia.core.data.fake.FakeSettingsRepository
import app.yunxia.core.oss.Acl
import app.yunxia.core.oss.BucketRef
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ShareLinkViewModelTest {
    private val bucket = BucketRef("files", "cn-hangzhou")
    private val settings = FakeSettingsRepository(AppSettings(customDomain = "images.example.com"))

    @Before fun setup() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun signedLinkDoesNotWaitForAclOrRequireIt() = runTest {
        val acl = CompletableDeferred<Acl?>()
        val objects = object : ObjectRepository by FakeObjectRepository() {
            override suspend fun effectiveAcl(bucket: BucketRef, key: String): Acl? = acl.await()
        }
        val vm = ShareLinkViewModel(bucket, "notes/a.md", objects, settings)
        assertTrue(vm.state.value.checkingAcl)
        assertEquals("notes/", vm.state.value.folder)
        assertNotNull(vm.currentLink()?.expiresAtMillis)
        acl.completeExceptionally(IllegalStateException())
        assertFalse(vm.state.value.checkingAcl)
        assertNull(vm.state.value.acl)
        vm.setMode(ShareMode.Public)
        assertEquals(ShareMode.Signed, vm.state.value.mode)
        assertNotNull(vm.currentLink()?.expiresAtMillis)
        assertTrue(vm.state.value.scopeDescription().contains("其他访问方式不受影响"))
    }

    @Test fun privateFilesNeverOfferPublicMode() = runTest {
        val vm = ShareLinkViewModel(bucket, "a.md", FakeObjectRepository(fileAcl = Acl.Private), settings)
        vm.setMode(ShareMode.Public)
        assertFalse(vm.state.value.publicAvailable)
        assertEquals(ShareMode.Signed, vm.state.value.mode)
        assertTrue(vm.state.value.scopeDescription().contains("到期前"))
    }

    @Test fun publicFilesExplainWhyExpirationDoesNotRevokePublicAccess() = runTest {
        val vm = ShareLinkViewModel(bucket, "a.md", FakeObjectRepository(fileAcl = Acl.PublicReadWrite), settings)
        assertTrue(vm.state.value.publicAvailable)
        assertTrue(vm.state.value.scopeDescription().contains("公开地址仍可访问"))
        vm.setExpiry(900, false)
        assertEquals(900L, vm.state.value.expirySeconds)
        vm.setMode(ShareMode.Public)
        assertNull(vm.currentLink()!!.expiresAtMillis)
        assertFalse(vm.currentLink()!!.url.contains("signature"))
        assertTrue(vm.state.value.scopeDescription().contains("没有到期时间"))
        vm.setMode(ShareMode.Signed)
        assertNotNull(vm.currentLink()?.expiresAtMillis)
    }

    @Test fun changingOptionsClearsOldLinksAndCancelsStaleRequests() = runTest {
        val pending = CompletableDeferred<Unit>()
        val requests = mutableListOf<ShareRequest>()
        val fake = FakeObjectRepository(fileAcl = Acl.PublicRead)
        val objects = object : ObjectRepository by fake {
            override suspend fun shareLink(bucket: BucketRef, key: String, request: ShareRequest): ShareLink {
                requests += request
                if (request.format == LinkFormat.Markdown || request.expirySeconds == null) pending.await()
                return fake.shareLink(bucket, key, request)
            }
        }
        val vm = ShareLinkViewModel(bucket, "a.md", objects, settings)
        assertEquals("images.example.com", requests.single().customDomain)
        vm.setUseCustomDomain(false)
        assertNull(requests.last().customDomain)
        vm.setMode(ShareMode.Public)
        assertNull(vm.currentLink())
        vm.setMode(ShareMode.Signed)
        assertNotNull(vm.currentLink())
        vm.setFormat(LinkFormat.Markdown)
        assertNull(vm.currentLink())
        vm.setFormat(LinkFormat.Html)
        pending.complete(Unit)
        assertTrue(vm.currentLink()!!.formatted.startsWith("<a "))
        assertNotNull(vm.currentLink()!!.expiresAtMillis)
    }

    @Test fun changedAclRequiresExplicitSignedRetry() = runTest {
        val fake = FakeObjectRepository(fileAcl = Acl.PublicRead)
        val objects = object : ObjectRepository by fake {
            override suspend fun shareLink(bucket: BucketRef, key: String, request: ShareRequest): ShareLink {
                if (request.expirySeconds == null) throw AppException(UiError(ErrorKind.AccessDenied, "不可公开", "权限已改变"))
                return fake.shareLink(bucket, key, request)
            }
        }
        val vm = ShareLinkViewModel(bucket, "a.md", objects, settings)
        fake.fileAcl = Acl.Private
        vm.setMode(ShareMode.Public)
        assertEquals(Acl.Private, vm.state.value.acl)
        assertEquals(ShareMode.Signed, vm.state.value.mode)
        assertNull(vm.currentLink())
        vm.retry()
        assertNotNull(vm.currentLink()?.expiresAtMillis)
    }

    @Test fun expiredLinkIsNeverCopiedByAnOldTap() = runTest {
        var now = System.currentTimeMillis()
        val vm = ShareLinkViewModel(bucket, "a.md", FakeObjectRepository(), settings) { now }
        now = vm.currentLink()!!.expiresAtMillis!!
        assertNull(vm.currentLink())
    }
}
