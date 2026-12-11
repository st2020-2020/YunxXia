package app.yunxia.feature.preview

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.yunxia.core.data.AppException
import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.FileItem
import app.yunxia.core.data.Location
import app.yunxia.core.data.ObjectRepository
import app.yunxia.core.data.TransferRepository
import app.yunxia.core.data.UiError
import app.yunxia.core.designsystem.format.formatBytes
import app.yunxia.core.oss.BucketRef
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

internal class PreviewViewModel(
    private val objects: ObjectRepository,
    private val transfers: TransferRepository,
    private val bucket: BucketRef,
    private val key: String,
    private val cacheDir: File,
) : ViewModel() {

    private val _state = MutableStateFlow(PreviewUiState())
    val state: StateFlow<PreviewUiState> = _state.asStateFlow()

    private var contentJob: Job? = null
    private val detailsCache = HashMap<String, app.yunxia.core.data.FileDetails>()

    init {
        load()
    }

    fun retry() {
        _state.update { PreviewUiState(ignoreArchive = it.ignoreArchive) }
        load()
    }

    private fun load() {
        viewModelScope.launch {
            try {
                val details = objects.details(bucket, key)
                detailsCache[key] = details
                val file = details.file
                var gallery = Gallery(listOf(file), 0)
                if (file.kind == app.yunxia.core.data.FileKind.Image) gallery = loadGallery(file)
                val kind = routeFor(file.kind, file.storageClass, _state.value.ignoreArchive)
                _state.update {
                    it.copy(
                        phase = PreviewPhase.Ready, kind = kind, file = file,
                        images = gallery.images, currentIndex = gallery.index,
                    )
                }
                startContent(kind, file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update { it.copy(phase = PreviewPhase.Failed, error = e.toUiError()) }
            }
        }
    }

    private suspend fun loadGallery(current: FileItem.File): Gallery {
        val location = Location(bucket, parentPrefix(key))
        return try {
            val cached = objects.cachedPage(location)?.let { buildGallery(it.items, current) }
            if (cached != null && cached.images.any { it.key == key } && cached.images.size > 1) return cached
            val all = ArrayList<FileItem>()
            var token: String? = null
            var pages = 0
            do {
                val page = objects.listPage(location, token)
                all += page.items
                token = page.nextToken
                pages++
            } while (token != null && pages < MAX_LIST_PAGES)
            buildGallery(all, current)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            Gallery(listOf(current), 0)
        }
    }

    private fun startContent(kind: PreviewKind, file: FileItem.File) {
        contentJob?.cancel()
        contentJob = when (kind) {
            PreviewKind.Text -> viewModelScope.launch { loadText(file) }
            PreviewKind.Pdf -> viewModelScope.launch { downloadPdf(file) }
            else -> null
        }
    }

    fun retryContent() {
        val s = _state.value
        val file = s.file ?: return
        startContent(s.kind, file)
    }

    /** The user says an archive object has been restored: try to preview it anyway. */
    fun tryArchivedPreview() {
        val file = _state.value.file ?: return
        val kind = routeFor(file.kind, file.storageClass, ignoreArchive = true)
        _state.update { it.copy(ignoreArchive = true, kind = kind) }
        startContent(kind, file)
    }

    private suspend fun loadText(file: FileItem.File) {
        _state.update { it.copy(content = ContentState.Loading) }
        try {
            val text = objects.readText(bucket, key, TEXT_PREVIEW_LIMIT_BYTES)
            val parsed = withContext(Dispatchers.Default) {
                val ext = file.name.substringAfterLast('.', "").lowercase()
                val kind = textKindOf(file.name)
                val lines = chunkLines(text)
                val mdBlocks = if (kind == TextKind.Markdown) MarkdownParser.parse(text) else emptyList()
                val prettyJson = if (kind == TextKind.Json) prettyPrintJson(text)?.let { chunkLines(it) } else null
                val csv = if (kind == TextKind.Csv) parseCsv(text, csvDelimiterOf(file.name)) else null
                ContentState.Text(
                    lines = lines,
                    truncated = file.size > TEXT_PREVIEW_LIMIT_BYTES,
                    rawText = text,
                    textKind = kind,
                    fileExt = ext,
                    markdownBlocks = mdBlocks,
                    prettyJsonLines = prettyJson,
                    csv = csv,
                )
            }
            _state.update { it.copy(content = parsed) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            _state.update { it.copy(content = ContentState.Failed(e.toUiError())) }
        }
    }

    private suspend fun downloadPdf(file: FileItem.File) {
        if (file.size > PDF_PREVIEW_LIMIT_BYTES) {
            _state.update {
                it.copy(
                    content = ContentState.Failed(
                        UiError(
                            ErrorKind.Unknown, "文件太大，无法预览",
                            "这个 PDF 有 ${formatBytes(file.size)}，超过 50 MB。请下载后用其他应用打开。",
                        ),
                    ),
                )
            }
            return
        }
        _state.update { it.copy(content = ContentState.PdfDownloading(0, file.size)) }
        val dir = File(cacheDir, "preview-pdf").apply { mkdirs() }
        val name = (file.bucket.name + "/" + file.key + "@" + file.eTag.orEmpty()).hashCode().toUInt().toString(16)
        val target = File(dir, "$name.pdf")
        if (target.exists() && target.length() > 0) {
            _state.update { it.copy(content = ContentState.PdfReady(target.absolutePath)) }
            return
        }
        val part = File(dir, "$name.part")
        try {
            withContext(Dispatchers.IO) {
                streamTo(objects.previewUrl(bucket, key), part, file.size) { done, total ->
                    _state.update { it.copy(content = ContentState.PdfDownloading(done, total)) }
                }
            }
            part.renameTo(target)
            _state.update { it.copy(content = ContentState.PdfReady(target.absolutePath)) }
        } catch (e: CancellationException) {
            part.delete()
            throw e
        } catch (e: Throwable) {
            part.delete()
            _state.update {
                it.copy(
                    content = ContentState.Failed(
                        UiError(
                            ErrorKind.Network, "PDF 加载失败",
                            "网络中断或链接已过期，请重试。",
                            code = e.javaClass.simpleName, retryable = true,
                        ),
                    ),
                )
            }
        }
    }

    private suspend fun streamTo(
        url: String,
        out: File,
        expected: Long,
        onProgress: ((done: Long, total: Long) -> Unit)? = null,
    ) {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) error("HTTP ${conn.responseCode}")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: expected
            if (total > PDF_PREVIEW_LIMIT_BYTES) error("too large")
            val ctx = currentCoroutineContext()
            conn.inputStream.use { input ->
                out.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastReport = 0L
                    while (true) {
                        ctx.ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (done > PDF_PREVIEW_LIMIT_BYTES) error("too large")
                        if (onProgress != null && done - lastReport >= 256 * 1024) {
                            lastReport = done
                            onProgress(done, total)
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    // ---------- images ----------

    fun onPageChanged(index: Int) {
        _state.update { if (index in it.images.indices) it.copy(currentIndex = index) else it }
    }

    fun showOriginal(fileKey: String) {
        _state.update { it.copy(originals = it.originals + fileKey) }
    }

    // ---------- info ----------

    fun showInfo() {
        val file = _state.value.current ?: return
        val cached = detailsCache[file.key]
        _state.update { it.copy(info = InfoState(file, cached)) }
        if (cached != null) return
        viewModelScope.launch {
            try {
                val d = objects.details(file.bucket, file.key)
                detailsCache[file.key] = d
                _state.update { s -> if (s.info?.file?.key == file.key) s.copy(info = InfoState(file, d)) else s }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update { s -> if (s.info?.file?.key == file.key) s.copy(info = InfoState(file, null, e.toUiError())) else s }
            }
        }
    }

    fun dismissInfo() = _state.update { it.copy(info = null) }

    // ---------- actions ----------

    fun requestDownload() {
        val file = _state.value.current ?: return
        if (transfers.shouldConfirmDownload(file.size)) {
            _state.update { it.copy(dialog = PreviewDialog.ConfirmDownload(file)) }
        } else {
            startDownload(file)
        }
    }

    fun confirmDownload() {
        val d = _state.value.dialog as? PreviewDialog.ConfirmDownload ?: return
        _state.update { it.copy(dialog = null) }
        startDownload(d.file)
    }

    private fun startDownload(file: FileItem.File) {
        viewModelScope.launch {
            try {
                transfers.enqueueDownload(file)
                _state.update { it.copy(message = "已加入下载队列：${file.name}") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update { it.copy(message = e.toUiError().let { u -> "${u.title}：${u.message}" }) }
            }
        }
    }

    fun requestDelete() {
        val file = _state.value.current ?: return
        _state.update { it.copy(dialog = PreviewDialog.ConfirmDelete(file)) }
    }

    fun confirmDelete() {
        val d = _state.value.dialog as? PreviewDialog.ConfirmDelete ?: return
        _state.update { it.copy(dialog = null, busy = true) }
        viewModelScope.launch {
            try {
                objects.delete(bucket, listOf(d.file.key), emptyList())
                _state.update { it.copy(busy = false, deleted = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update {
                    it.copy(busy = false, message = e.toUiError().let { u -> "${u.title}：${u.message}" })
                }
            }
        }
    }

    fun dismissDialog() = _state.update { it.copy(dialog = null) }

    fun messageShown() = _state.update { it.copy(message = null) }

    fun externalOpenHandled() = _state.update { it.copy(externalOpenPath = null) }

    /** Downloads the file into preview cache (reusing PDF cache when ready) to launch an external viewer. */
    fun openWithExternalApp() {
        val s = _state.value
        val file = s.current ?: return
        if (s.busy) return
        val existingPdf = (s.content as? ContentState.PdfReady)?.path
        if (existingPdf != null && File(existingPdf).exists()) {
            _state.update { it.copy(externalOpenPath = existingPdf) }
            return
        }
        if (file.size > PDF_PREVIEW_LIMIT_BYTES) {
            _state.update {
                it.copy(message = "文件超过 50 MB（${formatBytes(file.size)}），请先点击「下载」保存到本地后打开")
            }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            val hash = (file.bucket.name + "/" + file.key + "@" + file.eTag.orEmpty()).hashCode().toUInt().toString(16)
            val dir = File(File(cacheDir, "preview-open"), hash).apply { mkdirs() }
            val safeName = file.name.replace('/', '_').replace('\\', '_').ifBlank { "file" }
            val target = File(dir, safeName)
            if (target.exists() && target.length() > 0) {
                _state.update { it.copy(busy = false, externalOpenPath = target.absolutePath) }
                return@launch
            }
            val part = File(dir, "$safeName.part")
            try {
                withContext(Dispatchers.IO) { streamTo(objects.previewUrl(file.bucket, file.key), part, file.size) }
                part.renameTo(target)
                _state.update { it.copy(busy = false, externalOpenPath = target.absolutePath) }
            } catch (e: CancellationException) {
                part.delete()
                throw e
            } catch (e: Throwable) {
                part.delete()
                _state.update {
                    it.copy(busy = false, message = "下载失败：${e.toUiError().message}")
                }
            }
        }
    }

    private companion object {
        const val MAX_LIST_PAGES = 10
    }
}

internal fun Throwable.toUiError(): UiError =
    (this as? AppException)?.error ?: UiError(
        ErrorKind.Unknown, "加载失败", message?.takeIf { it.isNotBlank() } ?: "出了点问题，请重试。",
        code = javaClass.simpleName, retryable = true,
    )
