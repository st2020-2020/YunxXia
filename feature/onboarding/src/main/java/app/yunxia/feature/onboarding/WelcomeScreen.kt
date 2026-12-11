package app.yunxia.feature.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.yunxia.core.data.CredentialType
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.designsystem.theme.YunxiaTheme

internal const val CreateRamUserUrl = "https://help.aliyun.com/zh/ram/user-guide/create-a-ram-user"

@Composable
internal fun WelcomeContent(onAddAccount: (CredentialType) -> Unit) {
    val uriHandler = LocalUriHandler.current
    WelcomeLayout(
        onAddAccessKey = { onAddAccount(CredentialType.AccessKey) },
        onAddSts = { onAddAccount(CredentialType.Sts) },
        onHelp = { uriHandler.openUri(CreateRamUserUrl) },
    )
}

@Composable
internal fun WelcomeLayout(onAddAccessKey: () -> Unit, onAddSts: () -> Unit, onHelp: () -> Unit) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(
            Modifier.weight(1f).fillMaxWidth().statusBarsPadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                Modifier.size(72.dp).clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(YunxiaIcons.Bucket, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(40.dp))
            }
            Text(
                "把 OSS 装进口袋",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                "像用手机文件夹一样，浏览、上传、预览和分享你的阿里云 OSS 文件。",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                FeatureRow(YunxiaIcons.Folder, "像文件夹一样浏览", "Bucket、文件夹、缩略图，一指就到")
                FeatureRow(YunxiaIcons.Upload, "上传和下载不怕断", "大文件分片传输，断网后自动续传")
                FeatureRow(YunxiaIcons.Link, "预览和分享链接", "图片、视频、PDF 直接看，链接一键复制")
            }
            SecurityNote(onHelp, Modifier.padding(top = 8.dp))
        }
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Button(onClick = onAddAccessKey, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text("添加阿里云账号")
            }
            TextButton(onClick = onAddSts, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("我有 STS 临时凭证")
            }
        }
    }
}

@Composable
private fun FeatureRow(icon: ImageVector, title: String, subtitle: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(24.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = YunxiaTheme.colors.mutedText)
        }
    }
}

@Composable
private fun SecurityNote(onHelp: () -> Unit, modifier: Modifier = Modifier) {
    val colors = YunxiaTheme.colors
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.successContainer).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(YunxiaIcons.Shield, null, tint = colors.onSuccessContainer, modifier = Modifier.size(24.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "建议使用 RAM 子账号的 AccessKey，只授予需要的 Bucket 权限。密钥加密保存在本机，云匣没有自己的服务器，不会上传你的密钥。",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSuccessContainer,
            )
            Text(
                "怎么创建子账号",
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSuccessContainer,
                textDecoration = TextDecoration.Underline,
                modifier = Modifier.heightIn(min = 48.dp).clickable(onClick = onHelp).padding(vertical = 14.dp),
            )
        }
    }
}

@Preview(showBackground = true, heightDp = 780)
@Composable
private fun WelcomePreview() = YunxiaTheme { WelcomeLayout({}, {}, {}) }

@Preview(showBackground = true, heightDp = 780, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WelcomeDarkPreview() = YunxiaTheme(darkTheme = true) { WelcomeLayout({}, {}, {}) }
