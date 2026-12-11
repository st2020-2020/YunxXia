package app.yunxia.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.designsystem.theme.YunxiaPreviewTheme
import app.yunxia.core.designsystem.theme.YunxiaTheme

/** Colour intent of a [StatusBadge] or [InfoBanner]. */
enum class BadgeTone { Neutral, Warning, Archive, Success, Error }

@Composable
private fun BadgeTone.colors(): Pair<Color, Color> {
    val c = YunxiaTheme.colors
    val m = MaterialTheme.colorScheme
    return when (this) {
        BadgeTone.Neutral -> m.secondaryContainer to m.onSecondaryContainer
        BadgeTone.Warning -> c.warningContainer to c.onWarningContainer
        BadgeTone.Archive -> c.archiveContainer to c.onArchiveContainer
        BadgeTone.Success -> c.successContainer to c.onSuccessContainer
        BadgeTone.Error -> m.errorContainer to m.onErrorContainer
    }
}

/** Small pill for exceptions only (storage class, public ACL, failed count). */
@Composable
fun StatusBadge(text: String, tone: BadgeTone = BadgeTone.Neutral, modifier: Modifier = Modifier) {
    val (bg, fg) = tone.colors()
    Text(
        text, color = fg, style = MaterialTheme.typography.labelSmall, maxLines = 1,
        modifier = modifier.background(bg, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** Quiet section title (14sp, muted) with an optional trailing text action. */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier, action: YxAction? = null) {
    Row(
        modifier.fillMaxWidth().height(48.dp).padding(start = 16.dp, end = if (action != null) 4.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text, style = MaterialTheme.typography.titleSmall, color = YunxiaTheme.colors.mutedText,
            modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (action != null) TextButton(onClick = action.onClick) { Text(action.label) }
    }
}

/** Region group header in the bucket list (primary, 13sp, 32dp high). */
@Composable
fun RegionHeader(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(32.dp).padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
        Text(text, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

/** Inline banner (e.g. metered network): icon, text, optional action. */
@Composable
fun InfoBanner(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    tone: BadgeTone = BadgeTone.Warning,
    action: YxAction? = null,
) {
    val (bg, fg) = tone.colors()
    Row(
        modifier.fillMaxWidth().background(bg, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
        Text(text, color = fg, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (action != null) {
            Text(
                action.label, color = fg, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.clickable(onClick = action.onClick).padding(4.dp),
            )
        }
    }
}

@YxPreviews
@Composable
private fun LabelsPreview() = YunxiaPreviewTheme {
    Column(Modifier.padding(PaddingValues(8.dp)), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BadgeTone.entries.forEach { StatusBadge(it.name, it) }
        }
        SectionHeader("传输", action = YxAction("全部暂停") {})
        RegionHeader("华东1（杭州）")
        InfoBanner(YunxiaIcons.Wifi, "大文件正在等待 Wi-Fi", action = YxAction("立即下载") {})
    }
}
