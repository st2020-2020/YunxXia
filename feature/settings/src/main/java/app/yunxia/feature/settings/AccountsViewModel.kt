package app.yunxia.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.yunxia.core.data.Account
import app.yunxia.core.data.AccountRepository
import app.yunxia.core.data.AppException
import app.yunxia.core.data.UiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AccountsUiState(
    val accounts: List<Account> = emptyList(),
    val currentId: String? = null,
    val error: UiError? = null,
)

class AccountsViewModel(private val repo: AccountRepository) : ViewModel() {
    private val error = MutableStateFlow<UiError?>(null)

    val state: StateFlow<AccountsUiState> = combine(repo.accounts, repo.current, error) { all, cur, err ->
        AccountsUiState(all, cur?.id, err)
    }.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000),
        AccountsUiState(repo.accounts.value, repo.current.value?.id),
    )

    fun switchTo(id: String) = run { repo.switchTo(id) }
    fun remove(id: String) = run { repo.remove(id) }
    fun dismissError() { error.value = null }

    private fun run(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: AppException) {
                error.value = e.error
            }
        }
    }
}
