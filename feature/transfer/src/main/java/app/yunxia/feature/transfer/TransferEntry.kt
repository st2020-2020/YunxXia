package app.yunxia.feature.transfer

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.yunxia.core.data.Location
import app.yunxia.core.data.LocalDataGraph
import app.yunxia.core.data.TransferTask
import app.yunxia.core.designsystem.component.rememberCopier

/** Transfers tab: running / finished / failed, pause, resume, retry, error explanations. */
@Composable
fun TransfersScreen(
    onOpenLocation: (Location) -> Unit,
) {
    val graph = LocalDataGraph.current
    val vm: TransfersViewModel = viewModel { TransfersViewModel(graph.transfers, graph.settings) }
    val state by vm.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val copy = rememberCopier("link")
    val snackbar = remember { SnackbarHostState() }
    var tab by rememberSaveable { mutableIntStateOf(TAB_RUNNING) }
    var errorTaskId by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(vm) {
        vm.messages.collect { snackbar.showSnackbar(it) }
    }

    val actions = remember(vm, context) {
        TransfersActions(
            onTogglePauseAll = vm::togglePauseAll,
            onPause = vm::pause,
            onResume = vm::resume,
            onRetry = vm::retry,
            onDownloadNow = vm::downloadNow,
            onRemove = vm::remove,
            onClearFinished = vm::clearFinished,
            onCopyLink = { link ->
                copy(link)
                vm.showMessage("链接已复制")
            },
            onOpen = { task ->
                if (!openLocalFile(context, task)) vm.showMessage("没有可以打开这个文件的应用")
            },
            onViewLocation = { task -> onOpenLocation(containingLocation(task)) },
            onShowError = { task -> errorTaskId = task.id },
        )
    }

    TransfersContent(
        state = state,
        tab = tab,
        onTab = { tab = it },
        actions = actions,
        snackbarHostState = snackbar,
        now = System.currentTimeMillis(),
    )

    val errorTask = errorTaskId?.let { id -> state.failed.firstOrNull { it.id == id } }
    if (errorTask != null) {
        TransferErrorSheet(
            task = errorTask,
            onDismiss = { errorTaskId = null },
            onRetry = {
                vm.retry(errorTask.id)
                errorTaskId = null
            },
            onOpenRam = { uriHandler.openUri(RAM_CONSOLE_URL) },
        )
    }
}

/** ACTION_VIEW on the saved file with a read grant; false when nothing can handle it. */
private fun openLocalFile(context: Context, task: TransferTask): Boolean {
    val uri = task.localUri?.toUri() ?: return false
    val ext = task.displayName.substringAfterLast('.', "").lowercase()
    val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
