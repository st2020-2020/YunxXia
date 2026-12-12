package app.yunxia.feature.settings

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.yunxia.core.data.Account
import app.yunxia.core.data.CredentialType
import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.UiError
import app.yunxia.core.designsystem.component.AvatarInitial
import app.yunxia.core.designsystem.component.BadgeTone
import app.yunxia.core.designsystem.component.ConfirmDialog
import app.yunxia.core.designsystem.component.InfoBanner
import app.yunxia.core.designsystem.component.YxAction
import app.yunxia.core.designsystem.format.formatShortDate
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.designsystem.theme.YunxiaTheme

internal fun Account.subtitle(nowMillis: Long): String = when (type) {
    CredentialType.AccessKey -> "AccessKey · $accessKeyIdMasked"
    CredentialType.Sts -> {
        val expiry = stsExpiresAtMillis?.let { if (it <= nowMillis) "已过期" else "${formatShortDate(it, nowMillis)} 过期" }
        listOfNotNull("STS 临时凭证", accessKeyIdMasked, expiry).joinToString(" · ")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountsContent(
    state: AccountsUiState,
    onBack: () -> Unit,
    onAddAccount: () -> Unit,
    onEditAccount: (String) -> Unit,
    onSwitch: (String) -> Unit,
    onRemove: (String) -> Unit,
    onDismissError: () -> Unit,
    nowMillis: Long = System.currentTimeMillis(),
) {
    var deleting by remember { mutableStateOf<Account?>(null) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopAppBar(
            title = { Text("账号管理") },
            navigationIcon = { IconButton(onBack) { Icon(YunxiaIcons.Back, "返回") } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
        state.error?.let {
            InfoBanner(
                YunxiaIcons.Warning, "${it.title}：${it.message}",
                Modifier.padding(horizontal = 24.dp, vertical = 8.dp), BadgeTone.Error, YxAction("知道了", onDismissError),
            )
        }
        LazyColumn(Modifier.weight(1f).navigationBarsPadding()) {
            items(state.accounts, key = { it.id }) { account ->
                AccountRow(
                    account = account,
                    isCurrent = account.id == state.currentId,
                    nowMillis = nowMillis,
                    onClick = { onSwitch(account.id) },
                    onEdit = { onEditAccount(account.id) },
                    onDelete = { deleting = account },
                )
            }
            item {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = onAddAccount).padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Icon(YunxiaIcons.UserPlus, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(8.dp))
                    Text("添加账号", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }

    deleting?.let { account ->
        ConfirmDialog(
            title = "删除账号“${account.displayName()}”？",
            message = "本机保存的密钥会一起删除，OSS 上的文件不受影响。",
            confirmText = "删除",
            icon = YunxiaIcons.Trash,
            destructive = true,
            onConfirm = { onRemove(account.id); deleting = null },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun AccountRow(
    account: Account,
    isCurrent: Boolean,
    nowMillis: Long,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable(onClick = onClick).padding(start = 24.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AvatarInitial(account.displayName().take(1), account.colorIndex)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(account.displayName(), style = MaterialTheme.typography.bodyLarge, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                if (isCurrent) Icon(YunxiaIcons.CheckCircle, "当前账号", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(0.dp))
            }
            Text(
                account.subtitle(nowMillis), style = MaterialTheme.typography.bodyMedium,
                color = YunxiaTheme.colors.mutedText, maxLines = 1,
            )
        }
        IconButton(onClick = { menu = true }) {
            Icon(YunxiaIcons.More, "更多操作")
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("编辑") },
                    leadingIcon = { Icon(YunxiaIcons.Edit, null) },
                    onClick = { menu = false; onEdit() },
                )
                DropdownMenuItem(
                    text = { Text("删除", color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(YunxiaIcons.Trash, null, tint = MaterialTheme.colorScheme.error) },
                    onClick = { menu = false; onDelete() },
                )
            }
        }
    }
}

private const val PreviewNow = 1_800_000_000_000L

@Preview(showBackground = true)
@Composable
private fun AccountsPreview() = YunxiaTheme {
    val sts = PreviewAccount.copy(
        id = "2", name = "临时访问", type = CredentialType.Sts, colorIndex = 2,
        accessKeyIdMasked = "STS.NU••••Zq9", stsExpiresAtMillis = PreviewNow + 3_600_000,
    )
    AccountsContent(
        AccountsUiState(listOf(PreviewAccount, sts), "1"),
        {}, {}, {}, {}, {}, {}, nowMillis = PreviewNow,
    )
}

@Preview(showBackground = true)
@Composable
private fun AccountsErrorPreview() = YunxiaTheme(darkTheme = true) {
    AccountsContent(
        AccountsUiState(
            listOf(PreviewAccount), "1",
            UiError(ErrorKind.Unknown, "删除失败", "本机密钥没有清除，请重试。"),
        ),
        {}, {}, {}, {}, {}, {}, nowMillis = PreviewNow,
    )
}
