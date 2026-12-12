package app.yunxia.feature.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.yunxia.core.data.CredentialType
import app.yunxia.core.designsystem.component.YunxiaBrandMark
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
            YunxiaBrandMark(Modifier.align(Alignment.CenterHorizontally), size = 248.dp)
            Text(
                "云匣", style = MaterialTheme.typography.headlineLarge,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Text(
                "连接阿里云 OSS，浏览、上传和分享文件。",
                style = MaterialTheme.typography.bodyLarge, color = YunxiaTheme.colors.mutedText,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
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
private fun SecurityNote(onHelp: () -> Unit, modifier: Modifier = Modifier) {
    val colors = YunxiaTheme.colors
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.successContainer).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(YunxiaIcons.Shield, null, tint = colors.onSuccessContainer, modifier = Modifier.size(24.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "密钥仅在本机加密保存。建议使用 RAM 子账号，只授权需要访问的 Bucket。",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSuccessContainer,
            )
            Text(
                "怎么创建子账号",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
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
