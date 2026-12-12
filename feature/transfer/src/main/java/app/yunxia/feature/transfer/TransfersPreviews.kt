package app.yunxia.feature.transfer

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.TransferDirection
import app.yunxia.core.data.TransferStatus
import app.yunxia.core.data.TransferTask
import app.yunxia.core.data.UiError
import app.yunxia.core.designsystem.theme.YunxiaTheme
import app.yunxia.core.oss.BucketRef

@Preview(name = "light", showBackground = true, backgroundColor = 0xFFF8F9FD, heightDp = 900)
@Preview(name = "dark", showBackground = true, backgroundColor = 0xFF121318, uiMode = Configuration.UI_MODE_NIGHT_YES, heightDp = 900)
internal annotation class TransferPreviews

private val Bucket = BucketRef("blog-assets", "cn-hangzhou")
private const val MB = 1024L * 1024
private const val NOW = 1_796_000_000_000L

private fun task(
    id: String,
    name: String,
    direction: TransferDirection = TransferDirection.Upload,
    status: TransferStatus = TransferStatus.Running,
    key: String = "photos/2026/$name",
    total: Long = 34 * MB / 10,
    done: Long = 21 * MB / 10,
    speed: Long = 12 * MB / 10,
    parts: Pair<Int, Int>? = null,
    error: UiError? = null,
    link: String? = null,
    localUri: String? = null,
) = TransferTask(
    id = id, direction = direction, displayName = name, bucket = Bucket, key = key, localUri = localUri,
    totalBytes = total, doneBytes = done, bytesPerSecond = speed, partsDone = parts?.first, partsTotal = parts?.second,
    status = status, error = error, copiedLink = link, createdAtMillis = NOW - 60_000,
    finishedAtMillis = if (status == TransferStatus.Completed) NOW - 30_000 else null,
)

internal val AccessDeniedError = UiError(
    kind = ErrorKind.AccessDenied,
    title = "没有写入这个目录的权限",
    message = "当前子账号缺少 oss:PutObject 权限，无法写入 photos/2026/。",
    code = "AccessDenied",
    requestId = "6573A1B2C3D4E5F6A7B8C9D0",
    retryable = false,
    suggestedPolicy = "{\n  \"Effect\": \"Allow\",\n  \"Action\": [\"oss:PutObject\"],\n  \"Resource\": [\"acs:oss:*:*:blog-assets/photos/*\"]\n}",
)

private val NetworkError = UiError(
    kind = ErrorKind.Network, title = "网络中断", message = "连接 OSS 时断开了，已传的部分会保留。",
    code = "NetworkError", retryable = true,
)

internal val PreviewRunning = listOf(
    task("1", "IMG_2041.heic"),
    task("2", "conference-keynote.mov", status = TransferStatus.Running, total = 1200 * MB, done = 230 * MB, speed = 4 * MB, parts = 74 to 320),
    task("3", "backup-2026-12.zip", TransferDirection.Download, TransferStatus.WaitingForWifi, total = 1800 * MB, done = 0, speed = 0),
    task("4", "design-spec.pdf", TransferDirection.Download, TransferStatus.Paused, total = 12 * MB, done = 5 * MB, speed = 0),
    task("5", "删除 1,286 个对象", TransferDirection.Delete, TransferStatus.Running, key = "old-logs/", total = 1286, done = 800, speed = 0),
    task("6", "复制 images/ 到 archive/", TransferDirection.Copy, TransferStatus.Queued, key = "archive/images/", total = 52 * MB, done = 0, speed = 0),
)

internal val PreviewFinished = listOf(
    task("11", "IMG_2038.jpg", status = TransferStatus.Completed, total = 28 * MB / 10, done = 28 * MB / 10, link = "![IMG_2038](https://blog-assets.oss-cn-hangzhou.aliyuncs.com/photos/2026/IMG_2038.jpg)"),
    task("12", "report.pdf", TransferDirection.Download, TransferStatus.Completed, total = 8 * MB, done = 8 * MB, localUri = "content://media/external/downloads/1"),
)

internal val PreviewFailed = listOf(
    task("21", "poster.png", status = TransferStatus.Failed, error = AccessDeniedError, done = 0),
    task("22", "holiday.mp4", status = TransferStatus.Failed, error = NetworkError, total = 340 * MB, done = 120 * MB),
)

private val PreviewState = TransfersUiState(
    loaded = true, running = PreviewRunning, finished = PreviewFinished, failed = PreviewFailed,
)

@Composable
private fun PreviewHost(state: TransfersUiState) {
    YunxiaTheme {
        Surface {
            val snackbar = remember { SnackbarHostState() }
            TransfersContent(state, TransfersActions(onUpload = {}), snackbar, NOW)
        }
    }
}

@TransferPreviews
@Composable
private fun RunningPreview() = PreviewHost(PreviewState)

@TransferPreviews
@Composable
private fun PausedAllPreview() =
    PreviewHost(PreviewState.copy(running = PreviewRunning.map { it.copy(status = TransferStatus.Paused) }))

@TransferPreviews
@Composable
private fun FinishedPreview() = PreviewHost(PreviewState.copy(running = emptyList(), failed = emptyList()))

@TransferPreviews
@Composable
private fun FailedPreview() = PreviewHost(PreviewState.copy(running = emptyList(), finished = emptyList()))

@TransferPreviews
@Composable
private fun EmptyPreview() = PreviewHost(TransfersUiState(loaded = true))

@TransferPreviews
@Composable
private fun ErrorSheetPreview() = YunxiaTheme {
    Surface {
        Column {
            TransferErrorContent(PreviewFailed[0], onRetry = {}, onOpenRam = {}, onClose = {})
        }
    }
}
