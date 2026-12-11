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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AddAccountUiState(
    val form: AccountForm = AccountForm(),
    val editing: Boolean = false,
    val showErrors: Boolean = false,
    val secretVisible: Boolean = false,
    val testing: Boolean = false,
    val testResult: ConnectionTestResult? = null,
    /** Fingerprint of the form that produced [testResult]. */
    val testedForm: AccountForm? = null,
    val saving: Boolean = false,
    val saveError: UiError? = null,
    val saved: Boolean = false,
) {
    val errors: FormErrors get() = validate(form, editing)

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

    private fun initialState(initialType: CredentialType): AddAccountUiState {
        val account = editing ?: return AddAccountUiState(form = AccountForm(type = initialType), editing = editAccountId != null)
        val first = account.manualBuckets?.firstOrNull()
        return AddAccountUiState(
            editing = true,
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
        _state.update { s ->
            val next = transform(s.form)
            val stale = next.fingerprint() != s.form.fingerprint()
            s.copy(
                form = next,
                testResult = if (stale) null else s.testResult,
                testedForm = if (stale) null else s.testedForm,
                saveError = if (stale) null else s.saveError,
            )
        }
    }

    fun setType(type: CredentialType) = edit { it.copy(type = type) }
    fun switchToManualBucket() = edit { it.copy(manualOnly = true) }
    fun toggleSecretVisible() = _state.update { it.copy(secretVisible = !it.secretVisible) }

    fun testConnection() {
        val s = _state.value
        if (s.testing || s.saving) return
        if (!s.errors.isEmpty) {
            _state.update { it.copy(showErrors = true) }
            return
        }
        val form = s.form
        val input = buildInput(form, now(), extraBuckets, editing?.stsExpiresAtMillis)
        job?.cancel()
        _state.update { it.copy(testing = true, testResult = null, testedForm = null, saveError = null) }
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
            _state.update { it.copy(testing = false, testResult = result, testedForm = form.fingerprint()) }
        }
    }

    fun save() {
        val s = _state.value
        if (!s.canSave) {
            if (!s.errors.isEmpty) _state.update { it.copy(showErrors = true) }
            return
        }
        val input = buildInput(s.form, now(), extraBuckets, editing?.stsExpiresAtMillis)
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
