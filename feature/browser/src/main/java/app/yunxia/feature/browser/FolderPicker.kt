package app.yunxia.feature.browser

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.yunxia.core.data.AppException
import app.yunxia.core.data.BucketRepository
import app.yunxia.core.data.BucketSummary
import app.yunxia.core.data.FileItem
import app.yunxia.core.data.LocalDataGraph
import app.yunxia.core.data.Location
import app.yunxia.core.data.ObjectRepository
import app.yunxia.core.data.UiError
import app.yunxia.core.designsystem.component.Breadcrumbs
import app.yunxia.core.designsystem.component.EmptyState
import app.yunxia.core.designsystem.component.ErrorPanel
import app.yunxia.core.designsystem.component.RegionHeader
import app.yunxia.core.designsystem.component.SkeletonRow
import app.yunxia.core.designsystem.component.YxAction
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.designsystem.theme.YunxiaTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PickerUiState(
    /** Null shows the bucket list. */
    val location: Location? = null,
    val buckets: List<BucketSummary> = emptyList(),
    val bucketsLoading: Boolean = false,
    val folders: List<FileItem.Folder> = emptyList(),
    val hasMore: Boolean = false,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: UiError? = null,
    val newFolderOpen: Boolean = false,
    val message: String? = null,
)

class FolderPickerViewModel(
    initial: Location?,
    private val objects: ObjectRepository,
    private val bucketRepo: BucketRepository,
) : ViewModel() {

    private data class Local(
        val location: Location?,
        val folders: List<FileItem.Folder> = emptyList(),
        val token: String? = null,
        val loading: Boolean = false,
        val loadingMore: Boolean = false,
        val error: UiError? = null,
        val newFolderOpen: Boolean = false,
        val message: String? = null,
    )

    private val local = MutableStateFlow(Local(initial))
    private var generation = 0

    val uiState: StateFlow<PickerUiState> = combine(local, bucketRepo.buckets, bucketRepo.loading) { l, b, bl ->
        PickerUiState(
            location = l.location, buckets = b, bucketsLoading = bl && b.isEmpty(),
            folders = l.folders, hasMore = l.token != null, loading = l.loading, loadingMore = l.loadingMore,
            error = l.error, newFolderOpen = l.newFolderOpen, message = l.message,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PickerUiState(location = initial))

    init {
        if (initial != null) load(initial) else viewModelScope.launch {
            if (bucketRepo.buckets.value.isEmpty()) {
                try { bucketRepo.refresh() } catch (e: CancellationException) { throw e } catch (_: Exception) {}
            }
        }
    }

    fun open(location: Location?) {
        local.update { it.copy(location = location, folders = emptyList(), token = null, error = null) }
        if (location != null) load(location)
    }

    fun up() {
        val loc = local.value.location ?: return
        open(loc.parent)
    }

    fun retry() { local.value.location?.let { load(it) } }

    private fun load(location: Location) {
        val gen = ++generation
        viewModelScope.launch {
            local.update { it.copy(loading = true, error = null, folders = emptyList(), token = null) }
            try {
                var page = objects.listPage(location)
                var folders = page.items.filterIsInstance<FileItem.Folder>()
                // A page can hold only files; keep fetching a little so the picker is not misleadingly empty.
                var guard = 0
                while (folders.isEmpty() && page.nextToken != null && guard++ < 5) {
                    page = objects.listPage(location, page.nextToken)
                    folders = page.items.filterIsInstance<FileItem.Folder>()
                }
                if (gen == generation) local.update { it.copy(folders = folders, token = page.nextToken, loading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == generation) local.update { it.copy(loading = false, error = e.toUi()) }
            }
        }
    }

    fun loadMore() {
        val s = local.value
        val loc = s.location ?: return
        val token = s.token ?: return
        if (s.loadingMore || s.loading) return
        val gen = generation
        viewModelScope.launch {
            local.update { it.copy(loadingMore = true) }
            try {
                val page = objects.listPage(loc, token)
                if (gen == generation) {
                    local.update { it.copy(folders = it.folders + page.items.filterIsInstance<FileItem.Folder>(), token = page.nextToken, loadingMore = false) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(loadingMore = false, message = e.toUi().title) }
            }
        }
    }

    fun showNewFolder(open: Boolean) = local.update { it.copy(newFolderOpen = open) }
    fun messageShown() = local.update { it.copy(message = null) }

    fun createFolder(name: String) {
        val loc = local.value.location ?: return
        local.update { it.copy(newFolderOpen = false) }
        viewModelScope.launch {
            try {
                val created = objects.createFolder(loc, name.trim())
                open(created)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(message = e.toUi().title) }
            }
        }
    }

    private fun Throwable.toUi(): UiError = (this as? AppException)?.error ?: UiError(
        kind = app.yunxia.core.data.ErrorKind.Unknown, title = "操作失败", message = message ?: "请重试", retryable = true,
    )
}

@Composable
internal fun FolderPickerRoute(
    title: String,
    initial: Location?,
    onPick: (Location) -> Unit,
    onDismiss: () -> Unit,
) {
    val graph = LocalDataGraph.current
    val vm: FolderPickerViewModel = viewModel(key = "picker:$title:${initial?.ossPath}") {
        FolderPickerViewModel(initial, graph.objects, graph.buckets)
    }
    val state by vm.uiState.collectAsStateWithLifecycle()
    FolderPickerContent(
        title = title, state = state,
        onOpen = vm::open, onUp = vm::up, onRetry = vm::retry, onLoadMore = vm::loadMore,
        onNewFolder = { vm.showNewFolder(true) }, onNewFolderDismiss = { vm.showNewFolder(false) },
        onCreateFolder = vm::createFolder, onMessageShown = vm::messageShown,
        onPick = onPick, onDismiss = onDismiss,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FolderPickerContent(
    title: String,
    state: PickerUiState,
    onOpen: (Location?) -> Unit = {},
    onUp: () -> Unit = {},
    onRetry: () -> Unit = {},
    onLoadMore: () -> Unit = {},
    onNewFolder: () -> Unit = {},
    onNewFolderDismiss: () -> Unit = {},
    onCreateFolder: (String) -> Unit = {},
    onMessageShown: () -> Unit = {},
    onPick: (Location) -> Unit = {},
    onDismiss: () -> Unit = {},
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            val snackbar = remember { SnackbarHostState() }
            LaunchedEffect(state.message) {
                state.message?.let { snackbar.showSnackbar(it); onMessageShown() }
            }
            val loc = state.location
            Scaffold(
                containerColor = MaterialTheme.colorScheme.surface,
                snackbarHost = { SnackbarHost(snackbar) },
                topBar = {
                    TopAppBar(
                        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        navigationIcon = {
                            if (loc != null) IconButton(onClick = onUp) { Icon(YunxiaIcons.Back, "上一级") }
                            else IconButton(onClick = onDismiss) { Icon(YunxiaIcons.Close, "关闭") }
                        },
                        actions = {
                            if (loc != null) IconButton(onClick = onDismiss) { Icon(YunxiaIcons.Close, "关闭") }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                    )
                },
                bottomBar = {
                    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 3.dp) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                loc?.ossPath ?: "先选择一个 Bucket",
                                style = YunxiaTheme.mono, color = YunxiaTheme.colors.mutedText,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                OutlinedButton(onClick = onNewFolder, enabled = loc != null) {
                                    Icon(YunxiaIcons.FolderPlus, null, Modifier.size(18.dp))
                                    Text("新建文件夹", Modifier.padding(start = 8.dp))
                                }
                                Button(onClick = { loc?.let(onPick) }, enabled = loc != null, modifier = Modifier.weight(1f)) {
                                    Text("选择此文件夹")
                                }
                            }
                        }
                    }
                },
            ) { padding ->
                Column(Modifier.padding(padding).fillMaxSize()) {
                    if (loc != null) {
                        val crumbs = loc.crumbs
                        Breadcrumbs(
                            items = crumbs.mapIndexed { i, l -> if (i == 0) l.bucket.name else l.displayName },
                            onClick = { onOpen(crumbs[it]) },
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    }
                    PickerList(state, onOpen, onRetry, onLoadMore, onNewFolder)
                }
            }
            if (state.newFolderOpen) {
                NameDialog(
                    title = "新建文件夹", initial = "", confirmText = "新建", label = "文件夹名称",
                    selectBaseName = false, current = null,
                    onConfirm = onCreateFolder, onDismiss = onNewFolderDismiss,
                )
            }
        }
    }
}

@Composable
private fun PickerList(
    state: PickerUiState,
    onOpen: (Location?) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onNewFolder: () -> Unit,
) {
    val loc = state.location
    val listState: LazyListState = rememberLazyListState()
    if (loc == null) {
        if (state.bucketsLoading) { SkeletonRow(count = 5); return }
        if (state.buckets.isEmpty()) {
            EmptyState(YunxiaIcons.Bucket, "没有可选的 Bucket", "当前账号下没有 Bucket，请先在「存储」页添加或检查权限。")
            return
        }
        val groups = remember(state.buckets) { groupBuckets(state.buckets, BucketSort.Name) }
        LazyColumn(Modifier.fillMaxSize(), state = listState) {
            groups.forEach { g ->
                item(key = "r-" + g.region) { RegionHeader(g.title) }
                items(g.buckets, key = { it.ref.region + "/" + it.ref.name }) { b ->
                    BucketRow(b, onClick = { onOpen(Location(b.ref)) })
                }
            }
        }
        return
    }
    PrefetchOnScroll(
        snapshot = { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index to listState.layoutInfo.totalItemsCount },
        enabled = state.hasMore,
        onNearEnd = onLoadMore,
    )
    when {
        state.loading -> SkeletonRow(count = 5)
        state.error != null -> ErrorPanel(
            title = state.error.title, message = state.error.message, code = state.error.code,
            requestId = state.error.requestId, icon = YunxiaIcons.Warning,
            primaryAction = YxAction("重试") { onRetry() },
        )
        state.folders.isEmpty() -> EmptyState(
            YunxiaIcons.Folder, "这里还没有子文件夹", "可以直接选择此文件夹，或者新建一个。",
            action = YxAction("新建文件夹") { onNewFolder() },
        )
        else -> LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 16.dp)) {
            items(state.folders, key = { it.location.prefix }) { f ->
                FolderRow(f, selected = false, selectionMode = false, onClick = { onOpen(f.location) })
            }
            if (state.hasMore || state.loadingMore) item(key = "footer") { LoadingFooter() }
        }
    }
}
