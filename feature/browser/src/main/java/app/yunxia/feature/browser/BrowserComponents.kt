package app.yunxia.feature.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.yunxia.core.data.FileItem
import app.yunxia.core.data.FileKind
import app.yunxia.core.data.TransferStatus
import app.yunxia.core.data.TransferTask
import app.yunxia.core.designsystem.component.BadgeTone
import app.yunxia.core.designsystem.component.FileTileKind
import app.yunxia.core.designsystem.component.FileTypeTile
import app.yunxia.core.designsystem.component.StatusBadge
import app.yunxia.core.designsystem.component.TransferProgressBar
import app.yunxia.core.designsystem.format.formatBytes
import app.yunxia.core.designsystem.format.formatShortDate
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.designsystem.theme.YunxiaTheme
import app.yunxia.core.oss.StorageClass
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Preview helper: theme following the system dark mode (the design-system one is internal). */
@Composable
internal fun PreviewTheme(content: @Composable () -> Unit) =
    YunxiaTheme(darkTheme = isSystemInDarkTheme(), content = content)

/** Where thumbnails come from; null in previews so tiles render instead. */
@Immutable
class ThumbnailSource(
    val url: (FileItem.File, Int) -> String?,
    val cacheKey: (FileItem.File, Int) -> String,
)

fun FileKind.toTile(): FileTileKind = when (this) {
    FileKind.Folder -> FileTileKind.Folder
    FileKind.Image -> FileTileKind.Image
    FileKind.Video -> FileTileKind.Video
    FileKind.Audio -> FileTileKind.Audio
    FileKind.Pdf -> FileTileKind.Pdf
    FileKind.Text -> FileTileKind.Text
    FileKind.Archive -> FileTileKind.Archive
    FileKind.Other -> FileTileKind.Other
}

/** Image thumbnail via Coil (stable cache key; presigned URLs change on every call) or a type tile. */
@Composable
internal fun FileThumb(
    file: FileItem.File,
    thumbnails: ThumbnailSource?,
    px: Int,
    modifier: Modifier = Modifier,
    tileSize: Dp = 44.dp,
    corner: Dp = 10.dp,
) {
    val url = if (file.kind == FileKind.Image && thumbnails != null) {
        remember(file.key, file.eTag, px, thumbnails) { thumbnails.url(file, px) }
    } else null
    if (url != null && thumbnails != null) {
        val context = LocalContext.current
        val key = remember(file.key, file.eTag, px, thumbnails) { thumbnails.cacheKey(file, px) }
        val request = remember(key) {
            ImageRequest.Builder(context).data(url).memoryCacheKey(key).diskCacheKey(key).build()
        }
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(RoundedCornerShape(corner)).background(MaterialTheme.colorScheme.surfaceContainerHigh),
        )
    } else {
        FileTypeTile(file.kind.toTile(), modifier, size = tileSize, cornerRadius = corner)
    }
}

/** Storage-class badge, only for exceptions. */
@Composable
internal fun StorageBadge(storageClass: StorageClass) {
    when (storageClass) {
        StorageClass.IA -> StatusBadge("低频", BadgeTone.Neutral)
        StorageClass.Archive, StorageClass.ColdArchive, StorageClass.DeepColdArchive ->
            StatusBadge("归档 · 需解冻", BadgeTone.Archive)
        else -> Unit
    }
}

@Composable
private fun SelectMark(selected: Boolean, modifier: Modifier = Modifier) {
    if (selected) {
        Box(modifier.size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
            Icon(YunxiaIcons.Check, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
        }
    } else {
        Box(modifier.size(24.dp).clip(CircleShape).border(2.dp, MaterialTheme.colorScheme.outline, CircleShape))
    }
}

@Composable
internal fun FolderRow(
    folder: FileItem.Folder,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 64.dp)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else androidx.compose.ui.graphics.Color.Transparent)
            .semantics { this.selected = selected }
            .clickable(onClick = onClick).padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        FileTypeTile(FileTileKind.Folder)
        Column(Modifier.weight(1f)) {
            Text(folder.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = YunxiaTheme.colors.mutedText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (selectionMode) SelectMark(selected, Modifier.padding(end = 12.dp))
        else Icon(YunxiaIcons.ChevronRight, null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(end = 4.dp).size(20.dp))
    }
}

@Composable
internal fun FileRow(
    file: FileItem.File,
    thumbnails: ThumbnailSource?,
    thumbPx: Int,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
    parentPath: String? = null,
    now: Long = System.currentTimeMillis(),
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 72.dp)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else androidx.compose.ui.graphics.Color.Transparent)
            .semantics { this.selected = selected }
            .clickable(onClick = onClick).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        FileThumb(file, thumbnails, thumbPx, Modifier.size(44.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(file.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val meta = buildString {
                append(formatBytes(file.size))
                file.lastModifiedMillis?.let { append(" · ").append(formatShortDate(it, now)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(meta, style = MaterialTheme.typography.bodySmall, color = YunxiaTheme.colors.mutedText, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                StorageBadge(file.storageClass)
            }
            if (parentPath != null) {
                Text(parentPath, style = YunxiaTheme.mono, color = YunxiaTheme.colors.mutedText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (selectionMode) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { SelectMark(selected) }
        } else {
            IconButton(onClick = onMore) {
                Icon(YunxiaIcons.More, "更多操作：${file.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** Grid tile: image thumbnail, or a type tile with the name. Selected tiles inset with rounded corners and a check. */
@Composable
internal fun GridCell(
    item: FileItem,
    thumbnails: ThumbnailSource?,
    thumbPx: Int,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val inset by androidx.compose.animation.core.animateDpAsState(if (selected) 10.dp else 0.dp, label = "inset")
    Box(
        modifier.fillMaxWidth().aspectRatio(1f)
            .semantics { this.selected = selected }
            .clickable(onClick = onClick),
    ) {
        Box(Modifier.fillMaxSize().padding(inset).clip(RoundedCornerShape(if (selected) 12.dp else 0.dp))) {
            when (item) {
                is FileItem.File -> if (item.kind == FileKind.Image && thumbnails != null) {
                    FileThumb(item, thumbnails, thumbPx, Modifier.fillMaxSize(), corner = 0.dp)
                } else {
                    TileWithName(item.kind.toTile(), item.name)
                }
                is FileItem.Folder -> TileWithName(FileTileKind.Folder, item.name)
            }
        }
        if (selectionMode) {
            SelectMark(selected, Modifier.align(Alignment.TopStart).padding(8.dp))
        }
    }
}

@Composable
private fun TileWithName(kind: FileTileKind, name: String) {
    Box(Modifier.fillMaxSize()) {
        FileTypeTile(kind, Modifier.fillMaxSize(), size = 88.dp, cornerRadius = 0.dp)
        Text(
            name, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (kind == FileTileKind.Video) 1f else 0.9f),
            modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 8.dp, vertical = 6.dp)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.72f), RoundedCornerShape(6.dp))
                .padding(horizontal = 4.dp, vertical = 1.dp),
        )
    }
}

/** An in-progress upload into the folder being viewed: name, progress and a pause/resume button. */
@Composable
internal fun UploadRow(task: TransferTask, onPauseResume: () -> Unit, modifier: Modifier = Modifier) {
    val fraction = if (task.totalBytes > 0) task.doneBytes.toFloat() / task.totalBytes else 0f
    val paused = task.status == TransferStatus.Paused
    val statusText = when (task.status) {
        TransferStatus.Paused -> "已暂停 · ${(fraction * 100).toInt()}%"
        TransferStatus.Queued -> "等待上传"
        TransferStatus.WaitingForWifi -> "等待 Wi-Fi"
        else -> "${(fraction * 100).toInt()}% · ${formatBytes(task.doneBytes)} / ${formatBytes(task.totalBytes)}"
    }
    Row(
        modifier.fillMaxWidth().heightIn(min = 72.dp).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(YunxiaIcons.Upload, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(task.displayName, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TransferProgressBar(fraction)
            Text(statusText, style = MaterialTheme.typography.bodySmall, color = YunxiaTheme.colors.mutedText)
        }
        IconButton(onClick = onPauseResume) {
            Icon(
                if (paused) YunxiaIcons.Play else YunxiaIcons.Pause,
                if (paused) "继续上传：${task.displayName}" else "暂停上传：${task.displayName}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp),
            )
        }
    }
}

// ---------- Drag to select ----------

@Stable
internal class DragSelectState {
    var base: Set<String> = emptySet()
    var anchor: String? = null
    var pointer: Offset = Offset.Zero
    var dragging by mutableStateOf(false)
    var edgeSpeed by mutableFloatStateOf(0f)
    var suppressClicks by mutableStateOf(false)
    internal var reselect: () -> Unit = {}
}

/**
 * Long-press then drag to select a range of rows (list or grid). [keyAt] maps a pointer position to the
 * selection key of the row under it; [orderedKeys] is every selectable key in visual order.
 * The pointer position near the top/bottom edge drives [DragSelectState.edgeSpeed] for auto-scroll.
 */
@Composable
internal fun Modifier.dragSelect(
    state: DragSelectState,
    keyAt: (Offset) -> String?,
    orderedKeys: () -> List<String>,
    currentSelection: () -> Set<String>,
    onSelectionChange: (Set<String>) -> Unit,
): Modifier {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val keyAtState = rememberUpdatedState(keyAt)
    val orderedState = rememberUpdatedState(orderedKeys)
    val selectionState = rememberUpdatedState(currentSelection)
    val changeState = rememberUpdatedState(onSelectionChange)
    var last by remember { mutableStateOf<String?>(null) }

    fun extend() {
        val anchor = state.anchor ?: return
        val current = keyAtState.value(state.pointer) ?: return
        val range = dragRange(orderedState.value(), anchor, current)
        if (range.isEmpty()) return
        val next = state.base + range
        if (next != selectionState.value()) {
            if (current != last) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            changeState.value(next)
        }
        last = current
    }
    state.reselect = ::extend

    fun end() {
        state.dragging = false
        state.edgeSpeed = 0f
        state.anchor = null
        last = null
        scope.launch {
            delay(300)
            if (!state.dragging) state.suppressClicks = false
        }
    }

    return this.pointerInput(Unit) {
        detectDragGesturesAfterLongPress(
            onDragStart = { offset ->
                val key = keyAtState.value(offset) ?: return@detectDragGesturesAfterLongPress
                state.suppressClicks = true
                state.dragging = true
                state.pointer = offset
                state.anchor = key
                state.base = selectionState.value()
                last = key
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                changeState.value(state.base + key)
            },
            onDrag = { change, _ ->
                if (state.anchor != null) {
                    change.consume()
                    state.pointer = change.position
                    val zone = 72.dp.toPx()
                    val h = size.height.toFloat()
                    state.edgeSpeed = when {
                        change.position.y < zone -> -((zone - change.position.y) / zone).coerceIn(0f, 1f) * 28f
                        change.position.y > h - zone -> ((change.position.y - (h - zone)) / zone).coerceIn(0f, 1f) * 28f
                        else -> 0f
                    }
                    extend()
                }
            },
            onDragEnd = { end() },
            onDragCancel = { end() },
        )
    }
}
