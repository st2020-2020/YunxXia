package app.yunxia.navigation

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.yunxia.core.data.CredentialType
import app.yunxia.core.data.LocalDataGraph
import app.yunxia.core.data.Location
import app.yunxia.core.data.TransferStatus
import app.yunxia.core.data.UploadItem
import app.yunxia.core.designsystem.LocalAppChrome
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.oss.BucketRef
import app.yunxia.feature.browser.BrowserScreen
import app.yunxia.feature.browser.BucketsScreen
import app.yunxia.feature.browser.FolderPickerDialog
import app.yunxia.feature.browser.LocalOpenTransfers
import app.yunxia.feature.browser.ShareLinkScreen
import app.yunxia.feature.onboarding.AddAccountScreen
import app.yunxia.feature.onboarding.WelcomeScreen
import app.yunxia.feature.preview.PreviewScreen
import app.yunxia.feature.settings.AccountsScreen
import app.yunxia.feature.settings.SettingsScreen
import app.yunxia.feature.transfer.TransfersScreen
import app.yunxia.feature.upload.UploadSheet

internal data class Tab(val route: Any, val label: String, val icon: ImageVector)

@Composable
fun YunxiaRoot(
    sharedItems: List<UploadItem>,
    onSharedItemsConsumed: () -> Unit,
) {
    val graph = LocalDataGraph.current
    val chrome = LocalAppChrome.current
    val nav = rememberNavController()
    val startDestination: Any = remember {
        if (graph.accounts.current.value != null) BucketsRoute else WelcomeRoute
    }
    val backStack by nav.currentBackStackEntryAsState()
    val destination = backStack?.destination
    val settings by graph.settings.settings.collectAsStateWithLifecycle()
    val tasks by graph.transfers.tasks.collectAsStateWithLifecycle(initialValue = emptyList())
    val activeTransfers = tasks.count { it.status == TransferStatus.Running || it.status == TransferStatus.Queued }
    val failedTransfers = tasks.count { it.status == TransferStatus.Failed }

    // Upload sheet + folder picker are overlays above whatever screen is showing.
    var uploadTarget by remember { mutableStateOf<Location?>(null) }
    var uploadItems by remember { mutableStateOf<List<UploadItem>>(emptyList()) }
    var pickingUploadTarget by remember { mutableStateOf(false) }

    val hasAccount = graph.accounts.current.collectAsStateWithLifecycle().value != null
    RuntimePermissionsEffect(enabled = hasAccount)

    // Last account removed: back to the welcome screen (unless already adding one).
    LaunchedEffect(hasAccount) {
        if (hasAccount) return@LaunchedEffect
        val d = nav.currentDestination ?: return@LaunchedEffect
        if (!d.hasRoute(WelcomeRoute::class) && !d.hasRoute(AddAccountRoute::class)) {
            uploadTarget = null
            pickingUploadTarget = false
            nav.navigate(WelcomeRoute) { popUpTo(0) { inclusive = true } }
        }
    }

    // Shared files wait until an account exists (e.g. shared before the first account was added).
    LaunchedEffect(sharedItems, hasAccount) {
        if (sharedItems.isNotEmpty() && hasAccount) {
            uploadItems = sharedItems
            val last = settings.lastUploadLocation
            if (last != null) uploadTarget = last else pickingUploadTarget = true
            onSharedItemsConsumed()
        }
    }

    val tabs = listOf(
        Tab(BucketsRoute, "存储", YunxiaIcons.Bucket),
        Tab(TransfersRoute, "传输", YunxiaIcons.Transfer),
        Tab(SettingsRoute, "设置", YunxiaIcons.Settings),
    )
    val showTabs = destination.isTabScreen() && !chrome.bottomBarHidden && WindowInsets.ime.getBottom(LocalDensity.current) == 0
    val config = LocalConfiguration.current
    val rail = config.screenWidthDp > config.screenHeightDp && config.screenHeightDp < 540
    val selected = tabs.indexOfFirst { destination.isInTab(it.route) }
    val count = if (failedTransfers > 0) failedTransfers else activeTransfers

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (showTabs && !rail) {
                GalleryNavigation(tabs, selected, count) { nav.switchTab(it.route) }
            }
        },
    ) { padding ->
        Row(Modifier.padding(padding).consumeWindowInsets(padding)
            .then(if (showTabs && rail) Modifier.navigationBarsPadding() else Modifier).imePadding()) {
          if (showTabs && rail) GalleryRail(tabs, selected, count) { nav.switchTab(it.route) }
          CompositionLocalProvider(LocalOpenTransfers provides { nav.switchTab(TransfersRoute) }) {
            NavHost(navController = nav, startDestination = startDestination, modifier = Modifier.weight(1f)) {
                composable<WelcomeRoute> {
                    WelcomeScreen(onAddAccount = { type ->
                        nav.navigate(AddAccountRoute(sts = type == CredentialType.Sts))
                    })
                }
                composable<AddAccountRoute> { entry ->
                    val route = entry.toRoute<AddAccountRoute>()
                    AddAccountScreen(
                        initialType = if (route.sts) CredentialType.Sts else CredentialType.AccessKey,
                        editAccountId = route.editId,
                        onBack = { nav.popBackStack() },
                        onSaved = {
                            if (route.editId != null) {
                                nav.popBackStack()
                            } else {
                                nav.navigate(BucketsRoute) { popUpTo(0) { inclusive = true } }
                            }
                        },
                    )
                }
                composable<BucketsRoute> {
                    BucketsScreen(
                        onOpenLocation = { nav.navigate(it.toRoute()) },
                        onOpenPreview = { b, k -> nav.navigate(PreviewRoute(b.name, b.region, k)) },
                        onShareLink = { b, k -> nav.navigate(ShareLinkRoute(b.name, b.region, k)) },
                        onUpload = { uploadItems = emptyList(); uploadTarget = it },
                        onAddAccount = { nav.navigate(AddAccountRoute()) },
                        onManageAccounts = { nav.navigate(AccountsRoute) },
                    )
                }
                composable<BrowserRoute> { entry ->
                    val route = entry.toRoute<BrowserRoute>()
                    BrowserScreen(
                        location = route.location,
                        onNavigate = { target -> nav.navigateToFolder(target) },
                        onBack = { nav.popBackStack() },
                        onOpenPreview = { bucket, key -> nav.navigate(PreviewRoute(bucket.name, bucket.region, key)) },
                        onShareLink = { bucket, key -> nav.navigate(ShareLinkRoute(bucket.name, bucket.region, key)) },
                        onUpload = { target -> uploadItems = emptyList(); uploadTarget = target },
                    )
                }
                composable<PreviewRoute> { entry ->
                    val route = entry.toRoute<PreviewRoute>()
                    PreviewScreen(
                        bucket = BucketRef(route.bucket, route.region),
                        key = route.key,
                        onBack = { nav.popBackStack() },
                        onShareLink = { bucket, key -> nav.navigate(ShareLinkRoute(bucket.name, bucket.region, key)) },
                    )
                }
                composable<ShareLinkRoute> { entry ->
                    val route = entry.toRoute<ShareLinkRoute>()
                    ShareLinkScreen(
                        bucket = BucketRef(route.bucket, route.region),
                        key = route.key,
                        onBack = { nav.popBackStack() },
                    )
                }
                composable<TransfersRoute> {
                    TransfersScreen(onOpenLocation = { nav.navigate(it.toRoute()) })
                }
                composable<SettingsRoute> {
                    SettingsScreen(onManageAccounts = { nav.navigate(AccountsRoute) })
                }
                composable<AccountsRoute> {
                    AccountsScreen(
                        onBack = { nav.popBackStack() },
                        onAddAccount = { nav.navigate(AddAccountRoute()) },
                        onEditAccount = { id -> nav.navigate(AddAccountRoute(editId = id)) },
                    )
                }
            }
          }
        }
    }

    val target = uploadTarget
    if (target != null) {
        UploadSheet(
            target = target,
            preselected = uploadItems,
            onDismiss = { uploadTarget = null; uploadItems = emptyList() },
            onChangeTarget = { pickingUploadTarget = true },
            onFolderCreated = { created -> nav.navigateToFolder(created) },
        )
    }
    if (pickingUploadTarget) {
        FolderPickerDialog(
            title = "上传到",
            initial = uploadTarget ?: settings.lastUploadLocation,
            onPick = { picked -> uploadTarget = picked; pickingUploadTarget = false },
            onDismiss = {
                pickingUploadTarget = false
                if (uploadTarget == null) uploadItems = emptyList()
            },
        )
    }
}

private fun NavDestination?.isTabScreen(): Boolean = this != null && (
    hasRoute(BucketsRoute::class) || hasRoute(BrowserRoute::class) ||
        hasRoute(TransfersRoute::class) || hasRoute(SettingsRoute::class)
    )

private fun NavDestination?.isInTab(tab: Any): Boolean = when (tab) {
    BucketsRoute -> this?.hasRoute(BucketsRoute::class) == true || this?.hasRoute(BrowserRoute::class) == true
    TransfersRoute -> this?.hasRoute(TransfersRoute::class) == true
    SettingsRoute -> this?.hasRoute(SettingsRoute::class) == true
    else -> false
}

private fun NavHostController.switchTab(route: Any) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** Breadcrumb jumps reuse an existing entry for that folder instead of stacking duplicates. */
private fun NavHostController.navigateToFolder(target: Location) {
    val route = target.toRoute()
    val popped = runCatching { popBackStack(route, inclusive = false) }.getOrDefault(false)
    if (!popped) navigate(route)
}
