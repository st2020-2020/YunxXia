package app.yunxia.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.designsystem.theme.YunxiaPreviewTheme

/** Single-choice chips (selected = primaryContainer with a check). Scrolls horizontally. */
@Composable
fun ChoiceChipRow(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            val shape = CircleShape
            Row(
                Modifier.heightIn(min = 48.dp).clip(shape)
                    .then(if (on) Modifier.background(MaterialTheme.colorScheme.primaryContainer)
                    else Modifier.border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape))
                    .selectable(on, role = Role.RadioButton, onClick = { onSelect(i) })
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (on) Icon(YunxiaIcons.Check, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(
                    label, style = MaterialTheme.typography.labelLarge,
                    color = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Use equal segments when possible, then share available space by measured label width. */
@Composable
fun SegmentedChoice(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return
    val measure = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    BoxWithConstraints(
        modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer).padding(4.dp),
    ) {
        val available = constraints.maxWidth
        val labels = options.map { measure.measure(it, style = style, maxLines = 1).size.width }
        fun widths(padding: Int) = with(density) {
            labels.map { maxOf(48.dp.roundToPx(), it + padding.dp.roundToPx()) }
        }
        val minima = widths(16).takeIf { it.sum() <= available } ?: widths(8)
        val indices = options.indices.toList()
        val lines = when {
            minima.sum() <= available -> listOf(indices)
            else -> {
                val pairs = indices.chunked((indices.size + 1) / 2)
                if (pairs.all { row -> row.sumOf { minima[it] } <= available }) pairs else indices.chunked(1)
            }
        }
        Column {
            lines.forEach { line ->
                val equal = line.maxOf { minima[it] } * line.size <= available
                val spare = if (equal) available else (available - line.sumOf { minima[it] }).coerceAtLeast(0)
                Row(Modifier.fillMaxWidth()) {
                    line.forEachIndexed { index, i ->
                        val on = i == selected
                        val width = (if (equal) 0 else minima[i]) + spare / line.size + if (index < spare % line.size) 1 else 0
                        Row(
                            Modifier.width(with(density) { width.coerceAtMost(available).toDp() }).heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(if (on) MaterialTheme.colorScheme.surface else Color.Transparent)
                                .selectable(on, role = Role.RadioButton, onClick = { onSelect(i) }),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Text(options[i], style = style, modifier = Modifier.padding(vertical = 8.dp),
                                textAlign = TextAlign.Center,
                                color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        }
    }
}

@YxPreviews
@Composable
private fun ChoicesPreview() = YunxiaPreviewTheme {
    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ChoiceChipRow(listOf("全部", "图片", "视频", "文档"), 1, {})
        SegmentedChoice(listOf("AccessKey", "STS 临时凭证"), 0, {})
    }
}
