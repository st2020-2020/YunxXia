package app.yunxia.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.yunxia.core.data.LocalDataGraph

data class SettingsShortcuts(
    val space: String? = null,
    val historyEnabled: Boolean = true,
    val onSpace: () -> Unit = {},
    val onSearch: () -> Unit = {},
    val onManageHistory: () -> Unit = {},
    val onUpload: () -> Unit = {},
    val onTransfers: () -> Unit = {},
    val onShare: () -> Unit = {},
    val updateHint: String? = null,
    val onAppUpdate: () -> Unit = {},
)

/** Settings tab. */
@Composable
fun SettingsScreen(
    onManageAccounts: () -> Unit,
    shortcuts: SettingsShortcuts,
) {
    val graph = LocalDataGraph.current
    val vm = viewModel { SettingsViewModel(graph.settings, graph.accounts) }
    val state by vm.state.collectAsStateWithLifecycle()
    val id = state.currentAccount?.id ?: return
    val history by remember(id) { graph.history.observe(id) }.collectAsStateWithLifecycle()
    SettingsRoute(state, onManageAccounts, vm::update, shortcuts.copy(historyEnabled = history.enabled))
}

/** List of accounts: switch, edit, remove, add. */
@Composable
fun AccountsScreen(
    onBack: () -> Unit,
    onAddAccount: () -> Unit,
    onEditAccount: (accountId: String) -> Unit,
) {
    val graph = LocalDataGraph.current
    val vm = viewModel { AccountsViewModel(graph.accounts) }
    val state by vm.state.collectAsStateWithLifecycle()
    AccountsContent(
        state = state,
        onBack = onBack,
        onAddAccount = onAddAccount,
        onEditAccount = onEditAccount,
        onSwitch = vm::switchTo,
        onRemove = vm::remove,
        onDismissError = vm::dismissError,
    )
}
