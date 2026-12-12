package app.yunxia.feature.preview

import app.yunxia.core.data.FileDetails
import app.yunxia.core.data.FileItem
import app.yunxia.core.data.ReadingProgress
import app.yunxia.core.data.UiError
import app.yunxia.feature.preview.xlsx.Workbook

internal enum class PreviewPhase { Loading, Ready, Failed }

/** Body of the non-image viewers. */
internal sealed interface ContentState {
    data object None : ContentState
    data object Loading : ContentState
    data class Text(
        val lines: List<String>,
        val truncated: Boolean,
        val rawText: String = lines.joinToString("\n"),
        val textKind: TextKind = TextKind.Plain,
        val fileExt: String = "",
        val markdownBlocks: List<MdBlock> = emptyList(),
        val blockLines: List<Int> = emptyList(),
        val prettyJsonLines: List<String>? = null,
        val csv: CsvData? = null,
    ) : ContentState
    data class WorkbookReady(val book: Workbook) : ContentState
    data class DocumentDownloading(val doneBytes: Long, val totalBytes: Long) : ContentState
    data class PdfReady(val path: String) : ContentState
    data class Failed(val error: UiError) : ContentState
}

internal sealed interface PreviewDialog {
    data class ConfirmDownload(val file: FileItem.File) : PreviewDialog
    data class ConfirmDelete(val file: FileItem.File) : PreviewDialog
    data class Rename(val file: FileItem.File) : PreviewDialog
}

/** Properties sheet; [details] is null while loading. */
internal data class InfoState(val file: FileItem.File, val details: FileDetails?, val error: UiError? = null)

internal data class PreviewUiState(
    val phase: PreviewPhase = PreviewPhase.Loading,
    val error: UiError? = null,
    val kind: PreviewKind = PreviewKind.Unsupported,
    val file: FileItem.File? = null,
    val images: List<FileItem.File> = emptyList(),
    val currentIndex: Int = 0,
    /** Keys of images whose page was switched to the original. */
    val originals: Set<String> = emptySet(),
    /** Archive objects the user says are already restored. */
    val ignoreArchive: Boolean = false,
    val content: ContentState = ContentState.None,
    val initialProgress: ReadingProgress? = null,
    val versionPending: Boolean = false,
    val info: InfoState? = null,
    val dialog: PreviewDialog? = null,
    val busy: Boolean = false,
    val message: String? = null,
    val returnToBrowser: Boolean = false,
    val externalOpenPath: String? = null,
) {
    /** The file the bottom actions apply to. */
    val current: FileItem.File?
        get() = if (kind == PreviewKind.Image) images.getOrNull(currentIndex) ?: file else file

    val failure: UiError?
        get() = error ?: (content as? ContentState.Failed)?.error

    val readable: Boolean
        get() = content is ContentState.Text || content is ContentState.PdfReady
}
