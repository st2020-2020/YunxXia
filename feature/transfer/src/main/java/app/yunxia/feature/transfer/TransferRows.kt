package app.yunxia.feature.transfer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.yunxia.core.data.TransferDirection
import app.yunxia.core.data.TransferStatus
import app.yunxia.core.data.TransferTask
import app.yunxia.core.designsystem.component.TransferProgressBar
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.designsystem.theme.YunxiaTheme

/** Everything a row can ask for; wired to the ViewModel / platform by [TransfersScreen]. */
internal class TransfersActions(
    val onTogglePauseAll: () -> Unit = {},
    val onPause: (String) -> Unit = {},
    val onResume: (String) -> Unit = {},
    val onRetry: (String) -> Unit = {},
    val onDownloadNow: (List<String>) -> Unit = {},
    val onRemove: (String) -> Unit = {},
    val onClearFinished: () -> Unit = {},
    val onCopyLink: (String) -> Unit = {},
    val onOpen: (TransferTask) -> Unit = {},
    val onViewLocation: (TransferTask) -> Unit = {},
    val onShowError: (TransferTask) -> Unit = {},
)

private fun directionIcon(d: TransferDirection): ImageVector = when (d) {
    TransferDirection.Upload -> YunxiaIcons.Upload
    TransferDirection.Download -> YunxiaIcons.Download
    TransferDirection.Delete -> YunxiaIcons.Trash
    TransferDirection.Copy -> YunxiaIcons.Copy
}

private fun directionLabel(d: TransferDirection): String = when (d) {
    TransferDirection.Upload -> "上传"
    TransferDirection.Download -> "下载"
    TransferDirection.Delete -> "删除"
    TransferDirection.Copy -> "复制"
}

@Composable
private fun DirectionCircle(direction: TransferDirection, modifier: Modifier = Modifier) {
    val m = MaterialTheme.colorScheme
    val (bg, fg) = when (direction) {
        TransferDirection.Upload -> m.primaryContainer to m.onPrimaryContainer
        TransferDirection.Download -> m.surfaceContainerHigh to m.onSurfaceVariant
        TransferDirection.Delete -> m.errorContainer to m.onErrorContainer
        TransferDirection.Copy -> m.secondaryContainer to m.onSecondaryContainer
    }
    Box(modifier.size(40.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        Icon(directionIcon(direction), directionLabel(direction), Modifier.size(20.dp), tint = fg)
    }
}

/** One task row. Stateless: the status line and buttons are derived from [task] only. */
@Composable
internal fun TransferRow(
    task: TransferTask,
    now: Long,
    actions: TransfersActions,
    modifier: Modifier = Modifier,
) {
    val error = task.error
    val muted = YunxiaTheme.colors.mutedText
    val inProgress = task.status == TransferStatus.Running || task.status == TransferStatus.Queued ||
        task.status == TransferStatus.Paused || task.status == TransferStatus.WaitingForWifi
    val rowClick = if (task.status == TransferStatus.Failed && error != null) {
        Modifier.clickable(onClickLabel = "查看原因") { actions.onShowError(task) }
    } else {
        Modifier
    }
    Row(
        modifier.fillMaxWidth().then(rowClick).padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DirectionCircle(task.direction)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(task.displayName, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                pathLine(task), style = YunxiaTheme.mono.copy(fontSize = 12.sp), color = muted,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (inProgress) {
                val waiting = task.status == TransferStatus.Paused || task.status == TransferStatus.WaitingForWifi
                TransferProgressBar(
                    fraction = progressFraction(task),
                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                    color = if (waiting) YunxiaTheme.colors.warning else MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                statusLine(task, now).replace(" · 还剩 ", "\n还剩 "),
                style = MaterialTheme.typography.bodySmall,
                color = if (task.status == TransferStatus.Failed) MaterialTheme.colorScheme.error else muted,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (task.status == TransferStatus.Failed && error != null) {
                Text(error.message, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            when (task.status) {
                TransferStatus.Completed -> CompletedActions(task, actions)
                TransferStatus.Failed -> FailedActions(task, actions)
                else -> Unit
            }
        }
        Trailing(task, actions)
    }
}

@Composable
private fun Trailing(task: TransferTask, actions: TransfersActions) {
    when (task.status) {
        TransferStatus.Running, TransferStatus.Queued ->
            IconButton({ actions.onPause(task.id) }, Modifier.offset(x = 8.dp)) {
                Icon(YunxiaIcons.Pause, "暂停 ${task.displayName}")
            }
        TransferStatus.Paused ->
            IconButton({ actions.onResume(task.id) }, Modifier.offset(x = 8.dp)) {
                Icon(YunxiaIcons.Play, "继续 ${task.displayName}")
            }
        TransferStatus.WaitingForWifi ->
            TextButton({ actions.onDownloadNow(listOf(task.id)) }, Modifier.offset(x = 8.dp)) { Text("立即下载") }
        else -> Unit
    }
}

private val ActionPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)

@Composable
private fun CompletedActions(task: TransferTask, actions: TransfersActions) {
    val link = task.copiedLink
    val canOpen = task.direction == TransferDirection.Download && task.localUri != null
    Row(Modifier.offset(x = (-12).dp), horizontalArrangement = Arrangement.spacedBy(0.dp)) {
        if (link != null) TextButton({ actions.onCopyLink(link) }, contentPadding = ActionPadding) { Text("复制链接") }
        if (canOpen) TextButton({ actions.onOpen(task) }, contentPadding = ActionPadding) { Text("打开") }
        if (task.direction != TransferDirection.Delete) {
            TextButton({ actions.onViewLocation(task) }, contentPadding = ActionPadding) { Text("查看") }
        }
    }
}

@Composable
private fun FailedActions(task: TransferTask, actions: TransfersActions) {
    val error = task.error
    Row(Modifier.offset(x = (-12).dp), horizontalArrangement = Arrangement.spacedBy(0.dp)) {
        if (error == null || error.retryable) {
            TextButton({ actions.onRetry(task.id) }, contentPadding = ActionPadding) { Text("重试") }
        }
        if (error != null) {
            TextButton({ actions.onShowError(task) }, contentPadding = ActionPadding) { Text("查看原因") }
        }
    }
}

/** Finished / failed row that can be swiped away in either direction. */
@Composable
internal fun DismissibleTransferRow(
    task: TransferTask,
    now: Long,
    actions: TransfersActions,
    modifier: Modifier = Modifier,
) {
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { target ->
            if (target == SwipeToDismissBoxValue.Settled) {
                false
            } else {
                actions.onRemove(task.id)
                true
            }
        },
    )
    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        backgroundContent = {
            val swiping = state.dismissDirection != SwipeToDismissBoxValue.Settled
            Box(
                Modifier.fillMaxSize()
                    .background(if (swiping) MaterialTheme.colorScheme.errorContainer else Color.Transparent)
                    .padding(horizontal = 24.dp),
                contentAlignment = if (state.dismissDirection == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                if (swiping) Icon(YunxiaIcons.Trash, "移除这条记录", tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        },
    ) {
        Surface(color = MaterialTheme.colorScheme.background) {
            TransferRow(task, now, actions)
        }
    }
}
