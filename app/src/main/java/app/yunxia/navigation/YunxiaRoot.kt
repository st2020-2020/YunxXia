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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner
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
import app.yunxia.feature.settings.HistoryScreen
import app.yunxia.feature.settings.SettingsScreen
import app.yunxia.feature.settings.SettingsShortcuts
import app.yunxia.feature.transfer.TransfersScreen
import app.yunxia.feature.upload.UploadDestination
import app.yunxia.feature.upload.UploadSheet
import app.yunxia.feature.upload.defaultUploadDestination

internal data class Tab(val route: Any, val label: String, val icon: ImageVector)

@Composable
internal fun YunxiaRoot(upload: UploadCoordinator, uploadOwner: ViewModelStoreOwner) {
    val graph = LocalDataGraph.current
    val chrome = LocalAppChrome.current
    val current by graph.accounts.current.collectAsStateWithLifecycle()
    val accountId = current?.id
    val nav = key(accountId) { rememberNavController() }
    val startDestination: Any = if (accountId != null) BucketsRoute else WelcomeRoute
    val backStack by nav.currentBackStackEntryAsState()
    val destination = backStack?.destination
    val browser = backStack?.takeIf { destination?.hasRoute(BrowserRoute::class) == true }?.toRoute<BrowserRoute>()
    val spaces by graph.buckets.buckets.collectAsStateWithLifecycle()
    val visits = accountId?.let { id ->
        remember(id) { graph.history.observe(id) }.collectAsStateWithLifecycle().value
    }
    val tasks = key(accountId) {
        graph.transfers.tasks.collectAsStateWithLifecycle(initialValue = emptyList()).value
    }
    val activeTransfers = tasks.count { it.status in listOf(
        TransferStatus.Running, TransferStatus.Queued, TransferStatus.WaitingForNetwork, TransferStatus.WaitingForWifi,
    ) }
    val failedTransfers = tasks.count { it.status == TransferStatus.Failed }

    var openSwitcher by rememberSaveable(accountId) { mutableStateOf(false) }
    val preferred = if (accountId != null && visits != null)
        defaultUploadDestination(spaces, visits, shared = false) else null
    fun startUpload(location: Location? = preferred) {
        if (accountId != null) upload.begin(accountId, location)
    }
    fun chooseSpace() {
        openSwitcher = true
        nav.navigate(BucketsRoute) { popUpTo<BucketsRoute> { inclusive = true } }
    }
    RuntimePermissionsEffect(enabled = accountId != null)

    // The draft lives outside the account-specific back stack. An explicit cross-account upload
    // may switch the active account while its URI grants are being acquired.
    val loadingSpaces by graph.buckets.loading.collectAsStateWithLifecycle()
    val readyForShare = upload.pendingShare.isNotEmpty() && upload.target == null && upload.picker == null &&
        (spaces.isNotEmpty() || !loadingSpaces)
    LaunchedEffect(readyForShare, accountId) {
        if (accountId == null) {
            upload.dismiss()
        } else if (readyForShare && visits != null) {
            upload.acceptShare(accountId, defaultUploadDestination(spaces, visits, shared = true))
        }
    }
    LaunchedEffect(nav, upload.showTransfersFor) {
        if (accountId != null && upload.showTransfersFor == accountId) {
            nav.switchTab(TransfersRoute)
            upload.showTransfersFor = null
        }
    }

    val tabs = listOf(
        Tab(BucketsRoute, "存储", YunxiaIcons.Bucket),
        Tab(TransfersRoute, "传输", YunxiaIcons.Transfer),
        Tab(SettingsRoute, "设置", YunxiaIcons.Settings),
    )
    val showTabs = destination.isTabScreen() && browser?.search != true && !chrome.bottomBarHidden && WindowInsets.ime.getBottom(LocalDensity.current) == 0
    val window = LocalWindowInfo.current.containerDpSize
    val rail = window.width > window.height && window.height < 540.dp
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
        Row(
            Modifier.padding(padding).consumeWindowInsets(padding)
                .then(if (showTabs && rail) Modifier.navigationBarsPadding() else Modifier).imePadding(),
        ) {
            if (showTabs && rail) GalleryRail(tabs, selected, count) { nav.switchTab(it.route) }
            key(accountId) {
                CompositionLocalProvider(
                    LocalViewModelStoreOwner provides rememberViewModelStoreOwner(),
                    LocalOpenTransfers provides { nav.switchTab(TransfersRoute) },
                ) {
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
                                    // A newly added account creates its own storage back stack.
                                    if (route.editId != null) nav.popBackStack()
                                },
                            )
                        }
                        composable<BucketsRoute> {
                            val showChooser = rememberSaveable { openSwitcher }
                            LaunchedEffect(Unit) { openSwitcher = false }
                            BucketsScreen(
                                chooseSpace = showChooser,
                                onSearch = { nav.navigate(it.toRoute().copy(search = true)) },
                                onOpenLocation = {
                                    if (nav.currentDestination?.hasRoute(BucketsRoute::class) == true) nav.navigate(it.toRoute())
                                },
                                onOpenPreview = { b, k -> nav.navigate(PreviewRoute(b.name, b.region, k)) },
                                onShareLink = { b, k -> nav.navigate(ShareLinkRoute(b.name, b.region, k)) },
                                onUpload = { startUpload(it) },
                                onAddAccount = { nav.navigate(AddAccountRoute()) },
                                onManageAccounts = { nav.navigate(AccountsRoute) },
                            )
                        }
                        composable<BrowserRoute> { entry ->
                            val route = entry.toRoute<BrowserRoute>()
                            BrowserScreen(
                                location = route.location,
                                onNavigate = { target ->
                                    if (route.search || route.pickingShare) nav.navigate(target.toRoute().copy(pickingShare = route.pickingShare))
                                    else nav.navigateToFolder(target)
                                },
                                onSearch = { nav.navigate(it.toRoute().copy(search = true, pickingShare = route.pickingShare)) },
                                searchMode = route.search,
                                pickingShare = route.pickingShare,
                                onManageHistory = { nav.navigate(HistoryRoute) },
                                onBack = { nav.popBackStack() },
                                onOpenPreview = { bucket, key -> nav.navigate(PreviewRoute(bucket.name, bucket.region, key)) },
                                onShareLink = { bucket, key -> nav.navigate(ShareLinkRoute(bucket.name, bucket.region, key)) },
                                onUpload = { startUpload(it) },
                            )
                        }
                        composable<PreviewRoute> { entry ->
                            val route = entry.toRoute<PreviewRoute>()
                            PreviewScreen(
                                bucket = BucketRef(route.bucket, route.region),
                                key = route.key,
                                onBack = { nav.popBackStack() },
                                onShowLocation = { target ->
                                    nav.navigate(target.toRoute()) { popUpTo<PreviewRoute> { inclusive = true } }
                                },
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
                            TransfersScreen(
                                onOpenLocation = { nav.navigate(it.toRoute()) },
                                onUpload = { startUpload() },
                            )
                        }
                        composable<SettingsRoute> {
                            SettingsScreen(
                                onManageAccounts = { nav.navigate(AccountsRoute) },
                                shortcuts = SettingsShortcuts(
                                    space = preferred?.bucket?.name,
                                    onSpace = { chooseSpace() },
                                    onSearch = { preferred?.let { nav.navigate(it.toRoute().copy(search = true)) } ?: chooseSpace() },
                                    onManageHistory = { nav.navigate(HistoryRoute) },
                                    onUpload = { startUpload() },
                                    onTransfers = { nav.switchTab(TransfersRoute) },
                                    onShare = { preferred?.let { nav.navigate(it.toRoute().copy(pickingShare = true)) } ?: chooseSpace() },
                                ),
                            )
                        }
                        composable<HistoryRoute> {
                            HistoryScreen(onBack = { nav.popBackStack() })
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
    }

    key(upload.session) {
        upload.target?.let { target ->
            UploadSheet(
                owner = uploadOwner,
                target = target,
                preselected = upload.files,
                onDismiss = upload::dismiss,
                onChangeTarget = { id, loc -> upload.picker = UploadCoordinator.Picker(id, loc) },
                onStarted = { accepted ->
                    upload.dismiss()
                    upload.showTransfersFor = accepted.accountId
                },
                onFolderCreated = { created -> nav.navigateToFolder(created) },
            )
        }
        upload.picker?.let { picker ->
            val accounts by graph.accounts.accounts.collectAsStateWithLifecycle()
            val name = accounts.firstOrNull { it.id == picker.accountId }
            FolderPickerDialog(
                title = if (picker.accountId == accountId) "上传到" else "上传到 ${name?.name.orEmpty()}",
                initial = picker.initial,
                uploadAccountId = picker.accountId.takeIf { it != accountId },
                onPick = { picked ->
                    upload.target = UploadDestination(picker.accountId, picked)
                    upload.picker = null
                },
                onDismiss = {
                    upload.picker = null
                    if (upload.target == null) upload.dismiss()
                },
            )
        }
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
    if (currentDestination.isInTab(route)) return
    // A "view location" action may have placed a directory above this tab. Do not save and
    // immediately restore that directory when the user explicitly asks for its parent tab.
    if (route != BucketsRoute && popBackStack(route, inclusive = false)) return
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
