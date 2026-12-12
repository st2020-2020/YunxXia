package app.yunxia.feature.browser

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.yunxia.core.data.LocalDataGraph
import app.yunxia.core.data.Location
import app.yunxia.core.designsystem.component.rememberCopier
import app.yunxia.core.oss.BucketRef
import kotlinx.coroutines.launch

/**
 * Optional hook the host app can provide so snackbars like 「已加入下载」 can offer 查看 (opens the
 * transfers tab). When it is null the action is simply not shown.
 */
val LocalOpenTransfers = staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
internal fun BrowserRoute(
    location: Location,
    onNavigate: (Location) -> Unit,
    onBack: () -> Unit,
    onOpenPreview: (bucket: BucketRef, key: String) -> Unit,
    onShareLink: (bucket: BucketRef, key: String) -> Unit,
    onUpload: (Location) -> Unit,
    home: StorageHome? = null,
    accountId: String? = null,
) {
    val graph = LocalDataGraph.current
    val vm: BrowserViewModel = viewModel(key = "browser:$accountId:" + location.bucket.region + ":" + location.ossPath) {
        BrowserViewModel(location, graph.objects, graph.transfers, graph.settings, graph.buckets)
    }
    val state by vm.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val copy = rememberCopier("yunxia")
    val openTransfers = LocalOpenTransfers.current
    val context = LocalContext.current
    val thumbnails = remember(graph.objects) {
        ThumbnailSource(
            url = { f, px -> graph.objects.thumbnailUrl(f, px) },
            cacheKey = { f, px -> graph.objects.thumbnailCacheKey(f, px) },
        )
    }

    LaunchedEffect(vm) {
        vm.effects.collect { effect ->
            snackbar.currentSnackbarData?.dismiss()
            when (effect) {
                is BrowserEffect.Message -> launch {
                    val result = snackbar.showSnackbar(
                        message = effect.text,
                        actionLabel = if (effect.viewTransfers && openTransfers != null) "查看" else null,
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) openTransfers?.invoke()
                }
                is BrowserEffect.CopyText -> {
                    copy(effect.text)
                    launch { snackbar.showSnackbar(effect.message, duration = SnackbarDuration.Short) }
                }
            }
        }
    }

    val actions = remember(vm, location) {
        BrowserActions(
            onBack = onBack,
            onNavigate = onNavigate,
            onOpenPreview = { onOpenPreview(it.bucket, it.key) },
            onShareLink = { onShareLink(it.bucket, it.key) },
            onUpload = { onUpload(location) },
            onRefresh = { vm.refresh() },
            onLoadMore = vm::loadMore,
            onLoadAll = vm::loadAll,
            onSetFilter = vm::setFilter,
            onSetSort = vm::setSort,
            onSetViewMode = vm::setViewMode,
            onSearchActive = vm::setSearchActive,
            onQuery = vm::setQuery,
            onToggleSelection = vm::toggleSelection,
            onSetSelection = vm::setSelection,
            onClearSelection = vm::clearSelection,
            onToggleSelectAll = vm::toggleSelectAll,
            onOpenDetail = vm::openDetail,
            onCloseDetail = vm::closeDetail,
            onRetryDetail = vm::retryDetail,
            onShowNewFolder = vm::showNewFolder,
            onCreateFolder = vm::createFolder,
            onShowRename = vm::showRename,
            onRename = vm::rename,
            onDeleteSelection = vm::requestDeleteSelection,
            onDelete = vm::requestDelete,
            onConfirmDelete = vm::confirmDelete,
            onDownloadSelection = vm::downloadSelection,
            onDownload = { vm.download(listOf(it)) },
            onConfirmDownload = vm::confirmDownload,
            onCopyLinksSelection = vm::copySelectionLinks,
            onCopyLink = { vm.copyLinks(listOf(it)) },
            onCopyPath = vm::copyPath,
            onPick = vm::showPicker,
            onPickSelection = vm::showPickerForSelection,
            onTargetPicked = vm::onTargetPicked,
            onDismissDialog = vm::dismissDialog,
            onToggleFavorite = vm::toggleFavorite,
            onToggleFileFavorite = vm::toggleFileFavorite,
            onOpenFavoriteFile = { onOpenPreview(location.bucket, it) },
            onPauseResume = vm::pauseOrResume,
            onOpenRamConsole = {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://ram.console.aliyun.com")))
                } catch (_: ActivityNotFoundException) {
                    // No browser installed; nothing else to do.
                }
            },
        )
    }

    BrowserContent(state = state, actions = actions, thumbnails = thumbnails, snackbarHostState = snackbar, home = home)
}
