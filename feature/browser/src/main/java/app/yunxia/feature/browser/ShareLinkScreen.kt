package app.yunxia.feature.browser

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.yunxia.core.data.FileKinds
import app.yunxia.core.data.LinkFormat
import app.yunxia.core.data.LocalDataGraph
import app.yunxia.core.data.ShareLink
import app.yunxia.core.designsystem.component.ChoiceChipRow
import app.yunxia.core.designsystem.component.FileTypeTile
import app.yunxia.core.designsystem.component.MarkdownTile
import app.yunxia.core.designsystem.component.SegmentedChoice
import app.yunxia.core.designsystem.component.rememberCopier
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.designsystem.theme.YunxiaTheme
import app.yunxia.core.oss.Acl
import app.yunxia.core.oss.BucketRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ShareActions(
    val onBack: () -> Unit = {},
    val onMode: (ShareMode) -> Unit = {},
    val onExpiry: (seconds: Long, custom: Boolean) -> Unit = { _, _ -> },
    val onFormat: (LinkFormat) -> Unit = {},
    val onUseCustomDomain: (Boolean) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onRefreshAcl: () -> Unit = {},
    val onCopy: () -> Unit = {},
    val onShare: () -> Unit = {},
    val onSaveQr: () -> Unit = {},
)

@Composable
internal fun ShareLinkRoute(bucket: BucketRef, key: String, onBack: () -> Unit) {
    val graph = LocalDataGraph.current
    val vm: ShareLinkViewModel = viewModel(key = "share:${bucket.name}/$key") {
        ShareLinkViewModel(bucket, key, graph.objects, graph.settings)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val copy = rememberCopier("link")
    val context = LocalContext.current

    fun toast(text: String) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(text, duration = SnackbarDuration.Short)
        }
    }

    fun usableLink(): ShareLink? = vm.currentLink().also {
        if (it == null && vm.state.value.error == null) toast("链接已更新，请重新确认后操作")
    }

    val actions = remember(vm, context, copy) {
        ShareActions(
            onBack = onBack,
            onMode = vm::setMode,
            onExpiry = vm::setExpiry,
            onFormat = vm::setFormat,
            onUseCustomDomain = vm::setUseCustomDomain,
            onRetry = vm::retry,
            onRefreshAcl = vm::refreshAcl,
            onCopy = {
                usableLink()?.let { copy(it.formatted); toast("链接已复制") }
            },
            onShare = {
                usableLink()?.let { link ->
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, link.formatted)
                    }
                    val chooser = Intent.createChooser(send, "分享到…")
                    if (context.findActivity() == null) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(chooser)
                }
            },
            onSaveQr = {
                usableLink()?.let { link ->
                    scope.launch {
                        val bitmap = withContext(Dispatchers.Default) {
                            runCatching { renderQrBitmap(link.url) }.getOrNull()
                        }
                        val ok = bitmap != null && bitmap.let {
                            saveBitmapToGallery(context, it, "yunxia-qr-${System.currentTimeMillis()}")
                        }
                        toast(if (ok) "二维码已保存到「图片/云匣」" else "保存失败，请检查存储权限后重试")
                    }
                }
            },
        )
    }
    ShareLinkContent(state, actions, snackbar)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShareLinkContent(
    state: ShareUiState,
    actions: ShareActions,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    var customDialog by remember { mutableStateOf(false) }
    var inspect by remember(state.link) { mutableStateOf(false) }
    var showQr by remember(state.link) { mutableStateOf(false) }
    val signed = state.mode == ShareMode.Signed
    val formats = listOf("URL", "Markdown", "HTML")
    val copyLabel = if (state.format == LinkFormat.Url) "复制链接" else "复制 " + formats[state.format.ordinal]
    Scaffold(
        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("分享链接", style = MaterialTheme.typography.headlineSmall, maxLines = 1) },
                navigationIcon = { IconButton(actions.onBack) { Icon(YunxiaIcons.Back, "返回") } },
                actions = {
                    IconButton(actions.onShare, enabled = state.link != null) { Icon(YunxiaIcons.Share, "分享到其他应用") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            Box(Modifier.fillMaxWidth().navigationBarsPadding(), contentAlignment = Alignment.Center) {
                Button(
                    onClick = if (state.error != null) actions.onRetry else actions.onCopy,
                    enabled = state.link != null || state.error != null,
                    modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)
                        .heightIn(min = 52.dp),
                ) {
                    Icon(if (state.error == null) YunxiaIcons.Copy else YunxiaIcons.Refresh, null, Modifier.size(20.dp))
                    Text(if (state.error == null) copyLabel else "重新生成链接", Modifier.padding(start = 8.dp))
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (state.fileName.endsWith(".md", true) || state.fileName.endsWith(".markdown", true)) {
                        MarkdownTile(size = 42.dp)
                    } else FileTypeTile(FileKinds.of(state.fileName).toTile(), size = 42.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(state.fileName, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            state.bucketName + "/" + state.folder, style = MaterialTheme.typography.bodySmall,
                            color = YunxiaTheme.colors.mutedText, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PermissionSummary(state, actions.onRefreshAcl)
                if (state.publicAvailable) {
                    SegmentedChoice(
                        listOf("限时链接", "公开地址"), if (signed) 0 else 1,
                        { actions.onMode(if (it == 0) ShareMode.Signed else ShareMode.Public) },
                    )
                } else Text("限时链接", style = MaterialTheme.typography.titleMedium)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 32.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(if (signed) "到期时间" else "有效期", style = MaterialTheme.typography.bodyMedium)
                        val expiry = state.link?.let { describeExpiry(it.expiresAtMillis, state.now).removeSuffix(" 过期") }
                        Text(
                            expiry ?: "—", style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End,
                        )
                    }
                    Text(state.scopeDescription(), style = MaterialTheme.typography.bodyMedium)
                }

                if (signed) {
                    val presets = PresetExpiries.filter { it.second <= state.maxExpirySeconds }
                    if (presets.isNotEmpty()) {
                        SegmentedChoice(
                            presets.map { it.first }, if (state.customExpiry) -1 else presets.indexOfFirst { it.second == state.expirySeconds },
                            { actions.onExpiry(presets[it].second, false) },
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (state.maxExpirySeconds in 1 until PresetExpiries.last().second) {
                            Text(
                                "凭证最长可分享 " + formatDuration(state.maxExpirySeconds), Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall, color = YunxiaTheme.colors.mutedText,
                            )
                        }
                        if (state.maxExpirySeconds >= 60) {
                            TextButton(onClick = { customDialog = true }) {
                                Icon(YunxiaIcons.Clock, null, Modifier.size(16.dp))
                                Text(
                                    if (state.customExpiry) formatDuration(state.expirySeconds) else "自定义有效期",
                                    Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                }
                Text("链接格式", style = MaterialTheme.typography.titleSmall)
                SegmentedChoice(formats, state.format.ordinal, { actions.onFormat(LinkFormat.entries[it]) })
                if (state.customDomain != null) DomainRow(state, actions)
                val link = state.link
                when {
                    state.error != null -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(state.error.title, style = MaterialTheme.typography.titleMedium)
                        Text(state.error.message, style = MaterialTheme.typography.bodyMedium)
                    }
                    link == null -> Row(
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text("正在生成链接…", style = MaterialTheme.typography.bodyMedium, color = YunxiaTheme.colors.mutedText)
                    }
                    else -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClickLabel = "查看完整链接") { inspect = true },
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(YunxiaIcons.Link, null, Modifier.size(18.dp), tint = YunxiaTheme.colors.mutedText)
                            Text(
                                link.url.substringBefore('?'), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                                color = YunxiaTheme.colors.mutedText, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Icon(YunxiaIcons.ChevronRight, null, Modifier.size(16.dp), tint = YunxiaTheme.colors.mutedText)
                        }
                        IconButton(onClick = { showQr = true }) { Icon(YunxiaIcons.Qr, "查看二维码") }
                    }
                }
            }
        }
    }
    if (customDialog) {
        CustomExpiryDialog(
            max = state.maxExpirySeconds, onDismiss = { customDialog = false },
            onConfirm = { customDialog = false; actions.onExpiry(it, true) },
        )
    }
    if (inspect && state.link != null) {
        AlertDialog(
            onDismissRequest = { inspect = false },
            title = { Text("完整链接") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SelectionContainer { Text(state.link.formatted, style = YunxiaTheme.mono) }
                }
            },
            confirmButton = { TextButton({ inspect = false; actions.onCopy() }) { Text(copyLabel) } },
            dismissButton = { TextButton({ inspect = false }) { Text("关闭") } },
        )
    }
    if (showQr && state.link != null) {
        AlertDialog(
            onDismissRequest = { showQr = false },
            title = { Text("分享二维码") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    QrCard(state) { showQr = false; actions.onSaveQr() }
                }
            },
            confirmButton = { TextButton({ showQr = false }) { Text("关闭") } },
        )
    }
}

@Composable
private fun PermissionSummary(state: ShareUiState, onRefresh: () -> Unit) {
    val unknown = !state.publicAvailable && state.acl != Acl.Private
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val icon = when {
                state.publicAvailable -> YunxiaIcons.Globe
                state.acl == Acl.Private -> YunxiaIcons.Lock
                else -> YunxiaIcons.Info
            }
            Icon(icon, null, Modifier.size(20.dp))
            Text(
                when {
                    state.checkingAcl -> "正在检查访问权限"
                    state.acl == Acl.PublicReadWrite -> "公开可读写"
                    state.publicAvailable -> "公开可读"
                    state.acl == Acl.Private -> "私有"
                    else -> "访问权限未知"
                },
                style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f),
            )
            if (unknown && !state.checkingAcl) {
                IconButton(onClick = onRefresh) { Icon(YunxiaIcons.Refresh, "重新检查文件权限", Modifier.size(20.dp)) }
            }
        }
        Text(
            when {
                state.checkingAcl -> "生成限时链接不会改变文件原有权限。"
                state.publicAvailable -> "知道公开地址的人可以直接查看文件。"
                state.acl == Acl.Private -> "此文件的访问控制列表未开放公开读取。"
                else -> "暂时无法确认文件权限。生成限时链接不会改变原有权限。"
            },
            style = MaterialTheme.typography.bodyMedium, color = YunxiaTheme.colors.mutedText,
        )
    }
}

@Composable
private fun DomainRow(state: ShareUiState, actions: ShareActions) {
    var menu by remember { mutableStateOf(false) }
    val custom = state.customDomain
    val value = if (state.useCustomDomain && custom != null) custom else "默认域名"
    Box {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .then(if (custom != null) Modifier.clickable(role = Role.Button) { menu = true } else Modifier)
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(YunxiaIcons.Globe, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f)) {
                Text("域名", style = MaterialTheme.typography.bodySmall, color = YunxiaTheme.colors.mutedText)
                Text(value, style = if (state.useCustomDomain) YunxiaTheme.mono else MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (custom != null) Icon(YunxiaIcons.ChevronDown, null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(20.dp))
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("默认域名") }, onClick = { menu = false; actions.onUseCustomDomain(false) })
            if (custom != null) DropdownMenuItem(text = { Text(custom, style = YunxiaTheme.mono) }, onClick = { menu = false; actions.onUseCustomDomain(true) })
        }
    }
}

@Composable
private fun QrCard(state: ShareUiState, onSave: () -> Unit) {
    val link: ShareLink = state.link ?: return
    val qr by produceState<Result<ImageBitmap>?>(null, link.url) {
        value = withContext(Dispatchers.Default) { runCatching { renderQrBitmap(link.url).asImageBitmap() } }
    }
    Column(
        Modifier.padding(vertical = 8.dp).fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            Modifier.size(212.dp).clip(RoundedCornerShape(16.dp)).background(Color.White)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            qr?.getOrNull()?.let {
                Image(it, "分享链接的二维码", Modifier.size(196.dp), filterQuality = FilterQuality.None)
            }
            if (qr?.isFailure == true) {
                Text("链接过长，请直接复制链接。", Modifier.padding(12.dp), color = Color.Black)
            }
        }
        TextButton(onClick = onSave, enabled = qr?.isSuccess == true, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(YunxiaIcons.Download, null, Modifier.size(18.dp))
            Text("保存二维码图片", Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun CustomExpiryDialog(max: Long, onDismiss: () -> Unit, onConfirm: (Long) -> Unit) {
    var text by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf(ExpiryUnit.Days) }
    val seconds = customExpirySeconds(text.toLongOrNull(), unit)
    val tooLong = seconds != null && !isExpiryAllowed(seconds, max)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("自定义有效期") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter(Char::isDigit).take(6) },
                    label = { Text("时长") },
                    singleLine = true,
                    isError = tooLong,
                    supportingText = { Text("最长 ${formatDuration(max)}") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                ChoiceChipRow(
                    ExpiryUnit.entries.map { it.label }, ExpiryUnit.entries.indexOf(unit),
                    { unit = ExpiryUnit.entries[it] }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { seconds?.let(onConfirm) }, enabled = seconds != null && !tooLong) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
