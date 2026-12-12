package app.yunxia.feature.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.yunxia.core.data.ReadingProgress
import app.yunxia.core.designsystem.component.rememberCopier
import app.yunxia.core.designsystem.icon.YunxiaIcons
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val ToolbarBg @Composable get() = MaterialTheme.colorScheme.surfaceContainer
private val PillSelectedBg @Composable get() = MaterialTheme.colorScheme.surface
private val LineNumberColor @Composable get() = PreviewColors.Muted
private val TableSurface @Composable get() = MaterialTheme.colorScheme.surface
private val TableHeaderBg @Composable get() = MaterialTheme.colorScheme.surfaceContainer
private val TableAltBg @Composable get() = MaterialTheme.colorScheme.surfaceContainer
private val TableBorder @Composable get() = MaterialTheme.colorScheme.outlineVariant

@Composable
internal fun TextPane(
    content: ContentState.Text,
    state: PreviewUiState,
    urls: PreviewUrls,
    chromeVisible: Boolean,
    onTap: () -> Unit,
    cb: PreviewCallbacks,
) {
    val hasRich = content.markdownBlocks.isNotEmpty() || content.csv != null || content.prettyJsonLines != null
    var rich by rememberSaveable { mutableStateOf(hasRich) }
    var wrap by rememberSaveable { mutableStateOf(content.textKind == TextKind.Plain) }
    var scale by rememberSaveable { mutableFloatStateOf(1f) }
    var position by rememberSaveable { mutableFloatStateOf(state.initialProgress?.fraction?.safeFraction() ?: 0f) }
    val copy = rememberCopier("文本内容")
    val sections = remember(content) { content.markdownBlocks.sections() }
    val positions = remember(content, rich) { content.positions(rich) }
    val scope = rememberCoroutineScope()
    val lines = if (rich) content.prettyJsonLines ?: content.lines else content.lines
    val showingMarkdown = rich && content.textKind == TextKind.Markdown
    val showingTable = rich && content.csv != null
    val count = when {
        showingMarkdown -> content.markdownBlocks.size
        showingTable -> requireNotNull(content.csv).rows.size + 1
        else -> lines.size
    }
    var picker by rememberSaveable { mutableStateOf(false) }
    // Restore after reflow. A raw pixel offset from the previous mode would point into a
    // different paragraph and LazyListState's default saver would override the new anchor.
    val list = remember(positions, wrap, scale) {
        LazyListState(firstVisibleItemIndex = positions.anchor(position).index)
    }
    LaunchedEffect(list) {
        list.restoreAnchor(positions.anchor(position))
        cb.onReading(ReadingProgress(fraction = position))
        var first = true
        snapshotFlow { Triple(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, list.isScrollInProgress) }
            .collect { (index, offset, scrolling) ->
                if (first) {
                    first = false
                    return@collect
                }
                val height = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.size ?: return@collect
                if (!list.canScrollForward && !list.canScrollBackward) return@collect
                position = if (!list.canScrollForward) 1f else positions.fraction(index, offset.toFloat() / height.coerceAtLeast(1))
                if (!scrolling) cb.onReading(ReadingProgress(fraction = position))
            }
    }
    DisposableEffect(Unit) {
        onDispose { cb.onReading(ReadingProgress(fraction = position)) }
    }
    val percent by remember { derivedStateOf { position.percent() } }
    fun jump(index: Int) {
        picker = false
        scope.launch {
            list.scrollToItem(index)
            position = when {
                !list.canScrollBackward -> 0f
                !list.canScrollForward -> 1f
                else -> positions.fraction(list.firstVisibleItemIndex)
            }
            cb.onReading(ReadingProgress(fraction = position))
        }
    }
    val navigate: (() -> Unit)? = if (count <= 1 && sections.isEmpty()) null else ({
        if (sections.isNotEmpty()) rich = true
        picker = true
    })
    if (picker) {
        val selectedIndex by remember(list) { derivedStateOf { list.firstVisibleItemIndex } }
        if (sections.isNotEmpty()) {
            ChapterPicker(sections, selectedIndex, ::jump) { picker = false }
        } else {
            NumberPicker((selectedIndex + 1).safePage(count), count, "行", ::jump) { picker = false }
        }
    }
    ReaderFrame(
        state, cb, chromeVisible,
        onRestart = {
            position = 0f
            list.requestScrollToItem(0)
            cb.onAcceptVersion(ReadingProgress())
        },
        onKeep = { cb.onAcceptVersion(ReadingProgress(fraction = position)) },
        navigate = navigate,
        navigateLabel = if (sections.isEmpty()) "跳到指定行" else "章节目录",
        copyAll = { copy(content.rawText) },
        tools = {
            TextToolbar(
                content.textKind, hasRich, rich, onMode = { rich = it },
                showWrap = !showingMarkdown && !showingTable, wrap, onWrap = { wrap = !wrap },
                scale, onScale = { scale = it.coerceIn(.82f, 1.42f) }, navigate,
                if (sections.isEmpty()) "跳到指定行" else "章节目录",
            )
        },
        footer = {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 24.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(percent, style = MaterialTheme.typography.titleSmall, color = PreviewColors.Muted)
                TextButton(cb.onShowLocation) { Text("查看所在目录", color = PreviewColors.OnBackground) }
            }
        },
    ) {
        Box(Modifier.fillMaxSize().pointerInputTap(onTap)) {
            when {
                showingMarkdown -> MarkdownPane(content.markdownBlocks, content.truncated, state.file, urls, scale, list)
                showingTable -> CsvTablePane(requireNotNull(content.csv), content.truncated, scale, list)
                else -> CodeTextPane(lines, content.fileExt, content.textKind != TextKind.Plain, wrap, scale, content.truncated, list)
            }
        }
    }
}

private suspend fun LazyListState.restoreAnchor(anchor: TextAnchor) {
    snapshotFlow { layoutInfo.visibleItemsInfo.isNotEmpty() }.first { it }
    if (anchor.withinItem <= 0f) return
    if (anchor.withinItem >= 1f) {
        val last = layoutInfo.totalItemsCount - 1
        scrollToItem(last)
        val size = layoutInfo.visibleItemsInfo.lastOrNull()?.size ?: return
        scrollToItem(last, size)
        return
    }
    val height = layoutInfo.visibleItemsInfo.firstOrNull { it.index == anchor.index }?.size ?: return
    scrollToItem(anchor.index, (height * anchor.withinItem).roundToInt())
}

@Composable
private fun TextToolbar(
    kind: TextKind,
    hasRich: Boolean,
    rich: Boolean,
    onMode: (Boolean) -> Unit,
    showWrap: Boolean,
    wrap: Boolean,
    onWrap: () -> Unit,
    scale: Float,
    onScale: (Float) -> Unit,
    onNavigate: (() -> Unit)?,
    navigationLabel: String,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).widthIn(min = maxWidth)
                .padding(horizontal = if (maxWidth < 390.dp) 8.dp else 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (hasRich) {
                val formatted = when (kind) {
                    TextKind.Csv -> "表格"
                    TextKind.Json -> "格式化"
                    else -> "阅读"
                }
                Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.matchParentSize().padding(vertical = 5.dp).clip(RoundedCornerShape(12.dp)).background(ToolbarBg))
                    Row(Modifier.padding(horizontal = 3.dp)) {
                        ModeChip(formatted, rich) { onMode(true) }
                        ModeChip(if (kind == TextKind.Json) "原始" else "源码", !rich) { onMode(false) }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            if (showWrap) TextButton(onWrap, contentPadding = PaddingValues(horizontal = 4.dp)) {
                Text(if (wrap) "已换行" else "不换行")
            }
            IconButton({ onScale(scale - .06f) }, enabled = scale > .82f, modifier = Modifier.semantics { contentDescription = "减小字号" }) {
                Text("−", fontSize = 22.sp)
            }
            IconButton({ onScale(scale + .06f) }, enabled = scale < 1.42f) {
                Icon(YunxiaIcons.Plus, "增大字号", Modifier.size(20.dp))
            }
            if (onNavigate != null) {
                IconButton(onNavigate) { Icon(YunxiaIcons.List, navigationLabel, Modifier.size(22.dp)) }
            }
        }
    }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 48.dp).widthIn(min = 52.dp)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(vertical = 8.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) PillSelectedBg else Color.Transparent)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, style = MaterialTheme.typography.labelLarge,
            color = if (selected) PreviewColors.OnBackground else PreviewColors.Muted,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChapterPicker(sections: List<Section>, index: Int, onJump: (Int) -> Unit, onDismiss: () -> Unit) {
    val selected = sections.indexOfLast { it.index <= index }
    ModalBottomSheet(
        onDismissRequest = onDismiss, containerColor = PreviewColors.Background,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Text("章节目录", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
        LazyColumn(state = rememberLazyListState((selected - 2).coerceAtLeast(0)), contentPadding = PaddingValues(bottom = 16.dp)) {
            itemsIndexed(sections) { i, section ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 54.dp)
                        .selectable(i == selected, role = Role.Button) { onJump(section.index) }
                        .padding(start = (24 + (section.level - 1) * 10).dp, end = 24.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        section.title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = if (i == selected) MaterialTheme.colorScheme.primary else PreviewColors.OnBackground,
                        style = if (section.level == 1) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                    )
                    if (i == selected) Icon(YunxiaIcons.Check, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}
@Composable
private fun CodeTextPane(
    lines: List<String>,
    ext: String,
    showLineNumbers: Boolean,
    softWrap: Boolean,
    fontScale: Float,
    truncated: Boolean,
    list: LazyListState,
) {
    val systemScale = LocalDensity.current.fontScale
    val gutterWidth = remember(lines.size, fontScale, systemScale) {
        val digits = lines.size.coerceAtLeast(1).toString().length
        (digits * 8 * fontScale * systemScale + 14).dp
    }
    val fontSize = ((if (showLineNumbers) 13.5f else 17f) * fontScale).sp
    val lineHeight = ((if (showLineNumbers) 20.5f else 28f) * fontScale).sp

    if (softWrap) {
        SelectionContainer(Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 20.dp), state = list,
                contentPadding = PaddingValues(top = 12.dp, bottom = 12.dp),
            ) {
                itemsIndexed(lines) { index, line ->
                    val highlighted = remember(line, ext) { CodeHighlighter.highlight(line, ext) }
                    Row(Modifier.fillMaxWidth()) {
                        if (showLineNumbers) {
                            DisableSelection {
                                Text(
                                    "${index + 1}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = (11.5f * fontScale).sp,
                                    lineHeight = lineHeight,
                                    color = LineNumberColor,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.width(gutterWidth).padding(end = 10.dp),
                                )
                            }
                        }
                        Text(
                            text = highlighted,
                            fontFamily = if (showLineNumbers) FontFamily.Monospace else MaterialTheme.typography.bodyLarge.fontFamily,
                            fontSize = fontSize,
                            lineHeight = lineHeight,
                            color = PreviewColors.OnBackground,
                            softWrap = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (truncated) {
                    item { TruncatedFooter() }
                }
            }
        }
    } else {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val minWidth = maxWidth
            Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
                SelectionContainer {
                    LazyColumn(
                        Modifier.padding(horizontal = 20.dp).widthIn(min = (minWidth - 40.dp).coerceAtLeast(200.dp)), state = list,
                        contentPadding = PaddingValues(top = 12.dp, bottom = 12.dp),
                    ) {
                        itemsIndexed(lines) { index, line ->
                            val highlighted = remember(line, ext) { CodeHighlighter.highlight(line, ext) }
                            Row {
                                if (showLineNumbers) {
                                    DisableSelection {
                                        Text(
                                            "${index + 1}",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = (11.5f * fontScale).sp,
                                            lineHeight = lineHeight,
                                            color = LineNumberColor,
                                            textAlign = TextAlign.End,
                                            modifier = Modifier.width(gutterWidth).padding(end = 10.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = highlighted,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = fontSize,
                                    lineHeight = lineHeight,
                                    color = PreviewColors.OnBackground,
                                    softWrap = false,
                                    maxLines = 1,
                                    overflow = TextOverflow.Clip,
                                )
                            }
                        }
                        if (truncated) {
                            item { TruncatedFooter() }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CsvTablePane(
    csv: CsvData,
    truncatedBytes: Boolean,
    fontScale: Float,
    list: LazyListState,
) {
    val hScroll = rememberScrollState()
    SelectionContainer(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(), state = list,
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = 12.dp,
                bottom = 16.dp,
            ),
        ) {
            item(key = "csv-header") {
                Row(
                    Modifier
                        .horizontalScroll(hScroll)
                        .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
                        .background(TableHeaderBg),
                ) {
                    DisableSelection {
                        Text(
                            "#",
                            color = PreviewColors.Muted,
                            fontSize = (12.5f * fontScale).sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.End,
                            modifier = Modifier.width(42.dp).padding(horizontal = 8.dp, vertical = 10.dp),
                        )
                    }
                    csv.headers.forEach { h ->
                        Text(
                            h.ifEmpty { "—" },
                            color = PreviewColors.OnBackground,
                            fontSize = (13.5f * fontScale).sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(136.dp).padding(horizontal = 10.dp, vertical = 10.dp),
                        )
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = TableBorder)
            }
            itemsIndexed(csv.rows) { idx, row ->
                Row(
                    Modifier
                        .horizontalScroll(hScroll)
                        .background(if (idx % 2 == 1) TableAltBg else TableSurface),
                ) {
                    DisableSelection {
                        Text(
                            "${idx + 1}",
                            color = LineNumberColor,
                            fontSize = (12f * fontScale).sp,
                            textAlign = TextAlign.End,
                            modifier = Modifier.width(42.dp).padding(horizontal = 8.dp, vertical = 9.dp),
                        )
                    }
                    row.forEach { cell ->
                        Text(
                            cell,
                            color = PreviewColors.OnBackground,
                            fontSize = (13f * fontScale).sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(136.dp).padding(horizontal = 10.dp, vertical = 9.dp),
                        )
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = TableBorder)
            }
            if (csv.truncatedRows || truncatedBytes) {
                item {
                    Spacer(Modifier.size(8.dp))
                    Text(
                        if (csv.truncatedRows) "表格仅展示前 ${csv.rows.size} 行 · 可下载查看完整文件" else "只显示前 512 KB · 可下载查看完整文件",
                        style = MaterialTheme.typography.labelMedium,
                        color = PreviewColors.Muted,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TruncatedFooter() {
    Text(
        "只显示前 512 KB · 可下载查看完整内容",
        style = MaterialTheme.typography.labelMedium,
        color = PreviewColors.Muted,
        modifier = Modifier.padding(top = 16.dp),
    )
}
