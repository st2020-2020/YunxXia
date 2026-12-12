package app.yunxia.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.yunxia.core.data.Account
import app.yunxia.core.data.AccountRepository
import app.yunxia.core.data.AppException
import app.yunxia.core.data.ConnectionTestResult
import app.yunxia.core.data.CredentialType
import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.UiError
import app.yunxia.core.oss.BucketRef
import app.yunxia.core.oss.EndpointMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AddAccountUiState(
    val form: AccountForm = AccountForm(),
    val editing: Boolean = false,
    val storedType: CredentialType? = null,
    val maskedId: String? = null,
    val showErrors: Boolean = false,
    val testing: Boolean = false,
    val testResult: ConnectionTestResult? = null,
    /** Fingerprint of the form that produced [testResult]. */
    val testedForm: AccountForm? = null,
    val saving: Boolean = false,
    val saveError: UiError? = null,
    val saved: Boolean = false,
) {
    val errors: FormErrors get() = validate(form, editing, storedType)
    val canKeepCredentials: Boolean get() = editing && storedType == form.type
    val credentialSummary: String
        get() {
            val kind = if (form.type == CredentialType.Sts) "STS" else "AccessKey"
            val label = when {
                !errors.credentialsValid -> "待填写"
                form.name.isNotBlank() -> form.name.trim()
                canKeepCredentials && form.accessKeyId.isBlank() -> "已保存"
                else -> "已填写"
            }
            return "$label · $kind"
        }

    val canDetectRegion: Boolean
        get() = form.manualOnly && form.bucketRegion.isNotEmpty() && !testResult?.regionHint.isNullOrBlank()

    val needsCredentialUpdate: Boolean
        get() = testResult?.error?.kind in setOf(ErrorKind.CredentialsExpired, ErrorKind.InvalidCredentials)

    val primaryAction: String
        get() = when {
            saving -> "保存中…"
            testing -> "正在测试…"
            canSave -> "保存并进入"
            canSwitchToManualBucket -> "改为指定空间"
            canDetectRegion -> "自动检测并重试"
            needsCredentialUpdate -> "更新访问凭证"
            testResult != null -> "重新测试"
            else -> "测试连接"
        }

    /** Errors to display: nothing until the user has tried to test or save. */
    val visibleErrors: FormErrors get() = if (showErrors) errors else FormErrors()

    /** 保存并进入 is enabled only after a successful test of exactly the current inputs. */
    val canSave: Boolean
        get() = !testing && !saving && !saved && errors.isEmpty &&
            testResult?.ok == true && testedForm == form.fingerprint()

    /** True when the test failed because the RAM account lacks oss:ListBuckets and manual mode is off. */
    val canSwitchToManualBucket: Boolean
        get() = !form.manualOnly && testResult?.ok == false && testResult.error?.let { err ->
            err.kind == ErrorKind.AccessDenied &&
                (err.suggestedPolicy?.contains("oss:ListBuckets") == true || err.message.contains("oss:ListBuckets"))
        } == true
}

class AddAccountViewModel(
    private val accounts: AccountRepository,
    initialType: CredentialType,
    private val editAccountId: String?,
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val editing: Account? = editAccountId?.let { id -> accounts.accounts.value.firstOrNull { it.id == id } }
    private val extraBuckets: List<BucketRef> = editing?.manualBuckets?.drop(1).orEmpty()

    private val _state = MutableStateFlow(initialState(initialType))
    val state: StateFlow<AddAccountUiState> = _state.asStateFlow()

    private var job: Job? = null
    private var testedAtMillis = 0L

    private fun initialState(initialType: CredentialType): AddAccountUiState {
        val account = editing ?: return AddAccountUiState(form = AccountForm(type = initialType, manualOnly = true), editing = editAccountId != null)
        val first = account.manualBuckets?.firstOrNull()
        return AddAccountUiState(
            editing = true,
            storedType = account.type,
            maskedId = account.accessKeyIdMasked,
            form = AccountForm(
                type = account.type,
                name = account.name,
                manualOnly = account.manualBuckets != null,
                bucketName = first?.name.orEmpty(),
                bucketRegion = first?.region.orEmpty(),
                accelerate = account.endpointMode == EndpointMode.Accelerate,
            ),
        )
    }

    /** Applies [transform] to the form; any change invalidates the previous test result. */
    fun edit(transform: (AccountForm) -> AccountForm) {
        val previous = state.value
        if (previous.saving || previous.saved) return
        val next = transform(previous.form)
        val stale = next.fingerprint() != previous.form.fingerprint()
        if (stale) job?.cancel()
        _state.update { s ->
            s.copy(
                form = next,
                testing = !stale && s.testing,
                testResult = if (stale) null else s.testResult,
                testedForm = if (stale) null else s.testedForm,
                saveError = null,
            )
        }
    }

    fun setType(type: CredentialType) = edit { it.copy(type = type) }
    fun switchToManualBucket() = edit { it.copy(manualOnly = true) }

    fun testConnection() {
        val s = _state.value
        if (s.testing || s.saving) return
        if (!s.errors.isEmpty) {
            _state.update { it.copy(showErrors = true) }
            return
        }
        val form = s.form
        testedAtMillis = now()
        val input = buildInput(form, testedAtMillis, extraBuckets, editing?.stsExpiresAtMillis)
        job?.cancel()
        _state.update { it.copy(showErrors = false, testing = true, testResult = null, testedForm = null, saveError = null) }
        job = viewModelScope.launch {
            val result = try {
                // Editing: blank secrets mean "keep the stored value", so test with the stored ones.
                if (editAccountId != null) accounts.testConnection(editAccountId, input) else accounts.testConnection(input)
            } catch (e: CancellationException) {
                throw e
            } catch (e: AppException) {
                ConnectionTestResult(ok = false, error = e.error)
            } catch (e: Exception) {
                ConnectionTestResult(ok = false, error = unknownError())
            }
            ensureActive()
            _state.update { it.copy(testing = false, testResult = result, testedForm = form.fingerprint()) }
        }
    }

    fun save() {
        val s = _state.value
        if (!s.canSave) {
            if (!s.errors.isEmpty) _state.update { it.copy(showErrors = true) }
            return
        }
        val tested = s.testResult?.testedBucket
        val resolved = if (s.form.manualOnly && tested?.name == s.form.bucketName.trim()) {
            s.form.copy(bucketRegion = tested.region)
        } else s.form
        val input = buildInput(resolved, testedAtMillis, extraBuckets, editing?.stsExpiresAtMillis)
        _state.update { it.copy(saving = true, saveError = null) }
        job = viewModelScope.launch {
            try {
                if (editAccountId != null) accounts.update(editAccountId, input) else accounts.add(input)
                _state.update { it.copy(saving = false, saved = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: AppException) {
                _state.update { it.copy(saving = false, saveError = e.error) }
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, saveError = unknownError()) }
            }
        }
    }

    private fun unknownError() = UiError(
        kind = ErrorKind.Unknown,
        title = "出了点问题",
        message = "操作没有完成，请稍后重试。",
        retryable = true,
    )
}
