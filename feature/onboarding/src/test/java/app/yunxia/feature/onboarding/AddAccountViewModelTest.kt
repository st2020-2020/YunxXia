package app.yunxia.feature.onboarding

import app.yunxia.core.data.Account
import app.yunxia.core.data.AccountInput
import app.yunxia.core.data.AccountRepository
import app.yunxia.core.data.ConnectionTestResult
import app.yunxia.core.data.CredentialType
import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.UiError
import app.yunxia.core.oss.EndpointMode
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
        override suspend fun testConnection(input: AccountInput): ConnectionTestResult { tests++; return result }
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
        m.edit { it.copy(accessKeyId = "LTAI1", accessKeySecret = "s") }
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
        m.edit { it.copy(accessKeyId = "LTAI1", accessKeySecret = "s") }
        m.testConnection()
        assertTrue(m.state.value.canSave)
        m.edit { it.copy(name = "just a name") }
        assertTrue(m.state.value.canSave)
        m.edit { it.copy(accessKeySecret = "changed") }
        assertFalse(m.state.value.canSave)
    }

    @Test fun failedTestKeepsSaveDisabled() = runTest {
        val m = vm(FakeAccounts(ConnectionTestResult(false)))
        m.edit { it.copy(accessKeyId = "LTAI1", accessKeySecret = "s") }
        m.testConnection()
        assertFalse(m.state.value.canSave)
    }

    @Test fun saveAddsAccountAndMarksSaved() = runTest {
        val repo = FakeAccounts(ConnectionTestResult(true))
        val m = vm(repo)
        m.edit { it.copy(name = "博客", accessKeyId = "LTAI1", accessKeySecret = "s") }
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
        m.edit { it.copy(accessKeyId = "LTAI1", accessKeySecret = "s") }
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
        m.edit { it.copy(accessKeyId = "LTAI1", accessKeySecret = "s") }
        m.testConnection()
        assertFalse(m.state.value.canSwitchToManualBucket)
    }
}
