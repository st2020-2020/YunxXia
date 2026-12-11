package app.yunxia.feature.upload

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.yunxia.core.data.LocalDataGraph
import app.yunxia.core.data.Location
import app.yunxia.core.data.UploadItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Modal bottom sheet: target folder, sources (photos & videos / files / camera / new folder),
 * naming rule, conflict policy, storage class, compression, link format.
 * [preselected] is non-empty when opened from the system share sheet: the sources row is replaced by
 * the list of incoming files and an "上传" button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UploadSheet(
    target: Location,
    preselected: List<UploadItem>,
    onDismiss: () -> Unit,
    onChangeTarget: () -> Unit,
    onFolderCreated: (Location) -> Unit,
) {
    val graph = LocalDataGraph.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // A fresh ViewModel per time the sheet opens; the target follows the caller via setTarget below.
    val instanceKey = rememberSaveable { UUID.randomUUID().toString() }
    val vm: UploadViewModel = viewModel(key = "upload-$instanceKey") {
        UploadViewModel(graph.objects, graph.transfers, graph.settings, target, preselected)
    }
    val state by vm.uiState.collectAsStateWithLifecycle()
    val currentDismiss by rememberUpdatedState(onDismiss)
    val currentChangeTarget by rememberUpdatedState(onChangeTarget)
    val currentFolderCreated by rememberUpdatedState(onFolderCreated)
    LaunchedEffect(target) { vm.setTarget(target) }

    fun submitUris(uris: List<Uri>, persistable: Boolean) {
        if (uris.isEmpty()) return
        scope.launch {
            val items = withContext(Dispatchers.IO) {
                uris.map { UploadItemResolver.resolve(context, it, persistable) }
            }
            vm.submit(items)
        }
    }

    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) {
        submitUris(it, persistable = false)
    }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        submitUris(it, persistable = true)
    }
    var cameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val path = cameraPath
        val uri = cameraUri
        cameraPath = null
        cameraUri = null
        if (path != null && uri != null) {
            val file = File(path)
            if (saved && file.length() > 0) {
                vm.submit(listOf(UploadItemResolver.cameraItem(file, Uri.parse(uri))))
            } else {
                file.delete()
            }
        }
    }

    LaunchedEffect(vm) {
        vm.events.collect { event ->
            when (event) {
                is UploadEvent.Started -> {
                    Toast.makeText(context, "已开始上传 ${event.count} 个文件", Toast.LENGTH_SHORT).show()
                    currentDismiss()
                }
                is UploadEvent.FolderCreated -> {
                    currentFolderCreated(event.location)
                    currentDismiss()
                }
                is UploadEvent.Failed -> Toast.makeText(context, event.message, Toast.LENGTH_LONG).show()
                UploadEvent.Dismiss -> currentDismiss()
            }
        }
    }

    val actions = remember(vm) {
        UploadActions(
            onChangeTarget = { currentChangeTarget() },
            onPickMedia = {
                pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            },
            onPickFiles = { pickFiles.launch(arrayOf("*/*")) },
            onTakePhoto = {
                val (file, uri) = UploadItemResolver.newCameraTarget(context)
                cameraPath = file.absolutePath
                cameraUri = uri.toString()
                takePicture.launch(uri)
            },
            onNewFolder = vm::openNewFolder,
            onNaming = vm::setNaming,
            onConflict = vm::setConflict,
            onStorage = vm::setStorageClass,
            onCompress = vm::setCompressImages,
            onCopyFormat = vm::setCopyLinkFormat,
            onRemoveIncoming = vm::removeIncoming,
            onSubmit = { vm.submit() },
            onFolderName = vm::setFolderName,
            onFolderConfirm = vm::createFolder,
            onFolderDismiss = vm::closeNewFolder,
        )
    }

    val now = remember { System.currentTimeMillis() }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        UploadSheetContent(state, actions, now)
    }
}
