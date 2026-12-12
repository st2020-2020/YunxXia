package app.yunxia.update

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.yunxia.core.designsystem.component.ConfirmDialog
import app.yunxia.core.designsystem.component.GalleryEase
import app.yunxia.core.designsystem.component.SectionHeader
import app.yunxia.core.designsystem.component.SwitchRow
import app.yunxia.core.designsystem.component.TransferProgressBar
import app.yunxia.core.designsystem.component.YunxiaBrandMark
import app.yunxia.core.designsystem.format.formatBytes
import app.yunxia.core.designsystem.format.formatShortDate
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.designsystem.theme.YunxiaTheme
import kotlinx.coroutines.launch

private enum class Approval { Once, Automatic }

@Composable
internal fun UpdateScreen(updates: AppUpdates, onBack: () -> Unit) {
    val state by updates.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirm by rememberSaveable { mutableStateOf<Approval?>(null) }
    var pending by rememberSaveable { mutableStateOf<Approval?>(null) }
    val allowed = { context.packageManager.canRequestPackageInstalls() }
    LaunchedEffect(state.record.release?.version) { updates.seen() }

    fun approved(purpose: Approval) {
        updates.message(null)
        if (purpose == Approval.Automatic) {
            updates.setMode(UpdateMode.Install)
        } else {
            scope.launch { updates.install { context.startActivity(it) } }
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val purpose = pending ?: return@rememberLauncherForActivityResult
        pending = null
        if (allowed()) approved(purpose)
        else updates.message("未允许安装。你仍可从 GitHub 下载更新。")
    }

    UpdateContent(
        state, onBack, updates::refresh, updates::download, updates::cancelDownload,
        onInstall = { if (allowed()) approved(Approval.Once) else confirm = Approval.Once },
        onMode = { if (it == UpdateMode.Install) confirm = Approval.Automatic else updates.setMode(it) },
        onViewRelease = {
            val page = state.record.release?.pageUrl ?: RELEASES_URL
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, page.toUri()))
            } catch (_: RuntimeException) {
                updates.message("未找到可以打开 GitHub 的浏览器")
            }
        },
    )
    confirm?.let { purpose ->
        val automatic = purpose == Approval.Automatic
        val granted = allowed()
        ConfirmDialog(
            title = if (automatic) "开启自动安装？" else "允许云匣安装更新？",
            message = buildString {
                if (automatic) append("云匣退到后台且没有传输任务时，会尝试安装同签名的新版本。系统可能仍需你确认。")
                if (!granted) append("请在系统设置中允许来自云匣的应用，然后返回。")
            },
            confirmText = if (granted) "开启" else "去设置",
            onConfirm = {
                confirm = null
                if (granted) {
                    approved(purpose)
                } else {
                    pending = purpose
                    val intent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri(),
                    )
                    try {
                        permission.launch(intent)
                    } catch (_: RuntimeException) {
                        pending = null
                        updates.message("请在系统设置中允许云匣安装应用，或前往 GitHub 下载")
                    }
                }
            },
            onDismiss = { confirm = null },
        )
    }
}

@Composable
internal fun UpdateContent(
    state: UpdateState,
    onBack: () -> Unit,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onInstall: () -> Unit,
    onMode: (UpdateMode) -> Unit,
    onViewRelease: () -> Unit,
) {
    val record = state.record
    val release = record.release
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(YunxiaIcons.Back, "返回") }
            Text("应用更新", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            if (release != null) {
                IconButton(onClick = onCheck, enabled = !state.busy) { Icon(YunxiaIcons.Refresh, "重新检查更新") }
            }
        }
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp)
                    .animateContentSize(tween(240, easing = GalleryEase)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                YunxiaBrandMark(size = 72.dp)
                val title = when {
                    record.ready -> "更新已就绪"
                    release != null -> "发现新版本"
                    state.phase == UpdatePhase.Checking -> "正在检查更新"
                    state.error != null -> "暂时无法检查"
                    record.checkedAt != 0L -> "已是最新版本"
                    else -> "云匣"
                }
                Text(title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center)
                Text(
                    if (release == null) "当前版本 ${record.current}" else "${release.version}  ·  ${formatBytes(release.size)}",
                    style = MaterialTheme.typography.bodyLarge, color = YunxiaTheme.colors.mutedText,
                    textAlign = TextAlign.Center,
                )
                if (state.error != null) {
                    Text(state.error, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                }
                UpdateAction(state, onCheck, onDownload, onCancel, onInstall)
                val status = when {
                    state.busy -> null
                    record.autoInstall -> "将在后台空闲时尝试安装"
                    record.ready && record.mode == UpdateMode.Install -> "请点按「安装更新」完成确认"
                    record.ready -> "已校验安装包及签名"
                    record.autoDownload && state.error == null -> "将在非计费网络下自动下载"
                    release != null -> "当前版本 ${record.current}"
                    record.checkedAt != 0L -> "上次检查  ${formatShortDate(record.checkedAt)}"
                    else -> null
                }
                if (status != null) Text(status, style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center, color = YunxiaTheme.colors.mutedText)
            }
            if (release != null && release.notes.isNotBlank()) {
                SectionHeader("更新内容")
                Text(
                    release.notes.replace(Regex("(?m)^[-*] "), "•  "),
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            UpdatePreferences(record.mode, onMode)
            TextButton(onClick = onViewRelease, modifier = Modifier.padding(top = 12.dp)) {
                Text("在 GitHub 查看版本记录")
            }
        }
    }
}

@Composable
private fun UpdateAction(
    state: UpdateState,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onInstall: () -> Unit,
) {
    val record = state.record
    val release = record.release
    val action = Modifier.padding(top = 16.dp).fillMaxWidth().heightIn(min = 52.dp)
    when {
        state.phase == UpdatePhase.Downloading && release != null -> {
            val ratio = (state.received.toFloat() / release.size).coerceIn(0f, 1f)
            TransferProgressBar(ratio, Modifier.padding(top = 16.dp)
                .semantics { progressBarRangeInfo = ProgressBarRangeInfo(ratio, 0f..1f) })
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${formatBytes(state.received)} / ${formatBytes(release.size)}", Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = onCancel) { Text("取消下载") }
            }
        }
        state.busy -> Row(action, Arrangement.Center, Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            if (state.phase != UpdatePhase.Checking) {
                Text(if (state.phase == UpdatePhase.Verifying) "正在校验安装包" else "正在安装",
                    Modifier.padding(start = 12.dp))
            }
        }
        record.ready -> Button(onClick = onInstall, modifier = action) { Text("安装更新") }
        release != null -> Button(onClick = onDownload, modifier = action) { Text("立即下载") }
        else -> Button(onClick = onCheck, modifier = action) { Text("检查更新") }
    }
}

@Composable
private fun UpdatePreferences(mode: UpdateMode, onMode: (UpdateMode) -> Unit) {
    SectionHeader("自动更新")
    SwitchRow(
        YunxiaIcons.Refresh, "自动检查更新", mode != UpdateMode.Manual,
        { onMode(if (it) UpdateMode.Notify else UpdateMode.Manual) },
        subtitle = "每天从 GitHub 检查新版本",
    )
    AnimatedVisibility(visible = mode != UpdateMode.Manual) {
        Column {
            SwitchRow(
                YunxiaIcons.Download, "自动下载", mode >= UpdateMode.Download,
                { onMode(if (it) UpdateMode.Download else UpdateMode.Notify) },
                subtitle = if (Build.VERSION.SDK_INT >= 31) "仅在 Wi-Fi 等非计费网络下载"
                else "仅在非计费网络下载，安装时由你确认",
            )
            if (Build.VERSION.SDK_INT >= 31 && mode >= UpdateMode.Download) {
                SwitchRow(
                    YunxiaIcons.CheckCircle, "自动安装", mode == UpdateMode.Install,
                    { onMode(if (it) UpdateMode.Install else UpdateMode.Download) },
                    subtitle = "仅在后台且没有文件传输时尝试",
                )
            }
        }
    }
}
