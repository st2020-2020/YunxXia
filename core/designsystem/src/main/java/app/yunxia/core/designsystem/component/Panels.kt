package app.yunxia.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.designsystem.theme.YunxiaPreviewTheme
import app.yunxia.core.designsystem.theme.YunxiaTheme

/** Centered empty-list placeholder with optional tonal action button. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    action: YxAction? = null,
) {
    Column(
        modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Box(
            Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(32.dp)) }
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = YunxiaTheme.colors.mutedText, textAlign = TextAlign.Center)
        if (action != null) {
            Button(onClick = action.onClick, modifier = Modifier.padding(top = 8.dp)) { Text(action.label) }
        }
    }
}

/**
 * Full error layout (AccessDenied style): lock in errorContainer circle, title, explanation, small [code],
 * copyable [codeBlock] card (policy JSON), copyable [requestId], and two actions.
 */
@Composable
fun ErrorPanel(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = YunxiaIcons.Lock,
    code: String? = null,
    requestId: String? = null,
    codeBlock: String? = null,
    primaryAction: YxAction? = null,
    secondaryAction: YxAction? = null,
) {
    val copy = rememberCopier()
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.errorContainer),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(32.dp)) }
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
        Text(message, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (code != null) Text(code, style = MaterialTheme.typography.labelMedium, color = YunxiaTheme.colors.mutedText)
        if (codeBlock != null) {
            Column(
                Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow).padding(start = 16.dp, top = 4.dp, bottom = 12.dp, end = 4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("建议的权限策略", style = MaterialTheme.typography.labelMedium, color = YunxiaTheme.colors.mutedText, modifier = Modifier.weight(1f))
                    TextButton(onClick = { copy(codeBlock) }) {
                        Icon(YunxiaIcons.Copy, null, Modifier.size(16.dp))
                        Text("复制", Modifier.padding(start = 6.dp))
                    }
                }
                Text(codeBlock, style = YunxiaTheme.mono, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(end = 12.dp))
            }
        }
        if (requestId != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("请求 ID  $requestId", style = YunxiaTheme.mono, color = YunxiaTheme.colors.mutedText, modifier = Modifier.weight(1f, fill = false))
                IconButton(onClick = { copy(requestId) }) {
                    Icon(YunxiaIcons.Copy, "复制请求 ID", Modifier.size(18.dp), tint = YunxiaTheme.colors.mutedText)
                }
            }
        }
        if (primaryAction != null || secondaryAction != null) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (secondaryAction != null) OutlinedButton(secondaryAction.onClick, Modifier.weight(1f)) { Text(secondaryAction.label) }
                if (primaryAction != null) Button(primaryAction.onClick, Modifier.weight(1f)) { Text(primaryAction.label) }
            }
        }
    }
}

@YxPreviews
@Composable
private fun PanelsPreview() = YunxiaPreviewTheme {
    Column {
        EmptyState(YunxiaIcons.Folder, "这个文件夹是空的", "点右下角「上传」添加文件", action = YxAction("上传") {})
        ErrorPanel(
            title = "没有写入这个目录的权限",
            message = "当前子账号缺少 oss:PutObject 权限。",
            code = "AccessDenied",
            requestId = "6573A1B2C3D4E5F6",
            codeBlock = "{\n  \"Action\": [\"oss:PutObject\"],\n  \"Effect\": \"Allow\"\n}",
            primaryAction = YxAction("重试") {},
            secondaryAction = YxAction("打开 RAM 控制台") {},
        )
    }
}
