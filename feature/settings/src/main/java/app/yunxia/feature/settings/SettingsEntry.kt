package app.yunxia.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.yunxia.core.data.LocalDataGraph

/** Settings tab. */
@Composable
fun SettingsScreen(
    onManageAccounts: () -> Unit,
) {
    val graph = LocalDataGraph.current
    val vm = viewModel { SettingsViewModel(graph.settings, graph.accounts) }
    val state by vm.state.collectAsStateWithLifecycle()
    SettingsRoute(state, onManageAccounts, vm::update)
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
