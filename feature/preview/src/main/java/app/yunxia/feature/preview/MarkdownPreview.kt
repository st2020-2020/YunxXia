package app.yunxia.feature.preview

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.yunxia.core.data.FileItem
import app.yunxia.core.designsystem.component.rememberCopier
import app.yunxia.core.designsystem.icon.YunxiaIcons
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade

private val MdSurface @Composable get() = MaterialTheme.colorScheme.surface
private val MdSurfaceElevated @Composable get() = MaterialTheme.colorScheme.surfaceContainer
private val MdBorder @Composable get() = MaterialTheme.colorScheme.outlineVariant
private val MdAccent @Composable get() = MaterialTheme.colorScheme.primary

@Composable
internal fun MarkdownPane(
    blocks: List<MdBlock>,
    truncated: Boolean,
    file: FileItem.File?,
    urls: PreviewUrls,
    fontScale: Float,
    topInset: Dp,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    val copyCode = rememberCopier("代码")

    SelectionContainer(modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 24.dp,
                end = 24.dp,
                top = topInset + 8.dp,
                bottom = bottomInset + 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(blocks) { block ->
                when (block) {
                    is MdBlock.Heading -> HeadingBlock(block, fontScale, uriHandler)
                    is MdBlock.Paragraph -> Text(
                        text = buildInlineAnnotated(block.inlines, uriHandler),
                        color = PreviewColors.OnBackground,
                        fontSize = (15.5f * fontScale).sp,
                        lineHeight = (25f * fontScale).sp,
                    )
                    is MdBlock.CodeBlock -> CodeCard(block, fontScale, onCopy = { copyCode(block.code) })
                    is MdBlock.Quote -> QuoteBlock(block, fontScale, uriHandler)
                    is MdBlock.ListItem -> ListItemBlock(block, fontScale, uriHandler)
                    is MdBlock.Table -> MarkdownTableBlock(block, fontScale, uriHandler)
                    is MdBlock.Image -> MarkdownImageBlock(block, file, urls)
                    MdBlock.Divider -> HorizontalDivider(
                        modifier = Modifier.padding(vertical = 6.dp),
                        thickness = 1.dp,
                        color = MdBorder,
                    )
                }
            }
            if (truncated) {
                item {
                    Text(
                        "只显示前 512 KB · 可下载查看完整内容",
                        style = MaterialTheme.typography.labelMedium,
                        color = PreviewColors.Muted,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun HeadingBlock(
    heading: MdBlock.Heading,
    fontScale: Float,
    uriHandler: androidx.compose.ui.platform.UriHandler,
) {
    val size = when (heading.level) {
        1 -> 24f
        2 -> 20.5f
        3 -> 18f
        4 -> 16.5f
        else -> 15.5f
    } * fontScale
    val topPad = if (heading.level <= 2) 10.dp else 4.dp
    Column(Modifier.fillMaxWidth().padding(top = topPad)) {
        Text(
            text = buildInlineAnnotated(heading.inlines, uriHandler),
            color = PreviewColors.OnBackground,
            fontSize = size.sp,
            lineHeight = (size * 1.35f).sp,
            fontWeight = FontWeight.SemiBold,
        )
        if (heading.level <= 2) {
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(thickness = 1.dp, color = MdBorder)
        }
    }
}

@Composable
private fun QuoteBlock(
    quote: MdBlock.Quote,
    fontScale: Float,
    uriHandler: androidx.compose.ui.platform.UriHandler,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp))
            .background(MdSurfaceElevated)
            .padding(vertical = 10.dp, horizontal = 12.dp),
    ) {
        Box(
            Modifier
                .width(3.dp)
                .heightIn(min = 20.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MdAccent),
        )
        Spacer(Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            quote.lines.forEach { inlines ->
                Text(
                    text = buildInlineAnnotated(inlines, uriHandler),
                    color = PreviewColors.OnBackground,
                    fontSize = (14.5f * fontScale).sp,
                    lineHeight = (23f * fontScale).sp,
                )
            }
        }
    }
}

@Composable
private fun ListItemBlock(
    item: MdBlock.ListItem,
    fontScale: Float,
    uriHandler: androidx.compose.ui.platform.UriHandler,
) {
    val indentDp = (item.indent.coerceIn(0, 4) * 16).dp
    Row(
        Modifier.fillMaxWidth().padding(start = indentDp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        when {
            item.checked != null -> {
                Box(
                    Modifier
                        .padding(top = 4.dp)
                        .size(16.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (item.checked) MdAccent.copy(alpha = 0.2f) else Color.Transparent)
                        .border(1.5.dp, if (item.checked) MdAccent else PreviewColors.Muted, RoundedCornerShape(4.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (item.checked) {
                        Icon(YunxiaIcons.Check, contentDescription = "已完成", tint = MdAccent, modifier = Modifier.size(11.dp))
                    }
                }
            }
            item.ordered -> {
                Text(
                    "${item.number ?: 1}.",
                    color = MdAccent,
                    fontSize = (15f * fontScale).sp,
                    lineHeight = (24f * fontScale).sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            else -> {
                Text(
                    "•",
                    color = MdAccent,
                    fontSize = (16f * fontScale).sp,
                    lineHeight = (24f * fontScale).sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Text(
            text = buildInlineAnnotated(item.inlines, uriHandler),
            color = PreviewColors.OnBackground,
            fontSize = (15.5f * fontScale).sp,
            lineHeight = (24f * fontScale).sp,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun CodeCard(block: MdBlock.CodeBlock, fontScale: Float, onCopy: () -> Unit) {
    val lang = block.language?.lowercase().orEmpty()
    val lines = remember(block.code, lang) {
        block.code.split('\n').map { CodeHighlighter.highlight(it, lang.ifEmpty { "txt" }) }
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MdSurface,
        border = BorderStroke(1.dp, MdBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(MdSurfaceElevated)
                    .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = block.language?.takeIf { it.isNotBlank() } ?: "代码",
                    style = MaterialTheme.typography.labelMedium,
                    color = PreviewColors.Muted,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = onCopy,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                ) {
                    Icon(YunxiaIcons.Copy, contentDescription = null, modifier = Modifier.size(14.dp), tint = MdAccent)
                    Spacer(Modifier.width(4.dp))
                    Text("复制", style = MaterialTheme.typography.labelMedium, color = MdAccent)
                }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                lines.forEach { annotated ->
                    Text(
                        text = annotated,
                        fontFamily = FontFamily.Monospace,
                        fontSize = (13f * fontScale).sp,
                        lineHeight = (20f * fontScale).sp,
                        color = PreviewColors.OnBackground,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun MarkdownTableBlock(
    table: MdBlock.Table,
    fontScale: Float,
    uriHandler: androidx.compose.ui.platform.UriHandler,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MdSurface,
        border = BorderStroke(1.dp, MdBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.horizontalScroll(rememberScrollState())) {
            Row(Modifier.background(MdSurfaceElevated)) {
                table.headers.forEach { cell ->
                    Text(
                        text = buildInlineAnnotated(cell, uriHandler),
                        color = PreviewColors.OnBackground,
                        fontSize = (13.5f * fontScale).sp,
                        lineHeight = (20f * fontScale).sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.widthIn(min = 96.dp, max = 240.dp).padding(horizontal = 12.dp, vertical = 9.dp),
                    )
                }
            }
            table.rows.forEachIndexed { idx, row ->
                HorizontalDivider(thickness = 0.5.dp, color = MdBorder)
                Row(Modifier.background(if (idx % 2 == 1) MdSurfaceElevated else MdSurface)) {
                    row.forEach { cell ->
                        Text(
                            text = buildInlineAnnotated(cell, uriHandler),
                            color = PreviewColors.OnBackground,
                            fontSize = (13.5f * fontScale).sp,
                            lineHeight = (20f * fontScale).sp,
                            modifier = Modifier.widthIn(min = 96.dp, max = 240.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkdownImageBlock(block: MdBlock.Image, file: FileItem.File?, urls: PreviewUrls) {
    val resolvedUrl = remember(block.url, file) {
        when {
            block.url.startsWith("https://") || block.url.startsWith("http://") -> block.url
            file != null -> urls.resolveRelativeImageUrl(file, block.url)
            else -> null
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (resolvedUrl != null) {
            val context = LocalContext.current
            val request = remember(resolvedUrl) {
                ImageRequest.Builder(context).data(resolvedUrl).crossfade(true).build()
            }
            AsyncImage(
                model = request,
                contentDescription = block.alt.ifBlank { "图片" },
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 80.dp, max = 420.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MdSurface),
            )
        }
        if (block.alt.isNotBlank()) {
            Text(
                block.alt,
                style = MaterialTheme.typography.labelMedium,
                color = PreviewColors.Muted,
            )
        }
    }
}

@Composable
private fun buildInlineAnnotated(
    inlines: List<MdInline>,
    uriHandler: androidx.compose.ui.platform.UriHandler,
): AnnotatedString {
    val ink = PreviewColors.OnBackground
    val mute = PreviewColors.Muted
    val accent = MdAccent
    val codeBg = MdSurfaceElevated
    return buildAnnotatedString {
        val linkStyle = TextLinkStyles(
            style = SpanStyle(color = accent, textDecoration = TextDecoration.Underline),
        )
        for (span in inlines) {
            when (span) {
                is MdInline.Text -> append(span.text)
                is MdInline.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = ink)) { append(span.text) }
                is MdInline.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(span.text) }
                is MdInline.BoldItalic -> withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic, color = ink)) {
                    append(span.text)
                }
                is MdInline.Strike -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough, color = mute)) {
                    append(span.text)
                }
                is MdInline.Code -> withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = codeBg,
                        color = ink,
                    ),
                ) {
                    append(" ${span.code} ")
                }
                is MdInline.Link -> {
                    val safeUrl = span.url
                    withLink(
                        LinkAnnotation.Url(
                            url = safeUrl,
                            styles = linkStyle,
                            linkInteractionListener = {
                                if (safeUrl.startsWith("http://") || safeUrl.startsWith("https://")) {
                                    runCatching { uriHandler.openUri(safeUrl) }
                                }
                            },
                        ),
                    ) {
                        append(span.label)
                    }
                }
            }
        }
    }
}
