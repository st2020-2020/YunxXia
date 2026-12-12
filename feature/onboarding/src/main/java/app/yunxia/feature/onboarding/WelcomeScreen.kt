package app.yunxia.feature.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.yunxia.core.data.CredentialType
import app.yunxia.core.designsystem.component.YunxiaBrandMark
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.designsystem.theme.YunxiaTheme

internal const val CreateRamUserUrl = "https://help.aliyun.com/zh/ram/user-guide/create-a-ram-user"

@Composable
internal fun WelcomeContent(onAddAccount: (CredentialType) -> Unit, onUpdate: () -> Unit, updateHint: String?) {
    val uriHandler = LocalUriHandler.current
    WelcomeLayout(
        onAddAccessKey = { onAddAccount(CredentialType.AccessKey) },
        onAddSts = { onAddAccount(CredentialType.Sts) },
        onHelp = { uriHandler.openUri(CreateRamUserUrl) },
        onUpdate = onUpdate,
        updateHint = updateHint,
    )
}

@Composable
internal fun WelcomeLayout(
    onAddAccessKey: () -> Unit,
    onAddSts: () -> Unit,
    onHelp: () -> Unit,
    onUpdate: () -> Unit = {},
    updateHint: String? = null,
) {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding(),
    ) {
        TextButton(onClick = onUpdate, modifier = Modifier.align(Alignment.End).padding(horizontal = 16.dp)) {
            Text(updateHint ?: "应用更新", color = if (updateHint == null) YunxiaTheme.colors.mutedText
                else MaterialTheme.colorScheme.primary)
        }
        WelcomeBody(onAddAccessKey, onAddSts, onHelp)
    }
}

@Composable
private fun WelcomeBody(onAddAccessKey: () -> Unit, onAddSts: () -> Unit, onHelp: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val compact = maxHeight < 580.dp || (maxHeight < 730.dp && LocalDensity.current.fontScale > 1.2f)
        if (maxWidth >= 560.dp && maxHeight < 480.dp) {
            // Keep the whole layout scrollable in short windows, including with maximum font scaling.
            Row(
                Modifier.widthIn(max = 920.dp).fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WelcomeBrand(Modifier.weight(.86f), compact = true)
                Column(Modifier.weight(1.14f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecurityNote(onHelp, compact = true)
                    AccountActions(onAddAccessKey, onAddSts)
                }
            }
        } else {
            Column(Modifier.widthIn(max = 560.dp).fillMaxSize().padding(horizontal = 24.dp)) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(vertical = if (compact) 12.dp else 24.dp),
                    verticalArrangement = Arrangement.spacedBy(if (compact) 16.dp else 24.dp, Alignment.CenterVertically),
                ) {
                    WelcomeBrand(Modifier.fillMaxWidth(), compact)
                    SecurityNote(onHelp, compact)
                }
                AccountActions(onAddAccessKey, onAddSts, Modifier.padding(vertical = 12.dp))
            }
        }
    }
}

@Composable
private fun WelcomeBrand(modifier: Modifier, compact: Boolean) {
    Column(
        modifier, horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 16.dp),
    ) {
        YunxiaBrandMark(size = if (compact) 64.dp else 96.dp)
        Text("云匣", style = MaterialTheme.typography.headlineLarge)
        Text(
            if (compact) "连接阿里云 OSS\n管理和分享文件" else "连接阿里云 OSS，浏览、上传和分享文件。",
            style = MaterialTheme.typography.bodyLarge, color = YunxiaTheme.colors.mutedText,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun AccountActions(onAddAccessKey: () -> Unit, onAddSts: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Button(onClick = onAddAccessKey, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text("添加阿里云账号", textAlign = TextAlign.Center)
        }
        TextButton(onClick = onAddSts, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("我有 STS 临时凭证", textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun SecurityNote(onHelp: () -> Unit, compact: Boolean) {
    val colors = YunxiaTheme.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.successContainer)
            .padding(horizontal = if (compact) 12.dp else 16.dp, vertical = if (compact) 8.dp else 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(YunxiaIcons.Shield, null, tint = colors.onSuccessContainer, modifier = Modifier.size(24.dp))
        Column(verticalArrangement = Arrangement.spacedBy(if (compact) 0.dp else 4.dp)) {
            Text(
                "密钥仅在本机加密保存。建议使用 RAM 子账号，只授权所需空间。",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSuccessContainer,
            )
            Box(Modifier.heightIn(min = 48.dp).clickable(onClick = onHelp), contentAlignment = Alignment.CenterStart) {
                Text(
                    "怎么创建子账号",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    textDecoration = TextDecoration.Underline,
                )
            }
        }
    }
}

@Preview(showBackground = true, heightDp = 780)
@Composable
private fun WelcomePreview() = YunxiaTheme { WelcomeLayout({}, {}, {}) }

@Preview(showBackground = true, heightDp = 780, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WelcomeDarkPreview() = YunxiaTheme(darkTheme = true) { WelcomeLayout({}, {}, {}) }
