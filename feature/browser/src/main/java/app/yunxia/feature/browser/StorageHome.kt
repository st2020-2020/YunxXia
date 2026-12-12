package app.yunxia.feature.browser

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.yunxia.core.data.BucketSummary
import app.yunxia.core.data.Favorite
import app.yunxia.core.data.FileItem
import app.yunxia.core.data.FileKinds
import app.yunxia.core.designsystem.component.*
import app.yunxia.core.designsystem.format.formatBytes
import app.yunxia.core.designsystem.format.formatCount
import app.yunxia.core.designsystem.format.regionDisplayName
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.designsystem.theme.YunxiaTheme
import app.yunxia.core.oss.Acl
import kotlin.math.abs
import kotlin.math.tanh

internal class StorageHome(
    val spaces: List<BucketSummary>,
    val index: Int,
    val favorites: List<Favorite>,
    val onSwitch: (Int) -> Unit,
    val onChoose: () -> Unit,
    val onRefresh: () -> Unit,
    val error: String?,
)

internal fun spaceIndex(spaces: List<BucketSummary>, name: String?) =
    spaces.indexOfFirst { it.ref.name == name }.coerceAtLeast(0)

/** Distances and velocities are density-independent. Do not cycle on a tap or an aborted drag. */
internal fun spaceAfterDrag(index: Int, count: Int, distance: Float, velocity: Float): Int {
    if (count < 2 || abs(distance) < 20 || (abs(distance) < 47 && abs(velocity) < 440)) return index
    val delta = if (distance < 0) 1 else -1
    return (index + delta + count) % count
}

internal fun spaceCaption(bucket: BucketSummary): String {
    val stats = bucket.stat?.let { "已用 ${formatBytes(it.storageBytes)}  ·  ${formatCount(it.objectCount)} 个文件" }
        ?: regionDisplayName(bucket.ref.region)
    return when (bucket.acl) {
        Acl.PublicRead -> "公共读  ·  $stats"
        Acl.PublicReadWrite -> "公共读写  ·  $stats"
        else -> stats
    }
}

@Composable
internal fun SpaceHero(home: StorageHome, artHeight: Dp) {
    val count = home.spaces.size
    val bucket = home.spaces[home.index]
    val density = LocalDensity.current.density
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    var drag by remember { mutableFloatStateOf(0f) }
    val dragState = rememberDraggableState { drag += it / density }
    val scale by animateFloatAsState(if (pressed || drag != 0f) .955f else 1f, tween(230, easing = GalleryEase))
    val x by animateFloatAsState(85f * tanh(drag / 104f), tween(if (drag == 0f) 340 else 55, easing = GalleryEase))
    // Restoring the storage tab should show the artwork on the first frame.
    var arrived by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { arrived = true }
    val reveal by animateFloatAsState(if (arrived) 1f else 0f, tween(360, easing = GalleryEase))
    Column(
        Modifier.fillMaxWidth()
            .draggable(dragState, Orientation.Horizontal, enabled = count > 1,
                onDragStarted = { drag = 0f },
                onDragStopped = { velocity ->
                    val next = spaceAfterDrag(home.index, count, drag, velocity / density)
                    drag = 0f
                    if (next != home.index) home.onSwitch(next)
                })
            .clickable(source, indication = null, role = Role.Button, onClickLabel = "切换空间和账号", onClick = home.onChoose),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (artHeight > 0.dp) {
            Box(Modifier.height(artHeight).graphicsLayer {
                translationX = x * density
                rotationZ = x * .033f
                scaleX = scale * (.94f + reveal * .06f)
                scaleY = scaleX
                alpha = reveal
            }, contentAlignment = Alignment.Center) {
                YunxiaBrandMark(size = artHeight / .775f, layers = 3 - home.index % 3)
            }
        }
        Row(Modifier.heightIn(min = if (artHeight > 0.dp) 40.dp else 48.dp).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(bucket.ref.name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(YunxiaIcons.ChevronDown, null, Modifier.padding(start = 6.dp).size(17.dp))
        }
        if (artHeight > 0.dp) {
            Column(
                Modifier.heightIn(max = artHeight * 2).clipToBounds(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val caption = spaceCaption(bucket)
                Text(
                    if (LocalDensity.current.fontScale > 1.25f) caption.replace("  ·  ", "\n") else caption,
                    Modifier.padding(horizontal = 24.dp), color = YunxiaTheme.colors.mutedText,
                    style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                )
                Row(Modifier.height(30.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (count in 2..7) repeat(count) { i ->
                        val on = i == home.index
                        Box(Modifier.width(20.dp).height(30.dp).clickable(onClickLabel = home.spaces[i].ref.name) { home.onSwitch(i) },
                            contentAlignment = Alignment.Center) {
                            Box(Modifier.size(if (on) 14.dp else 5.dp, 5.dp)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (on) 1f else .16f), CircleShape))
                        }
                    } else if (count > 7) {
                        Text("${home.index + 1} / $count", style = MaterialTheme.typography.labelMedium, color = YunxiaTheme.colors.mutedText)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddMenu(actions: BrowserActions) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) {
        Box(Modifier.size(36.dp).background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
            Icon(YunxiaIcons.Plus, "上传或新建", tint = MaterialTheme.colorScheme.onPrimary)
        }
    }
    if (open) ModalBottomSheet(onDismissRequest = { open = false }, containerColor = MaterialTheme.colorScheme.surface) {
        Text("添加", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        SheetRow(YunxiaIcons.Upload, "上传文件") { open = false; actions.onUpload() }
        SheetRow(YunxiaIcons.FolderPlus, "新建文件夹") { open = false; actions.onShowNewFolder() }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
internal fun ShortcutList(home: StorageHome, actions: BrowserActions, onRoot: () -> Unit) {
    if (home.favorites.isEmpty()) {
        ScrollableCenter {
            EmptyState(YunxiaIcons.Star, "暂无常用位置", "轻点文件或文件夹右侧的更多按钮，加入常用。", action = YxAction("浏览全部文件", onRoot))
        }
    } else LazyColumn(Modifier.fillMaxSize()) {
        items(home.favorites, key = { it.fileKey?.let { key -> "f:$key" } ?: "d:${it.location.ossPath}" }) { favorite ->
            val target = favorite.location
            val fileKey = favorite.fileKey
            if (fileKey != null) {
                Row(Modifier.fillMaxWidth().heightIn(min = 67.dp)
                    .clickable { actions.onOpenFavoriteFile(fileKey) }.padding(start = 24.dp, end = 11.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (fileKey.endsWith(".md", true)) MarkdownTile()
                    else FileTypeTile(FileKinds.of(fileKey).toTile(), size = 40.dp)
                    Column(Modifier.weight(1f)) {
                        Text(favorite.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (target.prefix.isNotEmpty()) Text(target.prefix, style = MaterialTheme.typography.bodySmall,
                            color = YunxiaTheme.colors.mutedText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { actions.onToggleFileFavorite(fileKey) }) {
                        Icon(YunxiaIcons.Star, "移出常用", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            } else FolderRow(
                FileItem.Folder(favorite.label, target), false, false,
                onClick = { if (target.prefix.isEmpty()) onRoot() else actions.onNavigate(target) },
                subtitle = target.prefix.trimEnd('/').substringBeforeLast('/', "").ifEmpty { null },
                onFavorite = { actions.onToggleFavorite(target) }, favorite = true, actions = actions,
            )
        }
    }
}
