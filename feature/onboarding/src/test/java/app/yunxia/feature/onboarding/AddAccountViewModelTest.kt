package app.yunxia.feature.onboarding

import app.yunxia.core.data.Account
import app.yunxia.core.data.AccountInput
import app.yunxia.core.data.AccountRepository
import app.yunxia.core.data.ConnectionTestResult
import app.yunxia.core.data.CredentialType
import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.UiError
import app.yunxia.core.oss.BucketRef
import app.yunxia.core.oss.EndpointMode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
class AddAccountViewModelTest {
    private class FakeAccounts(var result: ConnectionTestResult) : AccountRepository {
        override val accounts: MutableStateFlow<List<Account>> = MutableStateFlow(emptyList())
        override val current: StateFlow<Account?> = MutableStateFlow(null)
        val added = mutableListOf<AccountInput>()
        var tests = 0
        val editTests = mutableListOf<String>()
        var pending: CompletableDeferred<ConnectionTestResult>? = null
        override suspend fun testConnection(input: AccountInput): ConnectionTestResult {
            tests++
            return pending?.await() ?: result
        }
        override suspend fun testConnection(id: String, input: AccountInput): ConnectionTestResult {
            editTests += id
            return testConnection(input)
        }
        override suspend fun add(input: AccountInput): Account {
            added += input
            return Account("1", input.name, CredentialType.AccessKey, "LTAI••", null, EndpointMode.Public, null, 0, 0)
        }
        override suspend fun update(id: String, input: AccountInput) = add(input)
        override suspend fun remove(id: String) = Unit
        override suspend fun switchTo(id: String) = Unit
    }

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun vm(repo: FakeAccounts) = AddAccountViewModel(repo, CredentialType.AccessKey, null, now = { 0L })

    @Test fun cannotSaveBeforeTest() = runTest {
        val m = vm(FakeAccounts(ConnectionTestResult(true)))
        m.edit { it.copy(manualOnly = false, accessKeyId = "LTAI1", accessKeySecret = "s") }
        assertFalse(m.state.value.canSave)
    }

    @Test fun invalidFormShowsErrorsAndSkipsTest() = runTest {
        val repo = FakeAccounts(ConnectionTestResult(true))
        val m = vm(repo)
        m.testConnection()
        assertEquals(0, repo.tests)
        assertEquals("请填写 AccessKey ID", m.state.value.visibleErrors.accessKeyId)
    }

    @Test fun successfulTestEnablesSaveUntilInputsChange() = runTest {
        val repo = FakeAccounts(ConnectionTestResult(true, bucketCount = 2))
        val m = vm(repo)
        m.edit { it.copy(manualOnly = false, accessKeyId = "LTAI1", accessKeySecret = "s") }
        m.testConnection()
        assertTrue(m.state.value.canSave)
        m.edit { it.copy(name = "just a name") }
        assertTrue(m.state.value.canSave)
        m.edit { it.copy(accessKeySecret = "changed") }
        assertFalse(m.state.value.canSave)
    }

    @Test fun failedTestKeepsSaveDisabled() = runTest {
        val m = vm(FakeAccounts(ConnectionTestResult(false)))
        m.edit { it.copy(manualOnly = false, accessKeyId = "LTAI1", accessKeySecret = "s") }
        m.testConnection()
        assertFalse(m.state.value.canSave)
    }

    @Test fun saveAddsAccountAndMarksSaved() = runTest {
        val repo = FakeAccounts(ConnectionTestResult(true))
        val m = vm(repo)
        m.edit { it.copy(name = "博客", manualOnly = false, accessKeyId = "LTAI1", accessKeySecret = "s") }
        m.testConnection()
        m.save()
        assertEquals(1, repo.added.size)
        assertTrue(m.state.value.saved)
    }

    @Test fun editTestsWithStoredSecretsWhenFieldsBlank() = runTest {
        val repo = FakeAccounts(ConnectionTestResult(true))
        repo.accounts.value = listOf(
            Account("acc", "博客", CredentialType.AccessKey, "LTAI••", null, EndpointMode.Public, null, 0, 0),
        )
        val m = AddAccountViewModel(repo, CredentialType.AccessKey, "acc", now = { 0L })
        m.testConnection()
        assertEquals(listOf("acc"), repo.editTests)
        assertTrue(m.state.value.canSave)
    }

    @Test fun listBucketsDeniedOffersSwitchToManualBucket() = runTest {
        val repo = FakeAccounts(
            ConnectionTestResult(
                ok = false,
                error = UiError(
                    kind = ErrorKind.AccessDenied,
                    title = "没有列出 Bucket 的权限",
                    message = "当前 AccessKey 所属的 RAM 账号缺少 oss:ListBuckets 权限。",
                    suggestedPolicy = """{"Action":["oss:ListBuckets"]}""",
                ),
            ),
        )
        val m = vm(repo)
        m.edit { it.copy(manualOnly = false, accessKeyId = "LTAI1", accessKeySecret = "s") }
        m.testConnection()
        assertTrue(m.state.value.canSwitchToManualBucket)

        m.switchToManualBucket()
        assertTrue(m.state.value.form.manualOnly)
        assertEquals("", m.state.value.form.bucketRegion)
        assertFalse(m.state.value.canSwitchToManualBucket)
        assertEquals(null, m.state.value.testResult)
    }

    @Test fun nonListBucketsErrorDoesNotOfferManualSwitch() = runTest {
        val repo = FakeAccounts(
            ConnectionTestResult(
                ok = false,
                error = UiError(
                    kind = ErrorKind.InvalidCredentials,
                    title = "AccessKey 无效",
                    message = "请核对后重新输入。",
                ),
            ),
        )
        val m = vm(repo)
        m.edit { it.copy(manualOnly = false, accessKeyId = "LTAI1", accessKeySecret = "s") }
        m.testConnection()
        assertFalse(m.state.value.canSwitchToManualBucket)
    }

    @Test fun startsWithSpecificSpaceAndSavesTheVerifiedRegion() = runTest {
        val bucket = BucketRef("studio-vault", "cn-shanghai")
        val repo = FakeAccounts(ConnectionTestResult(true, bucketCount = 1, canReadObjects = true, testedBucket = bucket))
        val m = vm(repo)
        assertTrue(m.state.value.form.manualOnly)
        m.edit { it.copy(accessKeyId = "demo-id", accessKeySecret = "demo-secret", bucketName = bucket.name) }
        assertEquals("测试连接", m.state.value.primaryAction)
        m.testConnection()
        assertEquals("保存并进入", m.state.value.primaryAction)
        assertTrue(m.state.value.connectionNotice()!!.description.contains("上海"))
        assertTrue(m.state.value.connectionNotice()!!.confirmed)
        m.save()
        assertEquals(listOf(bucket), repo.added.single().manualBuckets)
    }

    @Test fun editingDuringAConnectionTestDiscardsItsResult() = runTest {
        val pending = CompletableDeferred<ConnectionTestResult>()
        val repo = FakeAccounts(ConnectionTestResult(true)).also { it.pending = pending }
        val m = vm(repo)
        m.edit { it.copy(accessKeyId = "demo-id", accessKeySecret = "demo-secret", bucketName = "my-first") }
        m.testConnection()
        assertTrue(m.state.value.testing)
        m.edit { it.copy(bucketName = "my-second") }
        pending.complete(ConnectionTestResult(true, canReadObjects = true))
        assertFalse(m.state.value.testing)
        assertFalse(m.state.value.canSave)
        assertEquals(null, m.state.value.testResult)
        assertEquals("my-second", m.state.value.form.bucketName)
        assertEquals("demo-secret", m.state.value.form.accessKeySecret)
    }

    @Test fun switchesScopeWithoutLosingEitherCredentialsOrBucket() = runTest {
        val repo = FakeAccounts(
            ConnectionTestResult(false, error = UiError(ErrorKind.AccessDenied, "无权限", "oss:ListBuckets")),
        )
        val m = vm(repo)
        m.edit { it.copy(name = "博客", accessKeyId = "demo-id", accessKeySecret = "demo-secret", bucketName = "studio-vault") }
        val original = m.state.value.form
        m.edit { it.copy(manualOnly = false) }
        m.testConnection()
        assertEquals("改为指定空间", m.state.value.primaryAction)
        m.switchToManualBucket()
        assertEquals(original, m.state.value.form)
        assertFalse(m.state.value.credentialSummary.contains("demo-id"))
        assertFalse(m.state.value.toString().contains("demo-secret"))
    }

    @Test fun correctsRegionAndDistinguishesUnauthorisedFileLists() = runTest {
        val repo = FakeAccounts(
            ConnectionTestResult(
                false, regionHint = "cn-shanghai", error = UiError(ErrorKind.Unknown, "错误地域", "选择其他地域"),
            ),
        )
        val m = vm(repo)
        m.edit { it.copy(accessKeyId = "demo-id", accessKeySecret = "demo-secret", bucketName = "studio", bucketRegion = "cn-beijing") }
        m.testConnection()
        assertEquals("自动检测并重试", m.state.value.primaryAction)
        assertTrue(m.state.value.connectionNotice()!!.description.contains("上海"))
        m.edit { it.copy(bucketRegion = "") }
        repo.result = ConnectionTestResult(
            true, bucketCount = 1, canReadObjects = false, testedBucket = BucketRef("studio", "cn-shanghai"),
            listError = UiError(ErrorKind.AccessDenied, "无权限", "oss:ListObjects", suggestedPolicy = "policy"),
        )
        m.testConnection()
        val notice = m.state.value.connectionNotice()!!
        assertFalse(notice.confirmed)
        assertTrue(notice.description.contains("无法列出"))
        assertEquals("policy", notice.error?.suggestedPolicy)
        assertTrue(m.state.value.canSave) // Upload-only accounts are supported.
    }

    @Test fun autoDiscoveryOnlyClaimsListAccessForTestedSpace() = runTest {
        val result = ConnectionTestResult(
            true, bucketCount = 4, canListBuckets = true, canReadObjects = true, testedBucket = BucketRef("one", "cn-shanghai"),
        )
        val notice = AddAccountUiState(testResult = result).connectionNotice()!!
        assertEquals("找到 4 个空间", notice.title)
        assertTrue(notice.description.contains("「one」"))
        val empty = AddAccountUiState(testResult = ConnectionTestResult(true, canListBuckets = true)).connectionNotice()!!
        assertFalse(empty.confirmed)
        assertEquals("未发现空间", empty.title)
    }

    @Test fun networkAndExpiredCredentialActionsAreRecoverable() = runTest {
        val repo = FakeAccounts(ConnectionTestResult(false, error = UiError(ErrorKind.Network, "断网", "断网")))
        val m = vm(repo)
        m.edit { it.copy(accessKeyId = "demo-id", accessKeySecret = "demo-secret", bucketName = "studio") }
        m.testConnection()
        assertEquals("重新测试", m.state.value.primaryAction)
        repo.result = ConnectionTestResult(false, error = UiError(ErrorKind.CredentialsExpired, "到期", "更新"))
        m.testConnection()
        assertEquals("更新访问凭证", m.state.value.primaryAction)
        assertEquals("studio", m.state.value.form.bucketName)
        assertFalse(m.state.value.canSave)
    }

    @Test fun editSwitchingCredentialKindRequiresNewCredentials() = runTest {
        val repo = FakeAccounts(ConnectionTestResult(true))
        repo.accounts.value = listOf(
            Account("acc", "博客", CredentialType.AccessKey, "DE••", null, EndpointMode.Public, null, 0, 0),
        )
        val m = AddAccountViewModel(repo, CredentialType.AccessKey, "acc")
        assertEquals("DE••", m.state.value.maskedId)
        assertTrue(m.state.value.canKeepCredentials)
        m.setType(CredentialType.Sts)
        assertFalse(m.state.value.canKeepCredentials)
        assertFalse(m.state.value.errors.credentialsValid)
        m.testConnection()
        assertEquals(0, repo.tests)
    }
}
