package app.yunxia.feature.preview

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.FileItem
import app.yunxia.core.data.FileKind
import app.yunxia.core.data.UiError
import app.yunxia.core.designsystem.theme.YunxiaTheme
import app.yunxia.core.oss.BucketRef
import app.yunxia.core.oss.StorageClass

private object FakeUrls : PreviewUrls {
    override fun imageUrl(file: FileItem.File, original: Boolean) = "https://example.invalid/${file.key}"
    override fun thumbnailUrl(file: FileItem.File, sizePx: Int): String? = null
    override fun thumbnailCacheKey(file: FileItem.File, sizePx: Int) = file.key
    override fun mediaUrl(file: FileItem.File) = "https://example.invalid/${file.key}"
}

private val bucket = BucketRef("my-photos", "cn-hangzhou")

private fun file(name: String, kind: FileKind, size: Long = 1_900_000, sc: StorageClass = StorageClass.Standard) =
    FileItem.File(name, bucket, "trip/$name", size, 1_765_199_640_000, "ETAG$name", sc, kind)

private val images = (1..5).map { file("IMG_20$it.jpg", FileKind.Image) }

@Composable
private fun Preview(state: PreviewUiState, media: MediaUi? = null) = YunxiaTheme(darkTheme = true) {
    PreviewScreenContent(state, FakeUrls, media, true, {}, remember { SnackbarHostState() }, PreviewCallbacks())
}

private fun ready(kind: PreviewKind, f: FileItem.File, content: ContentState = ContentState.None) =
    PreviewUiState(phase = PreviewPhase.Ready, kind = kind, file = f, content = content)

@Preview(name = "image", widthDp = 360, heightDp = 720)
@Composable
private fun ImagePreviewScreen() = Preview(
    ready(PreviewKind.Image, images[2]).copy(images = images, currentIndex = 2),
)

@Preview(name = "archived image", widthDp = 360, heightDp = 720)
@Composable
private fun ArchivedPreviewScreen() {
    val f = file("old.jpg", FileKind.Image, sc = StorageClass.Archive)
    Preview(ready(PreviewKind.Image, f).copy(images = listOf(f)))
}

@Preview(name = "text", widthDp = 360, heightDp = 720)
@Composable
private fun TextPreviewScreen() {
    val f = file("main.kt", FileKind.Text, 800_000)
    Preview(
        ready(
            PreviewKind.Text, f,
            ContentState.Text(List(40) { "val line$it = \"hello, 云匣\" // some code" }, truncated = true),
        ),
    )
}

@Preview(name = "audio", widthDp = 360, heightDp = 720)
@Composable
private fun AudioPreviewScreen() = Preview(
    ready(PreviewKind.Audio, file("song.mp3", FileKind.Audio, 4_200_000)),
    MediaUi(isPlaying = true, buffering = false, positionMs = 62_000, durationMs = 215_000),
)

@Preview(name = "unsupported", widthDp = 360, heightDp = 720)
@Composable
private fun UnsupportedPreviewScreen() = Preview(ready(PreviewKind.Unsupported, file("data.bin", FileKind.Other)))

@Preview(name = "pdf downloading", widthDp = 360, heightDp = 720)
@Composable
private fun PdfPreviewScreen() = Preview(
    ready(PreviewKind.Pdf, file("doc.pdf", FileKind.Pdf, 8_000_000), ContentState.DocumentDownloading(3_000_000, 8_000_000)),
)

@Preview(name = "loading", widthDp = 360, heightDp = 720)
@Composable
private fun LoadingPreviewScreen() = Preview(PreviewUiState())

@Preview(name = "error", widthDp = 360, heightDp = 720)
@Composable
private fun ErrorPreviewScreen() = Preview(
    PreviewUiState(
        phase = PreviewPhase.Failed,
        error = UiError(ErrorKind.Network, "网络连接失败", "检查网络后重试。", code = "Timeout", retryable = true),
    ),
)
