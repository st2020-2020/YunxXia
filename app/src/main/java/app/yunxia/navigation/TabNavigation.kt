package app.yunxia.navigation

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.withResumed
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import app.yunxia.core.designsystem.component.GalleryEase

private fun NavDestination?.tab(): Tab? = when {
    this == null -> null
    hasRoute(BucketsRoute::class) || hasRoute(BrowserRoute::class) -> Tab.Storage
    hasRoute(TransfersRoute::class) -> Tab.Transfers
    hasRoute(SettingsRoute::class) -> Tab.Settings
    else -> null
}

internal data class TabNavigation(val selected: Tab?, val select: (Tab) -> Unit)
private data class PendingTab(val source: NavBackStackEntry, val target: Tab)

/** Move the lens immediately, but never pop a back stack that NavHost is still restoring. */
@Composable
internal fun rememberTabNavigation(nav: NavHostController, entry: NavBackStackEntry?): TabNavigation {
    var pending by remember(nav) { mutableStateOf<PendingTab?>(null) }
    val request = pending
    if (request != null) {
        LaunchedEffect(entry, request) {
            if (nav.currentBackStackEntry === request.source) {
                request.source.lifecycle.withResumed {
                    if (pending == request && nav.currentBackStackEntry === request.source) nav.switchTab(request.target)
                }
            }
            if (pending == request) pending = null
        }
    }
    val selected = request?.takeIf { it.source === entry }?.target ?: entry?.destination.tab()
    return TabNavigation(selected) { tab ->
        // Read the live entry even when two taps arrive before the next composition.
        val current = nav.currentBackStackEntry
        pending = when {
            current == null || current.destination.tab() == tab -> null
            current.lifecycle.currentState == Lifecycle.State.RESUMED -> {
                nav.switchTab(tab)
                null
            }
            else -> PendingTab(current, tab)
        }
    }
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabDirection(): SlideDirection? {
    val from = initialState.destination.tab() ?: return null
    val to = targetState.destination.tab() ?: return null
    return when {
        to > from -> SlideDirection.Start
        to < from -> SlideDirection.End
        else -> null
    }
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabEnter(durationMillis: Int) =
    tabDirection()?.let { direction ->
        slideIntoContainer(direction, tween(durationMillis, easing = GalleryEase)) { it / 50 }
    }

// Keep pages opaque. A short entrance follows the tab order without crossfading text.
// Returning null keeps the graph's transitions for drill-down and detail screens.
internal inline fun <reified T : Any> NavGraphBuilder.tabScreen(
    noinline content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) {
    composable<T>(
        enterTransition = { tabEnter(135) },
        // On pop the destination starts underneath the outgoing page.
        popEnterTransition = { tabEnter(50) },
        exitTransition = { if (tabDirection() != null) ExitTransition.None else null },
        content = content,
    )
}

internal fun NavHostController.switchTab(tab: Tab) {
    val current = currentDestination
    if (current.tab() == tab) return
    val route = tab.route
    // A "view location" action may have placed a directory above this tab. Do not save and
    // immediately restore that directory when the user explicitly asks for its parent tab.
    if (current?.hasRoute(BrowserRoute::class) == true && popBackStack(route, inclusive = false)) return
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
