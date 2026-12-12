package app.yunxia.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.toRoute

// A folder owns its selected tab. Pushing a detail and popping it must restore the same page,
// and swiping between tabs must never tear down or recreate the directory back stack.
private val NavBackStackEntry.selection
    get() = savedStateHandle.getMutableStateFlow("mainTab", Tab.Storage)

private fun NavBackStackEntry.hasTabs() = destination.hasRoute(BucketsRoute::class) ||
    (destination.hasRoute(BrowserRoute::class) && !toRoute<BrowserRoute>().search)

@Composable
internal fun NavBackStackEntry.selectedTab(): Tab? {
    val tabs = remember(this) { if (hasTabs()) selection else null }
    return tabs?.collectAsState()?.value
}

internal fun NavHostController.switchTab(tab: Tab) {
    val entry = currentBackStackEntry ?: return
    if (entry.hasTabs()) {
        entry.selection.value = tab
    } else if (tab == Tab.Transfers) {
        // Upload completion or a snackbar can open transfers from a standalone search screen.
        val parent = previousBackStackEntry
        if (parent != null && parent.hasTabs()) {
            parent.selection.value = tab
            popBackStack()
        } else {
            getBackStackEntry<BucketsRoute>().selection.value = tab
            popBackStack<BucketsRoute>(inclusive = false)
        }
    }
}

@Composable
internal fun MainPages(
    entry: NavBackStackEntry,
    gesturesEnabled: Boolean,
    onSelect: (Tab) -> Unit,
    secondary: @Composable (Tab) -> Unit,
    storage: @Composable () -> Unit,
) {
    val selected = entry.selectedTab()
    if (selected == null) {
        storage()
        return
    }
    BackHandler(enabled = selected != Tab.Storage) { onSelect(Tab.Storage) }
    TabPager(selected, gesturesEnabled, onSelect) { page ->
        if (page == Tab.Storage) storage() else secondary(page)
    }
}
