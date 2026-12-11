package app.yunxia.feature.browser

import android.content.Context
import android.content.ContextWrapper
import android.app.Activity
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import app.yunxia.core.data.LinkFormat
import app.yunxia.core.data.LocalDataGraph
import app.yunxia.core.data.ShareLink
import app.yunxia.core.designsystem.component.ChoiceChipRow
import app.yunxia.core.designsystem.component.SegmentedChoice
import app.yunxia.core.designsystem.component.rememberCopier
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.designsystem.theme.YunxiaTheme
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
    val onCopy: () -> Unit = {},
    val onShare: () -> Unit = {},
    val onSaveQr: () -> Unit = {},
)

@Composable
internal fun ShareLinkRoute(bucket: BucketRef, key: String, onBack: () -> Unit) {
    val graph = LocalDataGraph.current
    val vm: ShareLinkViewModel = viewModel(key = "share:${bucket.name}/$key") {
        ShareLinkViewModel(bucket, key, graph.objects, graph.settings, graph.buckets)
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

    val actions = remember(vm, state.link, state.fileName) {
        ShareActions(
            onBack = onBack,
            onMode = vm::setMode,
            onExpiry = vm::setExpiry,
            onFormat = vm::setFormat,
            onUseCustomDomain = vm::setUseCustomDomain,
            onRetry = vm::retry,
            onCopy = {
                state.link?.let { copy(it.formatted); toast("链接已复制") }
            },
            onShare = {
                state.link?.let { link ->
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
                state.link?.let { link ->
                    scope.launch {
                        val ok = withContext(Dispatchers.Default) { renderQrBitmap(link.url) }.let {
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
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("分享链接", style = MaterialTheme.typography.titleMedium)
                        Text(
                            state.fileName, style = MaterialTheme.typography.bodySmall, color = YunxiaTheme.colors.mutedText,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = { IconButton(onClick = actions.onBack) { Icon(YunxiaIcons.Back, "返回") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 3.dp) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 12.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(onClick = actions.onShare, enabled = state.link != null, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Icon(YunxiaIcons.Share, null, Modifier.size(18.dp))
                        Text("分享到…", Modifier.padding(start = 8.dp))
                    }
                    Button(onClick = actions.onCopy, enabled = state.link != null, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Icon(YunxiaIcons.Copy, null, Modifier.size(18.dp))
                        Text("复制链接", Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.publicAvailable) {
                SegmentedChoice(
                    listOf("限时签名链接", "公开地址"),
                    if (state.mode == ShareMode.Signed) 0 else 1,
                    { actions.onMode(if (it == 0) ShareMode.Signed else ShareMode.Public) },
                    Modifier.padding(horizontal = 16.dp),
                )
            }
            Hint(
                if (state.mode == ShareMode.Public) "这个 Bucket 是公共读，地址没有有效期，任何人拿到都能访问。"
                else if (state.publicAvailable) "文件保持私有，链接到期后自动失效。"
                else "文件保持私有，链接到期后自动失效。Bucket 不是公共读，所以没有公开地址。",
            )

            if (state.mode == ShareMode.Signed) {
                Label("有效期")
                ExpiryChips(
                    selectedSeconds = state.expirySeconds, custom = state.customExpiry, max = state.maxExpirySeconds,
                    onPreset = { actions.onExpiry(it, false) }, onCustom = { customDialog = true },
                )
                if (state.maxExpirySeconds < PresetExpiries.last().second) {
                    Hint("当前凭证最长可分享 ${formatDuration(state.maxExpirySeconds)}，更长的有效期已禁用。")
                }
            }

            Label("格式")
            ChoiceChipRow(
                listOf("URL", "Markdown", "HTML"),
                LinkFormat.entries.indexOf(state.format),
                { actions.onFormat(LinkFormat.entries[it]) },
            )

            DomainRow(state, actions)
            LinkBox(state, actions.onRetry)
            ExpiryLine(state)
            QrCard(state, actions.onSaveQr)
        }
    }
    if (customDialog) {
        CustomExpiryDialog(
            max = state.maxExpirySeconds,
            onDismiss = { customDialog = false },
            onConfirm = { customDialog = false; actions.onExpiry(it, true) },
        )
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleSmall, color = YunxiaTheme.colors.mutedText,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text, style = MaterialTheme.typography.bodySmall, color = YunxiaTheme.colors.mutedText,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

@Composable
private fun ExpiryChips(selectedSeconds: Long, custom: Boolean, max: Long, onPreset: (Long) -> Unit, onCustom: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PresetExpiries.forEach { (label, seconds) ->
            ExpiryChip(label, selected = !custom && selectedSeconds == seconds, enabled = seconds <= max) { onPreset(seconds) }
        }
        ExpiryChip(if (custom) "自定义 · ${formatDuration(selectedSeconds)}" else "自定义", selected = custom, enabled = true, onClick = onCustom)
    }
}

@Composable
private fun ExpiryChip(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier.heightIn(min = 48.dp).selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.height(32.dp).clip(shape)
                .then(
                    if (selected) Modifier.background(MaterialTheme.colorScheme.primaryContainer)
                    else Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
                )
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (selected) Icon(YunxiaIcons.Check, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(
                label, style = MaterialTheme.typography.labelLarge,
                color = when {
                    !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    selected -> MaterialTheme.colorScheme.onPrimaryContainer
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
private fun DomainRow(state: ShareUiState, actions: ShareActions) {
    var menu by remember { mutableStateOf(false) }
    val custom = state.customDomain
    val value = if (state.useCustomDomain && custom != null) custom else "默认域名"
    Box(Modifier.padding(horizontal = 16.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .then(if (custom != null) Modifier.clickable(role = Role.Button) { menu = true } else Modifier)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(YunxiaIcons.Globe, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f)) {
                Text("域名", style = MaterialTheme.typography.bodySmall, color = YunxiaTheme.colors.mutedText)
                Text(value, style = if (state.useCustomDomain) YunxiaTheme.mono else MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (custom == null) {
                    Text("可在 设置 → 分享 里添加自定义域名", style = MaterialTheme.typography.bodySmall, color = YunxiaTheme.colors.mutedText)
                }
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
private fun LinkBox(state: ShareUiState, onRetry: () -> Unit) {
    Column(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp).heightIn(min = 72.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        val link = state.link
        when {
            state.error != null && link == null -> {
                Text("${state.error.title}：${state.error.message}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = onRetry) { Text("重试") }
            }
            link == null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text("正在生成链接…", style = MaterialTheme.typography.bodyMedium, color = YunxiaTheme.colors.mutedText)
            }
            else -> SelectionContainer {
                Text(link.formatted, style = YunxiaTheme.mono, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ExpiryLine(state: ShareUiState) {
    val link = state.link ?: return
    val public = link.expiresAtMillis == null
    val color = if (public) YunxiaTheme.colors.warning else YunxiaTheme.colors.mutedText
    Row(
        Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(if (public) YunxiaIcons.Warning else YunxiaIcons.Clock, null, tint = color, modifier = Modifier.size(18.dp))
        Text(describeExpiry(link.expiresAtMillis, state.now), style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

@Composable
private fun QrCard(state: ShareUiState, onSave: () -> Unit) {
    val link: ShareLink = state.link ?: return
    val qr by produceState<ImageBitmap?>(null, link.url) {
        value = withContext(Dispatchers.Default) { renderQrBitmap(link.url).asImageBitmap() }
    }
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            Modifier.size(212.dp).clip(RoundedCornerShape(16.dp)).background(Color.White)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            qr?.let {
                Image(it, "分享链接的二维码", Modifier.size(196.dp), filterQuality = FilterQuality.None)
            }
        }
        TextButton(onClick = onSave, enabled = qr != null, modifier = Modifier.heightIn(min = 48.dp)) {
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
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter(Char::isDigit).take(6) },
                    label = { Text("时长") },
                    singleLine = true,
                    isError = tooLong,
                    supportingText = { Text(if (tooLong) "最长 ${formatDuration(max)}" else "最长 ${formatDuration(max)}") },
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
