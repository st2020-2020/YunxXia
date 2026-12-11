package app.yunxia.feature.preview

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import app.yunxia.core.data.FileItem
import app.yunxia.core.data.LocalDataGraph
import app.yunxia.core.data.ObjectRepository
import app.yunxia.core.designsystem.theme.YunxiaTheme
import app.yunxia.core.oss.BucketRef

private class RepositoryUrls(private val objects: ObjectRepository) : PreviewUrls {
    override fun imageUrl(file: FileItem.File, original: Boolean): String =
        if (original) objects.previewUrl(file.bucket, file.key) else objects.previewUrl(file.bucket, file.key, PREVIEW_PROCESS)

    override fun thumbnailUrl(file: FileItem.File, sizePx: Int): String? = objects.thumbnailUrl(file, sizePx)
    override fun thumbnailCacheKey(file: FileItem.File, sizePx: Int): String = objects.thumbnailCacheKey(file, sizePx)
    override fun mediaUrl(file: FileItem.File): String = objects.previewUrl(file.bucket, file.key)
}

/** Wires the ViewModel, immersive system bars and the always-dark theme around [PreviewScreenContent]. */
@Composable
internal fun PreviewHost(
    bucket: BucketRef,
    key: String,
    onBack: () -> Unit,
    onShareLink: (bucket: BucketRef, key: String) -> Unit,
) {
    val graph = LocalDataGraph.current
    val context = LocalContext.current
    val vm = viewModel(key = "preview/${bucket.name}/$key") {
        PreviewViewModel(graph.objects, graph.transfers, bucket, key, context.cacheDir)
    }
    val state by vm.state.collectAsState()
    val urls = remember(graph) { RepositoryUrls(graph.objects) }
    val snackbar = remember { SnackbarHostState() }
    var chromeVisible by rememberSaveable { mutableStateOf(true) }

    val canToggle = state.kind == PreviewKind.Image || state.kind == PreviewKind.Video
    ImmersiveSystemBars(hidden = !chromeVisible && canToggle && state.phase == PreviewPhase.Ready)

    LaunchedEffect(state.message) {
        val m = state.message ?: return@LaunchedEffect
        vm.messageShown()
        snackbar.showSnackbar(m)
    }
    LaunchedEffect(state.deleted) { if (state.deleted) onBack() }

    val media = if (state.phase == PreviewPhase.Ready && (state.kind == PreviewKind.Video || state.kind == PreviewKind.Audio)) {
        val file = state.file
        if (file != null) rememberMediaUi(remember(file.key) { urls.mediaUrl(file) }) else null
    } else null

    YunxiaTheme(darkTheme = true) {
        PreviewScreenContent(
            state = state,
            urls = urls,
            media = media,
            chromeVisible = chromeVisible,
            onToggleChrome = { chromeVisible = !chromeVisible },
            snackbar = snackbar,
            callbacks = PreviewCallbacks(
                onBack = onBack,
                onShare = { state.current?.let { onShareLink(it.bucket, it.key) } },
                onDownload = vm::requestDownload,
                onDelete = vm::requestDelete,
                onInfo = vm::showInfo,
                onDismissInfo = vm::dismissInfo,
                onConfirmDownload = vm::confirmDownload,
                onConfirmDelete = vm::confirmDelete,
                onDismissDialog = vm::dismissDialog,
                onPageChanged = vm::onPageChanged,
                onViewOriginal = vm::showOriginal,
                onRetry = vm::retry,
                onRetryContent = vm::retryContent,
                onTryArchived = vm::tryArchivedPreview,
            ),
            modifier = Modifier.fillMaxSize(),
        )
    }
}
