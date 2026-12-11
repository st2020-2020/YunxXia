package app.yunxia.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.designsystem.theme.YunxiaTheme

/** Kinds of file/folder tile. */
enum class FileTileKind { Folder, Image, Video, Audio, Pdf, Text, Archive, Other }

/** Tonal square tile with a type glyph (video: dark tile with white play glyph). */
@Composable
fun FileTypeTile(
    kind: FileTileKind,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    cornerRadius: Dp = 10.dp,
) {
    val c = YunxiaTheme.colors
    val m = MaterialTheme.colorScheme
    val (bg: Color, fg: Color, icon: ImageVector) = when (kind) {
        FileTileKind.Folder -> Triple(c.tileFolderBg, c.tileFolderFg, YunxiaIcons.Folder)
        FileTileKind.Image -> Triple(m.secondaryContainer, m.onSecondaryContainer, YunxiaIcons.Image)
        FileTileKind.Video -> Triple(c.tileVideoBg, c.tileVideoFg, YunxiaIcons.Play)
        FileTileKind.Audio -> Triple(c.warningContainer, c.onWarningContainer, YunxiaIcons.Audio)
        FileTileKind.Pdf -> Triple(c.tileDocBg, c.tileDocFg, YunxiaIcons.Pdf)
        FileTileKind.Text -> Triple(c.tileTextBg, c.tileTextFg, YunxiaIcons.Code)
        FileTileKind.Archive -> Triple(c.tileArchiveBg, c.tileArchiveFg, YunxiaIcons.Archive)
        FileTileKind.Other -> Triple(m.surfaceContainerHigh, m.onSurfaceVariant, YunxiaIcons.File)
    }
    Box(
        modifier.size(size).clip(RoundedCornerShape(cornerRadius)).background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(size * 0.5f))
    }
}

@YxPreviews
@Composable
private fun FileTypeTilePreview() = app.yunxia.core.designsystem.theme.YunxiaPreviewTheme {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FileTileKind.entries.forEach { FileTypeTile(it) }
    }
}
