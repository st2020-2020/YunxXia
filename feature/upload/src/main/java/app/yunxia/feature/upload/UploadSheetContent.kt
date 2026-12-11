package app.yunxia.feature.upload

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.yunxia.core.data.ConflictPolicy
import app.yunxia.core.data.LinkFormat
import app.yunxia.core.data.NamingRule
import app.yunxia.core.data.UploadItem
import app.yunxia.core.designsystem.component.ChoiceChipRow
import app.yunxia.core.designsystem.component.ConfirmDialog
import app.yunxia.core.designsystem.component.FileTileKind
import app.yunxia.core.designsystem.component.FileTypeTile
import app.yunxia.core.designsystem.component.SwitchRow
import app.yunxia.core.designsystem.format.formatBytes
import app.yunxia.core.designsystem.format.formatCount
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.designsystem.theme.YunxiaTheme
import app.yunxia.core.oss.StorageClass
import coil3.compose.AsyncImage

/** Callbacks of the sheet; the host wires them to launchers and the ViewModel. */
internal class UploadActions(
    val onChangeTarget: () -> Unit = {},
    val onPickMedia: () -> Unit = {},
    val onPickFiles: () -> Unit = {},
    val onTakePhoto: () -> Unit = {},
    val onNewFolder: () -> Unit = {},
    val onNaming: (NamingRule) -> Unit = {},
    val onConflict: (ConflictPolicy) -> Unit = {},
    val onStorage: (StorageClass) -> Unit = {},
    val onCompress: (Boolean) -> Unit = {},
    val onCopyFormat: (LinkFormat?) -> Unit = {},
    val onRemoveIncoming: (String) -> Unit = {},
    val onSubmit: () -> Unit = {},
    val onFolderName: (String) -> Unit = {},
    val onFolderConfirm: () -> Unit = {},
    val onFolderDismiss: () -> Unit = {},
)

private val NamingRules = listOf(NamingRule.Keep, NamingRule.Timestamp, NamingRule.Random)
private val NamingLabels = listOf("保留原名", "时间戳", "随机串")
private val CopyFormats = listOf(LinkFormat.Url, LinkFormat.Markdown, LinkFormat.Html, null)
private val CopyLabels = listOf("URL", "Markdown", "HTML", "不复制")

private class MenuChoice<T>(val value: T, val label: String, val description: String)

private val ConflictChoices = listOf(
    MenuChoice(ConflictPolicy.AutoRename, "自动加序号", "已有同名文件时两个都保留，新文件名后加 (1)"),
    MenuChoice(ConflictPolicy.Overwrite, "覆盖", "直接替换已有文件，替换后无法恢复"),
    MenuChoice(ConflictPolicy.Skip, "跳过", "已有同名文件时不上传这个文件"),
)

private val StorageChoices = listOf(
    MenuChoice(StorageClass.Standard, "标准", "常用文件，随时读取"),
    MenuChoice(StorageClass.IA, "低频访问", "很少读取，存储更便宜，最少计费 30 天"),
    MenuChoice(StorageClass.Archive, "归档", "长期留存，读取前需要先解冻，最少计费 60 天"),
)

/** Stateless sheet body (spec 5): target, sources or incoming list, options, footnote. */
@Composable
internal fun UploadSheetContent(
    state: UploadUiState,
    actions: UploadActions,
    nowMillis: Long,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            TargetRow(state.target.ossPath, actions.onChangeTarget)
            if (state.shareMode) {
                IncomingList(state, actions.onRemoveIncoming)
            } else {
                SourceTiles(actions)
            }
            HorizontalDivider(Modifier.padding(top = 8.dp), color = YunxiaTheme.colors.divider)
            OptionsSection(state, actions, nowMillis)
            Text(
                "照片和视频通过系统照片选择器选取，云匣不需要读取你的整个相册。",
                style = MaterialTheme.typography.bodySmall, color = YunxiaTheme.colors.mutedText,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
        if (state.shareMode) {
            Button(
                onClick = actions.onSubmit,
                enabled = state.incoming.isNotEmpty() && !state.submitting,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).height(52.dp),
            ) { Text("上传 ${state.incoming.size} 个文件") }
        }
    }
    state.newFolder?.let { dialog ->
        ConfirmDialog(
            title = "新建文件夹",
            message = "将在 ${state.target.ossPath} 下创建。",
            confirmText = if (dialog.busy) "创建中…" else "创建",
            onConfirm = actions.onFolderConfirm,
            onDismiss = actions.onFolderDismiss,
            icon = YunxiaIcons.FolderPlus,
            confirmEnabled = dialog.name.isNotBlank() && !dialog.busy,
        ) {
            OutlinedTextField(
                value = dialog.name,
                onValueChange = actions.onFolderName,
                label = { Text("文件夹名称") },
                singleLine = true,
                isError = dialog.error != null,
                supportingText = dialog.error?.let { { Text(it) } },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
        }
    }
}

@Composable
private fun TargetRow(ossPath: String, onChange: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("上传到", style = MaterialTheme.typography.labelMedium, color = YunxiaTheme.colors.mutedText)
            Text(ossPath, style = YunxiaTheme.mono, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TextButton(onChange) { Text("更改") }
    }
}

@Composable
private fun SourceTiles(actions: UploadActions) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SourceTile(YunxiaIcons.Photo, "照片和视频", actions.onPickMedia, Modifier.weight(1f))
        SourceTile(YunxiaIcons.File, "文件", actions.onPickFiles, Modifier.weight(1f))
        SourceTile(YunxiaIcons.Camera, "拍照", actions.onTakePhoto, Modifier.weight(1f))
        SourceTile(YunxiaIcons.FolderPlus, "新建文件夹", actions.onNewFolder, Modifier.weight(1f))
    }
}

@Composable
private fun SourceTile(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.heightIn(min = 88.dp).clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer) }
        Text(
            label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun IncomingList(state: UploadUiState, onRemove: (String) -> Unit) {
    val shown = state.incoming.take(MAX_LISTED_FILES)
    val more = state.incoming.size - shown.size
    Column(Modifier.padding(top = 8.dp)) {
        Text(
            "${formatCount(state.incoming.size.toLong())} 个文件 · 共 ${formatBytes(state.incomingBytes)}",
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        shown.forEach { IncomingRow(it, onRemove) }
        if (more > 0) {
            Text(
                "还有 $more 个文件",
                style = MaterialTheme.typography.bodyMedium, color = YunxiaTheme.colors.mutedText,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun IncomingRow(item: UploadItem, onRemove: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val kind = tileKindFor(item.mimeType, item.displayName)
        Box(Modifier.size(44.dp)) {
            FileTypeTile(kind)
            if (kind == FileTileKind.Image) {
                AsyncImage(
                    model = item.uri, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)),
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(item.displayName, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (item.size > 0) formatBytes(item.size) else "大小未知",
                style = MaterialTheme.typography.bodySmall, color = YunxiaTheme.colors.mutedText,
            )
        }
        IconButton({ onRemove(item.uri) }) {
            Icon(YunxiaIcons.Close, "移除 ${item.displayName}", Modifier.size(20.dp), tint = YunxiaTheme.colors.mutedText)
        }
    }
}

@Composable
private fun OptionsSection(state: UploadUiState, actions: UploadActions, nowMillis: Long) {
    val o = state.options
    val sample = state.incoming.firstOrNull()?.displayName ?: SAMPLE_FILE_NAME
    Column(Modifier.padding(top = 12.dp)) {
        Text(
            "文件命名", style = MaterialTheme.typography.labelLarge, color = YunxiaTheme.colors.mutedText,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        ChoiceChipRow(NamingLabels, NamingRules.indexOf(o.naming).coerceAtLeast(0), { actions.onNaming(NamingRules[it]) })
        Text(
            namingPreviewLine(sample, o.naming, nowMillis),
            style = YunxiaTheme.mono, color = YunxiaTheme.colors.mutedText,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        MenuRow(YunxiaIcons.Copy, "同名文件", ConflictChoices, o.conflict, actions.onConflict)
        MenuRow(YunxiaIcons.Archive, "存储类型", StorageChoices, o.storageClass, actions.onStorage)
        SwitchRow(
            icon = YunxiaIcons.Image, title = "上传前压缩图片", checked = o.compressImages,
            onCheckedChange = actions.onCompress, subtitle = "压缩后再上传，节省流量；手机里的原图不受影响",
        )
        Text(
            "上传完成后复制链接", style = MaterialTheme.typography.labelLarge, color = YunxiaTheme.colors.mutedText,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
        )
        ChoiceChipRow(CopyLabels, CopyFormats.indexOf(o.copyLinkFormat), { actions.onCopyFormat(CopyFormats[it]) })
    }
}

@Composable
private fun <T> MenuRow(
    icon: ImageVector,
    title: String,
    choices: List<MenuChoice<T>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val current = choices.firstOrNull { it.value == selected } ?: choices.last()
    Box {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.DropdownList) { expanded = true }
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(current.description, style = MaterialTheme.typography.bodySmall, color = YunxiaTheme.colors.mutedText, maxLines = 2)
            }
            Text(current.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            Icon(YunxiaIcons.ChevronDown, null, Modifier.size(18.dp), tint = YunxiaTheme.colors.mutedText)
        }
        DropdownMenu(expanded, { expanded = false }) {
            choices.forEach { choice ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(choice.label, style = MaterialTheme.typography.bodyLarge)
                            Text(choice.description, style = MaterialTheme.typography.bodySmall, color = YunxiaTheme.colors.mutedText)
                        }
                    },
                    leadingIcon = {
                        if (choice.value == selected) Icon(YunxiaIcons.Check, "已选", Modifier.size(18.dp))
                        else Box(Modifier.size(18.dp))
                    },
                    onClick = {
                        expanded = false
                        onSelect(choice.value)
                    },
                )
            }
        }
    }
}
