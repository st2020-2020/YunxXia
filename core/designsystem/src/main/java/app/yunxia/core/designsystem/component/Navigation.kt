package app.yunxia.core.designsystem.component

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.designsystem.theme.YunxiaPreviewTheme

/** Pill search field that only reacts to taps (opens the real search screen). [trailing] is e.g. an avatar. */
@Composable
fun YxSearchBar(
    placeholder: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().height(56.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick).padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(YunxiaIcons.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
        Text(
            placeholder, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
        )
        trailing?.invoke()
    }
}

/**
 * Path chips: first item (the bucket) carries a bucket glyph, the last is highlighted. Scrolls to the end
 * when [items] change. Index 0 is the bucket root.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Breadcrumbs(
    items: List<String>,
    onClick: (index: Int) -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (index: Int) -> Unit = {},
) {
    val scroll = rememberScrollState()
    LaunchedEffect(items) { snapshotFlow { scroll.maxValue }.collect { scroll.scrollTo(it) } }
    Row(
        modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { i, name ->
            val current = i == items.lastIndex
            if (i > 0) {
                Icon(
                    YunxiaIcons.ChevronRight, null, tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(horizontal = 2.dp).size(16.dp),
                )
            }
            Row(
                Modifier.height(32.dp).clip(RoundedCornerShape(8.dp))
                    .background(if (current) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .combinedClickable(onClick = { onClick(i) }, onLongClick = { onLongClick(i) })
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (i == 0) Icon(YunxiaIcons.Bucket, null, modifier = Modifier.size(16.dp),
                    tint = if (current) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary)
                Text(
                    name, style = MaterialTheme.typography.labelLarge, maxLines = 1,
                    color = if (current) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@YxPreviews
@Composable
private fun NavigationPreview() = YunxiaPreviewTheme {
    Box(Modifier.padding(8.dp)) {
        androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            YxSearchBar("搜索 Bucket 或最近文件", {}, trailing = { AvatarInitial("个", 0, 40.dp) })
            Breadcrumbs(listOf("my-photos", "2026", "旅行", "云南"), {})
        }
    }
}
