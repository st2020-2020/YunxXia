package app.yunxia.feature.preview

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.yunxia.core.data.FileItem
import app.yunxia.core.designsystem.component.rememberCopier
import app.yunxia.core.designsystem.icon.YunxiaIcons

private val ToolbarBg @Composable get() = MaterialTheme.colorScheme.surfaceContainer
private val ToolbarBorder @Composable get() = MaterialTheme.colorScheme.outlineVariant
private val PillSelectedBg @Composable get() = MaterialTheme.colorScheme.surface
private val LineNumberColor @Composable get() = PreviewColors.Muted
private val TableSurface @Composable get() = MaterialTheme.colorScheme.surface
private val TableHeaderBg @Composable get() = MaterialTheme.colorScheme.surfaceContainer
private val TableAltBg @Composable get() = MaterialTheme.colorScheme.surfaceContainer
private val TableBorder @Composable get() = MaterialTheme.colorScheme.outlineVariant

/**
 * Rich viewer for Markdown, CSV/TSV, JSON, source code, and plain text.
 * Offers rendered vs. source mode switching, word wrap, font scaling, line numbers,
 * syntax highlighting, and one-tap copy.
 */
@Composable
internal fun TextPane(
    content: ContentState.Text,
    file: FileItem.File?,
    urls: PreviewUrls,
    topInset: Dp,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
) {
    val hasRichMode = when (content.textKind) {
        TextKind.Markdown -> content.markdownBlocks.isNotEmpty()
        TextKind.Csv -> content.csv != null
        TextKind.Json -> content.prettyJsonLines != null
        else -> false
    }
    var richMode by rememberSaveable(content.textKind, hasRichMode) { mutableStateOf(hasRichMode) }
    var softWrap by rememberSaveable(content.textKind) { mutableStateOf(content.textKind == TextKind.Plain) }
    var fontScale by rememberSaveable { mutableFloatStateOf(1.0f) }
    val copyAll = rememberCopier("文本内容")

    val density = LocalDensity.current
    var toolbarHeight by remember { mutableStateOf(46.dp) }
    val contentTop = topInset + toolbarHeight

    Box(modifier.fillMaxSize()) {
        when {
            richMode && content.textKind == TextKind.Markdown && content.markdownBlocks.isNotEmpty() -> {
                MarkdownPane(
                    blocks = content.markdownBlocks,
                    truncated = content.truncated,
                    file = file,
                    urls = urls,
                    fontScale = fontScale,
                    topInset = contentTop,
                    bottomInset = bottomInset,
                )
            }
            richMode && content.textKind == TextKind.Csv && content.csv != null -> {
                CsvTablePane(
                    csv = content.csv,
                    truncatedBytes = content.truncated,
                    fontScale = fontScale,
                    topInset = contentTop,
                    bottomInset = bottomInset,
                )
            }
            else -> {
                val displayLines = if (richMode && content.textKind == TextKind.Json && content.prettyJsonLines != null) {
                    content.prettyJsonLines
                } else {
                    content.lines
                }
                CodeTextPane(
                    lines = displayLines,
                    ext = content.fileExt,
                    showLineNumbers = content.textKind != TextKind.Plain,
                    softWrap = softWrap,
                    fontScale = fontScale,
                    truncated = content.truncated,
                    topInset = contentTop,
                    bottomInset = bottomInset,
                )
            }
        }

        TextToolbar(
            textKind = content.textKind,
            hasRichMode = hasRichMode,
            richMode = richMode,
            onToggleRich = { richMode = it },
            showWrapToggle = !(richMode && (content.textKind == TextKind.Markdown || content.textKind == TextKind.Csv)),
            softWrap = softWrap,
            onToggleWrap = { softWrap = !softWrap },
            fontScale = fontScale,
            onShrinkFont = { fontScale = (fontScale - 0.12f).coerceAtLeast(0.8f) },
            onGrowFont = { fontScale = (fontScale + 0.12f).coerceAtMost(1.5f) },
            onCopyAll = { copyAll(content.rawText) },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = topInset, start = 14.dp, end = 14.dp)
                .onSizeChanged { toolbarHeight = with(density) { it.height.toDp() } },
        )
    }
}

@Composable
private fun TextToolbar(
    textKind: TextKind,
    hasRichMode: Boolean,
    richMode: Boolean,
    onToggleRich: (Boolean) -> Unit,
    showWrapToggle: Boolean,
    softWrap: Boolean,
    onToggleWrap: () -> Unit,
    fontScale: Float,
    onShrinkFont: () -> Unit,
    onGrowFont: () -> Unit,
    onCopyAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ToolbarBg,
        border = BorderStroke(1.dp, ToolbarBorder),
        modifier = modifier.fillMaxWidth().heightIn(min = 40.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (hasRichMode) {
                val richLabel = when (textKind) {
                    TextKind.Markdown -> "阅读"
                    TextKind.Csv -> "表格"
                    TextKind.Json -> "格式化"
                    else -> "视图"
                }
                val rawLabel = if (textKind == TextKind.Json) "原始" else "源码"
                ModeChip(richLabel, selected = richMode, onClick = { onToggleRich(true) })
                ModeChip(rawLabel, selected = !richMode, onClick = { onToggleRich(false) })
            }
            if (showWrapToggle) {
                ModeChip(if (softWrap) "已换行" else "不换行", selected = softWrap, onClick = onToggleWrap)
            }
            ModeChip("A-", selected = false, enabled = fontScale > 0.82f, onClick = onShrinkFont)
            ModeChip("A+", selected = false, enabled = fontScale < 1.48f, onClick = onGrowFont)
            Row(
                Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .clickable(onClick = onCopyAll)
                    .padding(horizontal = 9.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(YunxiaIcons.Copy, contentDescription = "复制全文", tint = PreviewColors.OnBackground, modifier = Modifier.size(14.dp))
                Text("复制", style = MaterialTheme.typography.labelMedium, color = PreviewColors.OnBackground)
            }
        }
    }
}

@Composable
private fun ModeChip(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) PillSelectedBg else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = when {
                selected -> MaterialTheme.colorScheme.primary
                enabled -> PreviewColors.OnBackground
                else -> PreviewColors.Muted.copy(alpha = 0.45f)
            },
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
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
    topInset: Dp,
    bottomInset: Dp,
) {
    val gutterWidth = remember(lines.size) {
        val digits = lines.size.coerceAtLeast(1).toString().length
        (digits * 8 + 14).dp
    }
    val fontSize = (13.5f * fontScale).sp
    val lineHeight = (20.5f * fontScale).sp

    if (softWrap) {
        SelectionContainer(Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 14.dp),
                contentPadding = PaddingValues(top = topInset + 8.dp, bottom = bottomInset + 12.dp),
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
                            fontFamily = FontFamily.Monospace,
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
                        Modifier.padding(horizontal = 14.dp).widthIn(min = (minWidth - 28.dp).coerceAtLeast(200.dp)),
                        contentPadding = PaddingValues(top = topInset + 8.dp, bottom = bottomInset + 12.dp),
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
    topInset: Dp,
    bottomInset: Dp,
) {
    val hScroll = rememberScrollState()
    SelectionContainer(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = topInset + 8.dp,
                bottom = bottomInset + 16.dp,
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
