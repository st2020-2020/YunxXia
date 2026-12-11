package app.yunxia.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.yunxia.core.data.Account
import app.yunxia.core.data.AccountRepository
import app.yunxia.core.data.AppSettings
import app.yunxia.core.data.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val accountCount: Int = 0,
    val currentAccount: Account? = null,
)

class SettingsViewModel(
    private val settings: SettingsRepository,
    accounts: AccountRepository,
) : ViewModel() {

    val state: StateFlow<SettingsUiState> = combine(settings.settings, accounts.accounts, accounts.current) { s, all, cur ->
        SettingsUiState(settings = s, accountCount = all.size, currentAccount = cur)
    }.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000),
        SettingsUiState(settings.settings.value, accounts.accounts.value.size, accounts.current.value),
    )

    fun update(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { settings.update(transform) }
    }
}
