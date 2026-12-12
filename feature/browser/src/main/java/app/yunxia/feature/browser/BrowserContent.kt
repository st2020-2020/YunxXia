package app.yunxia.feature.browser

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.FileItem
import app.yunxia.core.data.Location
import app.yunxia.core.data.SortField
import app.yunxia.core.data.SortOrder
import app.yunxia.core.data.TransferTask
import app.yunxia.core.designsystem.LocalAppChrome
import app.yunxia.core.designsystem.component.Breadcrumbs
import app.yunxia.core.designsystem.component.ChoiceChipRow
import app.yunxia.core.designsystem.component.EmptyState
import app.yunxia.core.designsystem.component.ErrorPanel
import app.yunxia.core.designsystem.component.GalleryHeader
import app.yunxia.core.designsystem.component.GalleryTab
import app.yunxia.core.designsystem.component.InfoBanner
import app.yunxia.core.designsystem.component.SkeletonRow
import app.yunxia.core.designsystem.component.YxAction
import app.yunxia.core.designsystem.format.formatBytes
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.designsystem.theme.YunxiaTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** Every callback the browser UI can raise; defaults are no-ops so previews stay trivial. */
class BrowserActions(
    val onBack: () -> Unit = {},
    val onNavigate: (Location) -> Unit = {},
    val onOpenPreview: (FileItem.File) -> Unit = {},
    val onShareLink: (FileItem.File) -> Unit = {},
    val onUpload: () -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onLoadMore: () -> Unit = {},
    val onLoadAll: () -> Unit = {},
    val onSetFilter: (TypeFilter) -> Unit = {},
    val onSetSort: (SortOrder) -> Unit = {},
    val onSetViewMode: (ViewMode) -> Unit = {},
    val onSearchActive: (Boolean) -> Unit = {},
    val onQuery: (String) -> Unit = {},
    val onToggleSelection: (String) -> Unit = {},
    val onSetSelection: (Set<String>) -> Unit = {},
    val onClearSelection: () -> Unit = {},
    val onToggleSelectAll: () -> Unit = {},
    val onOpenDetail: (FileItem.File) -> Unit = {},
    val onCloseDetail: () -> Unit = {},
    val onRetryDetail: () -> Unit = {},
    val onShowNewFolder: () -> Unit = {},
    val onCreateFolder: (String) -> Unit = {},
    val onShowRename: (FileItem.File) -> Unit = {},
    val onRename: (FileItem.File, String) -> Unit = { _, _ -> },
    val onDeleteSelection: () -> Unit = {},
    val onDelete: (List<FileItem>) -> Unit = {},
    val onConfirmDelete: () -> Unit = {},
    val onDownloadSelection: () -> Unit = {},
    val onDownload: (FileItem.File) -> Unit = {},
    val onConfirmDownload: (wifiOnly: Boolean) -> Unit = {},
    val onCopyLinksSelection: () -> Unit = {},
    val onCopyLink: (FileItem.File) -> Unit = {},
    val onCopyPath: (FileItem.File) -> Unit = {},
    val onPick: (move: Boolean, items: List<FileItem>) -> Unit = { _, _ -> },
    val onPickSelection: (move: Boolean) -> Unit = {},
    val onTargetPicked: (Location) -> Unit = {},
    val onDismissDialog: () -> Unit = {},
    val onToggleFavorite: (Location) -> Unit = {},
    val onToggleFileFavorite: (String) -> Unit = {},
    val onOpenFavoriteFile: (String) -> Unit = {},
    val onPauseResume: (TransferTask) -> Unit = {},
    val onOpenRamConsole: () -> Unit = {},
)

private fun defaultOrder(field: SortField) = SortOrder(field, ascending = field == SortField.Name)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowserContent(
    state: BrowserUiState,
    actions: BrowserActions,
    thumbnails: ThumbnailSource?,
    snackbarHostState: SnackbarHostState,
    home: StorageHome? = null,
    modifier: Modifier = Modifier,
) {
    val chrome = LocalAppChrome.current
    LaunchedEffect(state.selectionMode) { chrome.bottomBarHidden = state.selectionMode }
    DisposableEffect(Unit) { onDispose { chrome.bottomBarHidden = false } }

    BackHandler(enabled = state.selectionMode || state.searchActive) {
        if (state.selectionMode) actions.onClearSelection() else actions.onSearchActive(false)
    }

    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val dragState = remember { DragSelectState() }
    var pathEditOpen by remember { mutableStateOf(false) }
    val now = remember { System.currentTimeMillis() }

    var shortcuts by rememberSaveable { mutableStateOf(false) }
    val compact = LocalConfiguration.current.screenHeightDp < 510
    val showHome = home != null && !state.searchActive && !state.selectionMode
    val showingFavorites = showHome && shortcuts
    BackHandler(enabled = showingFavorites) { shortcuts = false }

    LaunchedEffect(dragState, state.viewMode) {
        snapshotFlow { dragState.edgeSpeed }.collectLatest { speed ->
            while (speed != 0f) {
                if (state.viewMode == ViewMode.List) listState.scrollBy(speed) else gridState.scrollBy(speed)
                dragState.reselect()
                delay(16)
            }
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            when {
                state.selectionMode -> SelectionTopBar(state, actions)
                state.searchActive -> SearchTopBar(state, actions)
                home != null && compact -> Row(
                    Modifier.fillMaxWidth().windowInsetsPaddingTop().heightIn(min = 52.dp).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) { SpaceHero(home, 0.dp) }
                    IconButton(onClick = { actions.onSearchActive(true) }) { Icon(YunxiaIcons.Search, "搜索当前空间") }
                    AddMenu(actions)
                }
                home != null -> GalleryHeader("云匣", Modifier.windowInsetsPaddingTop()) {
                    IconButton(onClick = { actions.onSearchActive(true) }) { Icon(YunxiaIcons.Search, "搜索当前空间") }
                    AddMenu(actions)
                }
                else -> NormalTopBar(state, actions)
            }
        },
        bottomBar = {
            if (state.selectionMode) SelectionActionBar(state, actions)
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0),
    ) { padding ->
        BoxWithConstraints(Modifier.padding(padding).fillMaxSize()) {
            val density = LocalDensity.current
            val maxArt = if (compact || maxHeight < 348.dp) 0.dp
                else ((maxHeight - 330.dp) * .7f).coerceIn(84.dp, 193.dp)
            val limit = with(density) { maxArt.toPx() }
            // Keep the space selector reachable while giving long directories room to scroll.
            var collapsed by remember(limit) { mutableFloatStateOf(0f) }
            val collapse = remember(limit) {
                object : NestedScrollConnection {
                    private fun move(dy: Float): Offset {
                        val before = collapsed
                        collapsed = (before - dy).coerceIn(0f, limit)
                        return Offset(0f, before - collapsed)
                    }
                    override fun onPreScroll(available: Offset, source: NestedScrollSource) =
                        if (available.y < 0) move(available.y) else Offset.Zero
                    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
                        if (available.y > 0) move(available.y) else Offset.Zero
                }
            }
            Column(Modifier.fillMaxSize()) {
                if (showHome) {
                    if (!compact) SpaceHero(home, with(density) { (limit - collapsed).toDp() })
                    home.error?.let { InfoBanner(YunxiaIcons.Warning, it, action = YxAction("重试", home.onRefresh)) }
                } else if (!state.searchActive && !state.selectionMode) {
                    val crumbs = state.location.crumbs
                    Breadcrumbs(
                        items = crumbs.mapIndexed { i, l -> if (i == 0) l.bucket.name else l.displayName },
                        onClick = { i -> if (i < crumbs.lastIndex) actions.onNavigate(crumbs[i]) },
                        onLongClick = { pathEditOpen = true },
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
                if (!state.selectionMode) FilterBar(state, actions, showHome, showingFavorites) {
                    shortcuts = it
                    collapsed = 0f
                }
                if (!showingFavorites && showPartialSortHint(state.sort, state.hasMore) && !state.initialLoading) {
                    InfoBanner(
                        icon = YunxiaIcons.Info,
                        text = partialSortHint(state.sort, state.loadedCount),
                        tone = app.yunxia.core.designsystem.component.BadgeTone.Neutral,
                        action = YxAction(if (state.loadingAll) "加载中…" else "加载全部") { if (!state.loadingAll) actions.onLoadAll() },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                PullToRefreshBox(
                    isRefreshing = state.refreshing,
                    onRefresh = { actions.onRefresh(); home?.onRefresh?.invoke() },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    // Expand the header before handing leftover downward motion to pull-to-refresh.
                    Box(Modifier.fillMaxSize().then(if (showHome) Modifier.nestedScroll(collapse) else Modifier)) {
                        if (showingFavorites) {
                            ShortcutList(home, actions) { shortcuts = false }
                        } else BrowserBody(state, actions, thumbnails, listState, gridState, dragState, now)
                    }
                }
            }
        }
    }

    BrowserOverlays(state, actions, thumbnails)
    if (pathEditOpen) {
        PathEditDialog(
            location = state.location,
            onDismiss = { pathEditOpen = false },
            onGo = { pathEditOpen = false; actions.onNavigate(it) },
        )
    }
}

@Composable
private fun BrowserBody(
    state: BrowserUiState,
    actions: BrowserActions,
    thumbnails: ThumbnailSource?,
    listState: LazyListState,
    gridState: LazyGridState,
    dragState: DragSelectState,
    now: Long,
) {
    val density = LocalDensity.current
    val listThumbPx = remember(density) { (44 * density.density).toInt() }
    val gridThumbPx = remember(density, state.gridColumns) {
        // Round up to a multiple of 64 so the same cache key serves nearby cell sizes.
        val cell = (density.density * 360f / state.gridColumns).toInt()
        ((cell + 63) / 64) * 64
    }
    val thumbs = if (state.showThumbnails) thumbnails else null
    val q = state.query.trim()

    val showSkeleton = state.initialLoading || (state.searchActive && state.searching && state.items.isEmpty())
    when {
        showSkeleton -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { SkeletonRow(count = 9) }
        state.error != null && state.items.isEmpty() && !state.searchActive -> Box(Modifier.fillMaxSize()) {
            val e = state.error
            ErrorPanel(
                title = e.title,
                message = e.message,
                code = e.code,
                requestId = e.requestId,
                codeBlock = e.suggestedPolicy,
                primaryAction = YxAction("重试") { actions.onRefresh() },
                secondaryAction = if (e.kind == ErrorKind.AccessDenied) YxAction("打开 RAM 控制台") { actions.onOpenRamConsole() } else null,
                icon = if (e.kind == ErrorKind.AccessDenied) YunxiaIcons.Lock else YunxiaIcons.Warning,
            )
        }
        state.searchActive && q.isEmpty() -> ScrollableCenter {
            EmptyState(
                YunxiaIcons.Search, "搜索「${state.location.displayName}」",
                "输入文件名开头的几个字，会在这个文件夹和它的子文件夹里查找。",
            )
        }
        state.searchActive && state.items.isEmpty() -> ScrollableCenter {
            EmptyState(YunxiaIcons.Search, "没有找到「$q」", "试试文件名开头的几个字，搜索只匹配文件名的开头。")
        }
        state.items.isEmpty() && state.uploads.isEmpty() -> ScrollableCenter {
            if (state.filter != TypeFilter.All) {
                EmptyState(
                    YunxiaIcons.Filter, "没有${state.filter.label}",
                    "这个文件夹里没有符合条件的${if (state.hasMore) "已加载" else ""}文件。",
                    action = YxAction("显示全部") { actions.onSetFilter(TypeFilter.All) },
                )
            } else {
                EmptyState(
                    YunxiaIcons.Folder, "这个文件夹是空的", "上传文件，或新建一个文件夹开始整理。",
                    action = YxAction("上传文件") { actions.onUpload() },
                )
            }
        }
        state.viewMode == ViewMode.List -> FileList(state, actions, thumbs, listThumbPx, listState, dragState)
        else -> FileGrid(state, actions, thumbs, gridThumbPx, gridState, dragState, now)
    }
}

@Composable
internal fun ScrollableCenter(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) { content() }
}

private fun isSelectableKey(key: Any?): String? = (key as? String)?.takeIf { it.startsWith("d:") || it.startsWith("f:") }

@Composable
private fun FileList(
    state: BrowserUiState,
    actions: BrowserActions,
    thumbnails: ThumbnailSource?,
    thumbPx: Int,
    listState: LazyListState,
    dragState: DragSelectState,
) {
    PrefetchOnScroll(
        snapshot = { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index to listState.layoutInfo.totalItemsCount },
        enabled = state.hasMore,
        onNearEnd = actions.onLoadMore,
    )
    val orderedKeys = { state.items.map { it.selectionKey() } }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().dragSelect(
            state = dragState,
            keyAt = { pos ->
                listState.layoutInfo.visibleItemsInfo
                    .firstOrNull { pos.y >= it.offset && pos.y < it.offset + it.size }
                    ?.let { isSelectableKey(it.key) }
            },
            orderedKeys = orderedKeys,
            currentSelection = { state.selection },
            onSelectionChange = actions.onSetSelection,
        ),
        contentPadding = PaddingValues(bottom = 12.dp),
    ) {
        items(state.uploads, key = { "u:" + it.id }) { task ->
            UploadRow(task, onPauseResume = { actions.onPauseResume(task) })
        }
        items(state.items, key = { it.selectionKey() }) { item ->
            val key = item.selectionKey()
            val selected = key in state.selection
            val click = {
                if (!dragState.suppressClicks) {
                    if (state.selectionMode) actions.onToggleSelection(key)
                    else when (item) {
                        is FileItem.Folder -> actions.onNavigate(item.location)
                        is FileItem.File -> if (isPreviewable(item)) actions.onOpenPreview(item) else actions.onOpenDetail(item)
                    }
                }
            }
            when (item) {
                is FileItem.Folder -> FolderRow(
                    item, selected, state.selectionMode, click,
                    favorite = item.location in state.favoriteLocations,
                    onFavorite = { actions.onToggleFavorite(item.location) },
                    subtitle = if (state.searchActive) item.location.prefix.removePrefix(state.location.prefix).trimEnd('/').substringBeforeLast('/', "").takeIf { it.isNotEmpty() } else null,
                )
                is FileItem.File -> FileRow(
                    file = item, thumbnails = thumbnails, thumbPx = thumbPx,
                    selected = selected, selectionMode = state.selectionMode,
                    onClick = click, onMore = { actions.onOpenDetail(item) },
                    parentPath = if (state.searchActive) item.key.removePrefix(state.location.prefix).substringBeforeLast('/', "").takeIf { it.isNotEmpty() }?.let { "$it/" } else null,
                )
            }
        }
        if (state.loadingMore || state.hasMore) {
            item(key = "footer") { LoadingFooter() }
        }
    }
}

@Composable
private fun FileGrid(
    state: BrowserUiState,
    actions: BrowserActions,
    thumbnails: ThumbnailSource?,
    thumbPx: Int,
    gridState: LazyGridState,
    dragState: DragSelectState,
    now: Long,
) {
    PrefetchOnScroll(
        snapshot = { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index to gridState.layoutInfo.totalItemsCount },
        enabled = state.hasMore,
        onNearEnd = actions.onLoadMore,
    )
    val densityForGrid = LocalDensity.current.fontScale
    val sections = remember(state.items, state.sort) { buildSections(state.items, state.sort, now) }
    LazyVerticalGrid(
        columns = GridCells.Fixed(if (densityForGrid > 1.25f) minOf(2, state.gridColumns) else state.gridColumns),
        state = gridState,
        modifier = Modifier.fillMaxSize().dragSelect(
            state = dragState,
            keyAt = { pos ->
                gridState.layoutInfo.visibleItemsInfo.firstOrNull { cell ->
                    pos.x >= cell.offset.x && pos.x < cell.offset.x + cell.size.width &&
                        pos.y >= cell.offset.y && pos.y < cell.offset.y + cell.size.height
                }?.let { isSelectableKey(it.key) }
            },
            orderedKeys = { state.items.map { it.selectionKey() } },
            currentSelection = { state.selection },
            onSelectionChange = actions.onSetSelection,
        ),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 12.dp),
    ) {
        gridItems(state.uploads, key = { "u:" + it.id }, span = { GridItemSpan(maxLineSpan) }) { task ->
            UploadRow(task, onPauseResume = { actions.onPauseResume(task) })
        }
        sections.forEach { section ->
            if (state.sort.field == SortField.Modified) item(key = section.key, span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    section.title, style = MaterialTheme.typography.titleSmall, color = YunxiaTheme.colors.mutedText,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
            gridItems(section.items, key = { it.selectionKey() }) { item ->
                val key = item.selectionKey()
                GridCell(
                    actions = actions, favorite = item is FileItem.Folder && item.location in state.favoriteLocations,
                    item = item, thumbnails = thumbnails, thumbPx = thumbPx,
                    selected = key in state.selection, selectionMode = state.selectionMode,
                    onClick = {
                        if (!dragState.suppressClicks) {
                            if (state.selectionMode) actions.onToggleSelection(key)
                            else when (item) {
                                is FileItem.Folder -> actions.onNavigate(item.location)
                                is FileItem.File -> if (isPreviewable(item)) actions.onOpenPreview(item) else actions.onOpenDetail(item)
                            }
                        }
                    },
                )
            }
        }
        if (state.loadingMore || state.hasMore) {
            item(key = "footer", span = { GridItemSpan(maxLineSpan) }) { LoadingFooter() }
        }
    }
}

@Composable
internal fun PrefetchOnScroll(snapshot: () -> Pair<Int?, Int>, enabled: Boolean, onNearEnd: () -> Unit) {
    if (!enabled) return
    LaunchedEffect(enabled) {
        snapshotFlow(snapshot).collect { (last, total) ->
            if (last != null && total > 0 && last >= total - 12) onNearEnd()
        }
    }
}

@Composable
internal fun LoadingFooter() {
    Box(Modifier.fillMaxWidth().height(56.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
    }
}

internal fun isPreviewable(file: FileItem.File): Boolean = when (file.kind) {
    app.yunxia.core.data.FileKind.Image, app.yunxia.core.data.FileKind.Video, app.yunxia.core.data.FileKind.Audio,
    app.yunxia.core.data.FileKind.Pdf, app.yunxia.core.data.FileKind.Text -> true
    else -> false
}

// ---------- Bars ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NormalTopBar(state: BrowserUiState, actions: BrowserActions) {
    var menu by remember { mutableStateOf(false) }
    TopAppBar(
        title = { Text(state.location.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            IconButton(onClick = actions.onBack) { Icon(YunxiaIcons.Back, "返回") }
        },
        actions = {
            IconButton(onClick = { actions.onSearchActive(true) }) { Icon(YunxiaIcons.Search, "在文件夹内搜索") }
            AddMenu(actions)
            Box {
                IconButton(onClick = { menu = true }) { Icon(YunxiaIcons.More, "更多") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("新建文件夹") },
                        leadingIcon = { Icon(YunxiaIcons.FolderPlus, null) },
                        onClick = { menu = false; actions.onShowNewFolder() },
                    )
                    DropdownMenuItem(
                        text = { Text("刷新") },
                        leadingIcon = { Icon(YunxiaIcons.Refresh, null) },
                        onClick = { menu = false; actions.onRefresh() },
                    )
                    DropdownMenuItem(
                        text = { Text(if (state.isFavorite) "取消常用" else "收藏此文件夹") },
                        leadingIcon = { Icon(YunxiaIcons.Star, null) },
                        onClick = { menu = false; actions.onToggleFavorite(state.location) },
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionTopBar(state: BrowserUiState, actions: BrowserActions) {
    val allSelected = state.items.isNotEmpty() && state.selection.containsAll(state.items.map { it.selectionKey() })
    TopAppBar(
        title = {
            Column {
                Text("已选 ${state.selection.size} 项", style = MaterialTheme.typography.titleMedium)
                Text("共 ${formatBytes(state.selectedBytes)}", style = MaterialTheme.typography.bodySmall, color = YunxiaTheme.colors.mutedText)
            }
        },
        navigationIcon = { IconButton(onClick = actions.onClearSelection) { Icon(YunxiaIcons.Close, "退出多选") } },
        actions = {
            IconButton(onClick = actions.onToggleSelectAll) {
                Icon(YunxiaIcons.SelectAll, if (allSelected) "取消全选" else "全选")
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchTopBar(state: BrowserUiState, actions: BrowserActions) {
    Box(Modifier.background(MaterialTheme.colorScheme.surface).windowInsetsPaddingTop().padding(horizontal = 8.dp, vertical = 8.dp)) {
        PillSearchField(
            value = state.query,
            onValueChange = actions.onQuery,
            placeholder = "在「${state.location.displayName}」中搜索",
            onClose = { actions.onSearchActive(false) },
        )
    }
}

@Composable
private fun Modifier.windowInsetsPaddingTop(): Modifier =
    this.windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top))

@Composable
private fun FilterBar(
    state: BrowserUiState, actions: BrowserActions, home: Boolean, shortcuts: Boolean, onTab: (Boolean) -> Unit,
) {
    var sortMenu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (home) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(start = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(21.dp)) {
                GalleryTab(if (state.filter == TypeFilter.All) "全部文件" else state.filter.label, !shortcuts) {
                    if (!shortcuts && state.filter != TypeFilter.All) actions.onSetFilter(TypeFilter.All)
                    onTab(false)
                }
                GalleryTab("常用", shortcuts) { onTab(true) }
            }
        } else ChoiceChipRow(
            options = TypeFilter.entries.map { it.label }, selected = state.filter.ordinal,
            onSelect = { actions.onSetFilter(TypeFilter.entries[it]) }, modifier = Modifier.weight(1f),
        )
        if (shortcuts) return@Row
        Box {
            val dir = if (state.sort.ascending) "升序" else "降序"
            IconButton(onClick = { sortMenu = true }) {
                Icon(YunxiaIcons.Sort, "筛选与排序：${sortFieldLabel(state.sort.field)}，$dir", tint = MaterialTheme.colorScheme.onSurface)
            }
            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                if (home) {
                    TypeFilter.entries.forEach { type ->
                        DropdownMenuItem(
                            text = { Text(if (type == TypeFilter.All) "全部文件" else type.label) },
                            trailingIcon = { if (state.filter == type) Icon(YunxiaIcons.Check, null, tint = MaterialTheme.colorScheme.primary) },
                            onClick = { sortMenu = false; actions.onSetFilter(type) },
                        )
                    }
                    HorizontalDivider()
                }
                SortField.entries.forEach { field ->
                    val on = state.sort.field == field
                    DropdownMenuItem(
                        text = { Text(sortFieldLabel(field)) },
                        leadingIcon = { if (on) Icon(YunxiaIcons.Check, null, tint = MaterialTheme.colorScheme.primary) else Box(Modifier.size(24.dp)) },
                        trailingIcon = if (on) {
                            { Text(dir, style = MaterialTheme.typography.labelMedium, color = YunxiaTheme.colors.mutedText) }
                        } else null,
                        onClick = {
                            sortMenu = false
                            actions.onSetSort(if (on) state.sort.copy(ascending = !state.sort.ascending) else defaultOrder(field))
                        },
                    )
                }
            }
        }
        val grid = state.viewMode == ViewMode.Grid
        IconButton(onClick = { actions.onSetViewMode(if (grid) ViewMode.List else ViewMode.Grid) }) {
            Icon(
                if (grid) YunxiaIcons.List else YunxiaIcons.Grid,
                if (grid) "切换为列表" else "切换为网格",
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun SelectionActionBar(state: BrowserUiState, actions: BrowserActions) {
    var more by remember { mutableStateOf(false) }
    val selected = remember(state.items, state.selection) { selectedItems(state.items, state.selection) }
    val hasFile = selected.any { it is FileItem.File }
    val onlyFiles = selected.isNotEmpty() && selected.all { it is FileItem.File }
    val singleFolder = selected.singleOrNull() as? FileItem.Folder
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 0.dp) {
        Row(Modifier.windowInsetsPadding(WindowInsets.navigationBars).height(64.dp).fillMaxWidth()) {
            BarAction(YunxiaIcons.Download, "下载", enabled = hasFile, onClick = actions.onDownloadSelection, modifier = Modifier.weight(1f))
            BarAction(YunxiaIcons.Link, "复制链接", enabled = hasFile, onClick = actions.onCopyLinksSelection, modifier = Modifier.weight(1f))
            BarAction(YunxiaIcons.FolderMove, "移动到", enabled = !state.busy, onClick = { actions.onPickSelection(true) }, modifier = Modifier.weight(1f))
            BarAction(YunxiaIcons.Trash, "删除", enabled = true, tint = MaterialTheme.colorScheme.error, onClick = actions.onDeleteSelection, modifier = Modifier.weight(1f))
            Box(Modifier.weight(1f)) {
                BarAction(YunxiaIcons.More, "更多", enabled = true, onClick = { more = true }, modifier = Modifier.fillMaxWidth())
                DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                    DropdownMenuItem(
                        text = { Text("复制到") },
                        leadingIcon = { Icon(YunxiaIcons.Copy, null) },
                        enabled = onlyFiles,
                        onClick = { more = false; actions.onPickSelection(false) },
                    )
                    if (singleFolder != null) {
                        val fav = singleFolder.location in state.favoriteLocations
                        DropdownMenuItem(
                            text = { Text(if (fav) "取消常用" else "收藏此文件夹") },
                            leadingIcon = { Icon(YunxiaIcons.Star, null) },
                            onClick = { more = false; actions.onToggleFavorite(singleFolder.location) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BarAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val color = if (enabled) tint else tint.copy(alpha = 0.38f)
    Column(
        modifier.height(64.dp).clickable(enabled = enabled, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(24.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
    }
}
