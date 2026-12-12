package app.yunxia.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.yunxia.core.data.LocalDataGraph
import app.yunxia.core.designsystem.component.*
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.designsystem.theme.YunxiaTheme

@Composable
fun HistoryScreen(onBack: () -> Unit) {
    val graph = LocalDataGraph.current
    val account = remember { graph.accounts.current.value } ?: return
    val record = graph.history
    val state by remember(account.id) { record.observe(account.id) }.collectAsStateWithLifecycle()
    var confirming by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(YunxiaIcons.Back, "返回") }
            Text("本机记录", style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AvatarInitial(account.displayName().take(1), account.colorIndex)
                Text(account.displayName(), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Text("各账号的记录分开保存在本机。", style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center, color = YunxiaTheme.colors.mutedText)
            }
            SwitchRow(YunxiaIcons.Clock, "记住最近访问", state.enabled,
                { record.setEnabled(account.id, it) },
                subtitle = if (state.enabled) "记录文件、目录、阅读位置、搜索词和上次上传位置。" else "已暂停记录。重新开启后可查看之前的记录。")
            HorizontalDivider(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), color = YunxiaTheme.colors.divider)
            SettingsRow(YunxiaIcons.Trash, "清空本机记录", { confirming = true },
                subtitle = if (state.hasRecords) "不会删除云端文件或常用收藏。" else "此账号暂无本机记录。")
            if (state.saveFailed) InfoBanner(YunxiaIcons.Warning, "更改未能保存，请检查设备存储空间后重试。")
        }
    }
    if (confirming) ConfirmDialog(
        "清空本机记录？",
        "仅清空「${account.displayName()}」的访问记录、阅读位置、搜索词和上次上传位置。不会删除云端文件或常用收藏。",
        "确认清空",
        onConfirm = { record.clear(account.id); confirming = false },
        onDismiss = { confirming = false },
    )
}
