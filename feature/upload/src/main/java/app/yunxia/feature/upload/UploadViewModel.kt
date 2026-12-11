package app.yunxia.feature.upload

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.yunxia.core.data.AppException
import app.yunxia.core.data.ConflictPolicy
import app.yunxia.core.data.LinkFormat
import app.yunxia.core.data.Location
import app.yunxia.core.data.NamingRule
import app.yunxia.core.data.ObjectRepository
import app.yunxia.core.data.SettingsRepository
import app.yunxia.core.data.TransferRepository
import app.yunxia.core.data.UploadItem
import app.yunxia.core.data.UploadOptions
import app.yunxia.core.oss.StorageClass
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** State of the 「新建文件夹」 dialog. */
data class NewFolderState(val name: String = "", val busy: Boolean = false, val error: String? = null)

data class UploadUiState(
    val target: Location,
    /** Files handed in by the share sheet (minus the ones the user removed). Empty in picker mode. */
    val incoming: List<UploadItem> = emptyList(),
    /** True when the sheet was opened with files; the source tiles are replaced by the file list. */
    val shareMode: Boolean = false,
    val options: UploadOptions = UploadOptions(),
    val submitting: Boolean = false,
    val newFolder: NewFolderState? = null,
) {
    val incomingBytes: Long get() = incoming.sumOf { it.size.coerceAtLeast(0) }
}

/** One-shot results the sheet host turns into a Toast and callbacks. */
sealed interface UploadEvent {
    data class Started(val count: Int) : UploadEvent
    data class FolderCreated(val location: Location) : UploadEvent
    data class Failed(val message: String) : UploadEvent
    data object Dismiss : UploadEvent
}

class UploadViewModel(
    private val objects: ObjectRepository,
    private val transfers: TransferRepository,
    private val settings: SettingsRepository,
    target: Location,
    preselected: List<UploadItem>,
) : ViewModel() {

    private val shareMode = preselected.isNotEmpty()
    private val targetFlow = MutableStateFlow(target)
    private val incoming = MutableStateFlow(preselected)
    private val submitting = MutableStateFlow(false)
    private val newFolder = MutableStateFlow<NewFolderState?>(null)

    val uiState: StateFlow<UploadUiState> = combine(
        targetFlow, incoming, settings.settings.map { it.uploadOptions }, submitting, newFolder,
    ) { t, files, options, busy, folder ->
        UploadUiState(t, files, shareMode, options, busy, folder)
    }.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000),
        UploadUiState(target, preselected, shareMode, settings.settings.value.uploadOptions),
    )

    private val _events = Channel<UploadEvent>(Channel.BUFFERED)
    val events: Flow<UploadEvent> = _events.receiveAsFlow()

    fun setTarget(location: Location) {
        targetFlow.value = location
    }

    // ----- options (persisted to settings) -----

    private fun updateOptions(transform: (UploadOptions) -> UploadOptions) {
        viewModelScope.launch {
            try {
                settings.update { it.copy(uploadOptions = transform(it.uploadOptions)) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Persisting is best effort; the choice still applies to this upload through the options below.
            }
        }
    }

    fun setNaming(rule: NamingRule) = updateOptions { it.copy(naming = rule) }
    fun setConflict(policy: ConflictPolicy) = updateOptions { it.copy(conflict = policy) }
    fun setStorageClass(storageClass: StorageClass) = updateOptions { it.copy(storageClass = storageClass) }
    fun setCompressImages(on: Boolean) = updateOptions { it.copy(compressImages = on) }
    fun setCopyLinkFormat(format: LinkFormat?) = updateOptions { it.copy(copyLinkFormat = format) }

    // ----- incoming files -----

    fun removeIncoming(uri: String) {
        incoming.value = incoming.value.filterNot { it.uri == uri }
        if (incoming.value.isEmpty()) _events.trySend(UploadEvent.Dismiss)
    }

    /** Starts uploading [items] (picked, captured or shared) with the persisted options. */
    fun submit(items: List<UploadItem> = incoming.value) {
        if (items.isEmpty() || submitting.value) return
        submitting.value = true
        viewModelScope.launch {
            try {
                transfers.enqueueUploads(items, targetFlow.value, uiState.value.options)
                _events.send(UploadEvent.Started(items.size))
            } catch (e: CancellationException) {
                throw e
            } catch (e: AppException) {
                _events.send(UploadEvent.Failed("${e.error.title}：${e.error.message}"))
            } catch (e: Exception) {
                _events.send(UploadEvent.Failed("没能开始上传，请稍后重试"))
            } finally {
                submitting.value = false
            }
        }
    }

    // ----- new folder -----

    fun openNewFolder() {
        newFolder.value = NewFolderState()
    }

    fun closeNewFolder() {
        newFolder.value = null
    }

    fun setFolderName(name: String) {
        newFolder.value = NewFolderState(name = name)
    }

    fun createFolder() {
        val dialog = newFolder.value ?: return
        if (dialog.busy) return
        val problem = validateFolderName(dialog.name)
        if (problem != null) {
            newFolder.value = dialog.copy(error = problem)
            return
        }
        newFolder.value = dialog.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                val created = objects.createFolder(targetFlow.value, dialog.name.trim())
                newFolder.value = null
                _events.send(UploadEvent.FolderCreated(created))
            } catch (e: CancellationException) {
                throw e
            } catch (e: AppException) {
                newFolder.value = dialog.copy(busy = false, error = "${e.error.title}：${e.error.message}")
            } catch (e: Exception) {
                newFolder.value = dialog.copy(busy = false, error = "没能创建文件夹，请稍后重试")
            }
        }
    }
}
