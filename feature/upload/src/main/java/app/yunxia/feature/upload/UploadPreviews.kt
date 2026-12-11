package app.yunxia.feature.upload

import android.content.res.Configuration
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import app.yunxia.core.data.LinkFormat
import app.yunxia.core.data.Location
import app.yunxia.core.data.NamingRule
import app.yunxia.core.data.UploadItem
import app.yunxia.core.data.UploadOptions
import app.yunxia.core.designsystem.theme.YunxiaTheme
import app.yunxia.core.oss.BucketRef
import app.yunxia.core.oss.StorageClass

@Preview(name = "light", showBackground = true, backgroundColor = 0xFFF8F9FD, heightDp = 900)
@Preview(name = "dark", showBackground = true, backgroundColor = 0xFF121318, uiMode = Configuration.UI_MODE_NIGHT_YES, heightDp = 900)
internal annotation class UploadPreviews

private val Target = Location(BucketRef("blog-assets", "cn-hangzhou"), "photos/2026/")
private const val NOW = 1_796_000_000_000L

private fun incoming(count: Int) = List(count) { i ->
    UploadItem(
        "content://share/$i",
        if (i % 2 == 0) "IMG_20${41 + i}.heic" else "会议纪要-$i.pdf",
        (1_800_000L + i * 350_000L),
        if (i % 2 == 0) "image/heic" else "application/pdf",
    )
}

@Composable
private fun Host(state: UploadUiState) = YunxiaTheme {
    Surface { UploadSheetContent(state, UploadActions(), NOW) }
}

@UploadPreviews
@Composable
private fun PickerModePreview() = Host(UploadUiState(Target))

@UploadPreviews
@Composable
private fun TimestampRulePreview() = Host(
    UploadUiState(
        Target,
        options = UploadOptions(NamingRule.Timestamp, storageClass = StorageClass.IA, compressImages = true, copyLinkFormat = null),
    ),
)

@UploadPreviews
@Composable
private fun ShareModePreview() = Host(
    UploadUiState(Target, incoming(3), shareMode = true, options = UploadOptions(NamingRule.Random, copyLinkFormat = LinkFormat.Url)),
)

@UploadPreviews
@Composable
private fun LargeShareSelectionPreview() = Host(UploadUiState(Target, incoming(128), shareMode = true))

@UploadPreviews
@Composable
private fun NewFolderDialogPreview() = Host(
    UploadUiState(Target, newFolder = NewFolderState("a/b", error = "名称里不能包含 / 或 \\")),
)
