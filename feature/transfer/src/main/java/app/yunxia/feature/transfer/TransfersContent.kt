package app.yunxia.feature.transfer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.TransferTask
import app.yunxia.core.designsystem.component.EmptyState
import app.yunxia.core.designsystem.component.ErrorPanel
import app.yunxia.core.designsystem.component.InfoBanner
import app.yunxia.core.designsystem.component.YxAction
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.designsystem.theme.YunxiaTheme

internal const val TAB_RUNNING = 0
internal const val TAB_FINISHED = 1
internal const val TAB_FAILED = 2

/** Stateless Transfers screen body: header, tabs, banner and lists. */
@Composable
internal fun TransfersContent(
    state: TransfersUiState,
    tab: Int,
    onTab: (Int) -> Unit,
    actions: TransfersActions,
    snackbarHostState: SnackbarHostState,
    now: Long,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.statusBars,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Header(state, tab, actions)
            PrimaryTabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {
                Tab(selected = tab == TAB_RUNNING, onClick = { onTab(TAB_RUNNING) }, text = {
                    Text(if (state.running.isEmpty()) "进行中" else "进行中 ${state.running.size}")
                })
                Tab(selected = tab == TAB_FINISHED, onClick = { onTab(TAB_FINISHED) }, text = { Text("已完成") })
                Tab(selected = tab == TAB_FAILED, onClick = { onTab(TAB_FAILED) }, text = {
                    Row {
                        Text("失败")
                        if (state.failed.isNotEmpty()) {
                            Text(" ${state.failed.size}", color = MaterialTheme.colorScheme.error)
                        }
                    }
                })
            }
            HorizontalDivider(color = YunxiaTheme.colors.divider)
            when (tab) {
                TAB_RUNNING -> RunningList(state, actions, now)
                TAB_FINISHED -> FinishedList(state, actions, now)
                else -> FailedList(state, actions, now)
            }
        }
    }
}

@Composable
private fun Header(state: TransfersUiState, tab: Int, actions: TransfersActions) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("传输", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (state.running.isNotEmpty()) {
            val resume = state.allPaused
            TextButton(actions.onTogglePauseAll) {
                Icon(if (resume) YunxiaIcons.Play else YunxiaIcons.Pause, null, Modifier.size(18.dp))
                Text(if (resume) "全部继续" else "全部暂停", Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun RunningList(state: TransfersUiState, actions: TransfersActions, now: Long) {
    if (state.running.isEmpty()) {
        EmptyBox(
            YunxiaIcons.Transfer, if (state.loaded) "没有进行中的传输" else "正在读取传输记录",
            "上传或下载文件时，进度会显示在这里。",
        )
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        val waiting = state.waitingForWifi
        if (waiting.isNotEmpty()) {
            item(key = "wifi-banner") {
                InfoBanner(
                    icon = YunxiaIcons.Wifi,
                    text = "${waiting.size} 个下载在等待 Wi-Fi：超过 ${state.wifiThresholdMb} MB 的文件默认不使用移动流量。",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    action = YxAction("现在下载") { actions.onDownloadNow(waiting.map { it.id }) },
                )
            }
        }
        items(state.running, key = { it.id }) { task -> TransferRow(task, now, actions) }
    }
}

@Composable
private fun FinishedList(state: TransfersUiState, actions: TransfersActions, now: Long) {
    if (state.finished.isEmpty()) {
        EmptyBox(YunxiaIcons.CheckCircle, "还没有完成的传输", "传完的文件会保留在这里，方便再次查看或复制链接。")
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "clear") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${state.finished.size} 条记录", style = MaterialTheme.typography.bodySmall,
                    color = YunxiaTheme.colors.mutedText, modifier = Modifier.weight(1f),
                )
                TextButton(actions.onClearFinished) { Text("清空记录") }
            }
        }
        items(state.finished, key = { it.id }) { task -> DismissibleTransferRow(task, now, actions) }
    }
}

@Composable
private fun FailedList(state: TransfersUiState, actions: TransfersActions, now: Long) {
    if (state.failed.isEmpty()) {
        EmptyBox(YunxiaIcons.CheckCircle, "没有失败的传输", "传输出错时，原因和解决办法会显示在这里。")
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(state.failed, key = { it.id }) { task -> DismissibleTransferRow(task, now, actions) }
    }
}

@Composable
private fun EmptyBox(icon: ImageVector, title: String, message: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { EmptyState(icon, title, message) }
}

internal const val RAM_CONSOLE_URL = "https://ram.console.aliyun.com/"

/** Body of the failure-reason sheet (spec 9): [ErrorPanel] filled from the task's UiError. */
@Composable
internal fun TransferErrorContent(
    task: TransferTask,
    onRetry: () -> Unit,
    onOpenRam: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val error = task.error
    if (error == null) {
        ErrorPanel(
            title = "传输失败", message = "没有记录到具体原因，可以重试一次。",
            icon = YunxiaIcons.Warning, modifier = modifier,
            primaryAction = YxAction("重试", onRetry), secondaryAction = YxAction("关闭", onClose),
        )
        return
    }
    val icon = when (error.kind) {
        ErrorKind.AccessDenied, ErrorKind.InvalidCredentials, ErrorKind.CredentialsExpired -> YunxiaIcons.Lock
        ErrorKind.Network -> YunxiaIcons.Wifi
        else -> YunxiaIcons.Warning
    }
    val ramRelevant = error.kind == ErrorKind.AccessDenied || error.suggestedPolicy != null
    ErrorPanel(
        title = error.title,
        message = error.message,
        modifier = modifier,
        icon = icon,
        code = error.code,
        requestId = error.requestId,
        codeBlock = error.suggestedPolicy,
        primaryAction = if (error.retryable) YxAction("重试", onRetry) else null,
        secondaryAction = if (ramRelevant) YxAction("打开 RAM 控制台", onOpenRam) else YxAction("关闭", onClose),
    )
}

/** Large bottom sheet hosting [TransferErrorContent]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransferErrorSheet(
    task: TransferTask,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onOpenRam: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Top) {
            TransferErrorContent(task, onRetry = onRetry, onOpenRam = onOpenRam, onClose = onDismiss)
        }
    }
}
