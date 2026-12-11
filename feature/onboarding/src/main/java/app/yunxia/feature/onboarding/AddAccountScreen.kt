package app.yunxia.feature.onboarding

import android.content.ClipData
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.yunxia.core.data.ConnectionTestResult
import app.yunxia.core.data.CredentialType
import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.LocalDataGraph
import app.yunxia.core.data.UiError
import app.yunxia.core.designsystem.component.SegmentedChoice
import app.yunxia.core.designsystem.component.SwitchRow
import app.yunxia.core.designsystem.component.ChoiceChipRow
import app.yunxia.core.designsystem.component.rememberCopier
import app.yunxia.core.designsystem.format.regionDisplayName
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.designsystem.theme.YunxiaMono
import app.yunxia.core.designsystem.theme.YunxiaTheme
import kotlinx.coroutines.launch

/** Callbacks of the add-account content, so the composable stays stateless. */
internal class AddAccountActions(
    val onBack: () -> Unit,
    val onHelp: () -> Unit,
    val onEdit: ((AccountForm) -> AccountForm) -> Unit,
    val onToggleSecretVisible: () -> Unit,
    val onTest: () -> Unit,
    val onSave: () -> Unit,
    /** Reads the clipboard; [clear] wipes it afterwards (used for secrets). */
    val onPaste: (clear: Boolean, apply: (String) -> Unit) -> Unit,
    val onUseManualBucket: () -> Unit = {},
)

@Composable
internal fun AddAccountRoute(
    initialType: CredentialType,
    editAccountId: String?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
) {
    val graph = LocalDataGraph.current
    val vm = viewModel<AddAccountViewModel>(key = "add-account-$editAccountId-$initialType") {
        AddAccountViewModel(graph.accounts, initialType, editAccountId)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()

    SecureWindowEffect()
    LaunchedEffect(state.saved) { if (state.saved) onSaved() }

    val actions = remember(vm, clipboard) {
        AddAccountActions(
            onBack = onBack,
            onHelp = { uriHandler.openUri(CreateRamUserUrl) },
            onEdit = vm::edit,
            onToggleSecretVisible = vm::toggleSecretVisible,
            onTest = vm::testConnection,
            onSave = vm::save,
            onPaste = { clear, apply ->
                scope.launch {
                    val text = clipboard.getClipEntry()?.clipData
                        ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.trim()
                    if (!text.isNullOrEmpty()) {
                        apply(text)
                        if (clear) clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("", "")))
                    }
                }
            },
            onUseManualBucket = vm::switchToManualBucket,
        )
    }
    AddAccountContent(state, actions)
}

/** Blocks screenshots and the recents thumbnail while this screen is shown. */
@Composable
private fun SecureWindowEffect() {
    val activity = LocalActivity.current
    DisposableEffect(activity) {
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddAccountContent(state: AddAccountUiState, actions: AddAccountActions) {
    val form = state.form
    val errors = state.visibleErrors
    var advancedOpen by rememberSaveable { mutableStateOf(form.manualOnly || form.accelerate) }
    var regionDialog by remember { mutableStateOf(false) }
    LaunchedEffect(form.manualOnly) { if (form.manualOnly) advancedOpen = true }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding()) {
        TopAppBar(
            title = { Text(if (state.editing) "编辑账号" else "添加账号") },
            navigationIcon = {
                IconButton(actions.onBack) { Icon(YunxiaIcons.Back, "返回") }
            },
            actions = {
                IconButton(actions.onHelp) { Icon(YunxiaIcons.Info, "帮助") }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SegmentedChoice(
                options = listOf("AccessKey", "STS 临时凭证"),
                selected = if (form.type == CredentialType.AccessKey) 0 else 1,
                onSelect = { i -> actions.onEdit { it.copy(type = if (i == 0) CredentialType.AccessKey else CredentialType.Sts) } },
            )

            OutlinedTextField(
                value = form.name,
                onValueChange = { v -> actions.onEdit { it.copy(name = v) } },
                label = { Text("账号名称（可选）") },
                supportingText = { Text("例如“个人博客”，方便在多个账号间切换") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            val keepHint = if (state.editing) "留空表示不修改" else null
            OutlinedTextField(
                value = form.accessKeyId,
                onValueChange = { v -> actions.onEdit { it.copy(accessKeyId = v.filter { c -> !c.isWhitespace() }) } },
                label = { Text("AccessKey ID") },
                placeholder = keepHint?.let { { Text(it) } },
                textStyle = YunxiaMono,
                singleLine = true,
                isError = errors.accessKeyId != null,
                supportingText = errors.accessKeyId?.let { { Text(it) } },
                trailingIcon = {
                    IconButton({ actions.onPaste(false) { v -> actions.onEdit { it.copy(accessKeyId = v) } } }) {
                        Icon(YunxiaIcons.Paste, "粘贴 AccessKey ID")
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )

            SecretField(
                value = form.accessKeySecret,
                label = "AccessKey Secret",
                placeholder = keepHint,
                visible = state.secretVisible,
                error = errors.accessKeySecret,
                helper = "本页禁止截屏；粘贴后会清空剪贴板",
                pasteDescription = "粘贴 AccessKey Secret",
                onChange = { v -> actions.onEdit { it.copy(accessKeySecret = v) } },
                onToggleVisible = actions.onToggleSecretVisible,
                onPaste = { actions.onPaste(true) { v -> actions.onEdit { it.copy(accessKeySecret = v) } } },
            )

            if (form.type == CredentialType.Sts) {
                SecretField(
                    value = form.securityToken,
                    label = "Security Token",
                    placeholder = keepHint,
                    visible = state.secretVisible,
                    error = errors.securityToken,
                    helper = "临时凭证到期后需要重新填写，通常 1 小时左右",
                    pasteDescription = "粘贴 Security Token",
                    onChange = { v -> actions.onEdit { it.copy(securityToken = v) } },
                    onToggleVisible = actions.onToggleSecretVisible,
                    onPaste = { actions.onPaste(true) { v -> actions.onEdit { it.copy(securityToken = v) } } },
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("凭证有效期（可选）", style = MaterialTheme.typography.bodyMedium, color = YunxiaTheme.colors.mutedText)
                    ChoiceChipRow(
                        options = StsExpiryChoice.entries.map { it.label },
                        selected = form.expiry.ordinal,
                        onSelect = { i -> actions.onEdit { it.copy(expiry = StsExpiryChoice.entries[i]) } },
                        contentPadding = PaddingValues(0.dp),
                    )
                    Text(
                        "填写后，快到期时会提醒你更新凭证",
                        style = MaterialTheme.typography.bodySmall, color = YunxiaTheme.colors.mutedText,
                    )
                }
            }

            OutlinedTextField(
                value = "自动检测（推荐）",
                onValueChange = {},
                readOnly = true,
                label = { Text("地域") },
                supportingText = { Text("会根据 Bucket 所在地域自动选择，不用手动指定") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            AdvancedSection(
                open = advancedOpen,
                onToggle = { advancedOpen = !advancedOpen },
                form = form,
                bucketError = errors.bucketName,
                onEdit = actions.onEdit,
                onPickRegion = { regionDialog = true },
            )

            if (state.testing) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text("正在连接阿里云…", style = MaterialTheme.typography.bodyMedium, color = YunxiaTheme.colors.mutedText)
                }
            }
            state.testResult?.let {
                TestResultCard(
                    result = it,
                    onRetry = actions.onTest,
                    onUseManualBucket = if (state.canSwitchToManualBucket) actions.onUseManualBucket else null,
                )
            }
            state.saveError?.let { ErrorCard(it, onRetry = null) }
        }

        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                onClick = actions.onTest,
                enabled = !state.testing && !state.saving,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) { Text(if (state.testResult == null && state.testedForm == null) "测试连接" else "重新测试") }
            Button(
                onClick = actions.onSave,
                enabled = state.canSave,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) { Text(if (state.saving) "保存中…" else "保存并进入") }
        }
    }

    if (regionDialog) {
        RadioDialog(
            title = "Bucket 所在地域",
            options = listOf("") + ManualRegionIds,
            selected = form.bucketRegion,
            label = { if (it.isEmpty()) "自动检测（推荐）" else regionDisplayName(it) },
            onSelect = { r -> actions.onEdit { it.copy(bucketRegion = r) }; regionDialog = false },
            onDismiss = { regionDialog = false },
        )
    }
}

@Composable
private fun SecretField(
    value: String,
    label: String,
    placeholder: String?,
    visible: Boolean,
    error: String?,
    helper: String,
    pasteDescription: String,
    onChange: (String) -> Unit,
    onToggleVisible: () -> Unit,
    onPaste: () -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        textStyle = YunxiaMono,
        singleLine = true,
        isError = error != null,
        supportingText = { Text(error ?: helper) },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        trailingIcon = {
            Row {
                IconButton(onToggleVisible) {
                    Icon(if (visible) YunxiaIcons.EyeOff else YunxiaIcons.Eye, if (visible) "隐藏密钥" else "显示密钥")
                }
                IconButton(onPaste) { Icon(YunxiaIcons.Paste, pasteDescription) }
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun AdvancedSection(
    open: Boolean,
    onToggle: () -> Unit,
    form: AccountForm,
    bucketError: String?,
    onEdit: ((AccountForm) -> AccountForm) -> Unit,
    onPickRegion: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onToggle).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("高级选项", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Icon(
                if (open) YunxiaIcons.ChevronDown else YunxiaIcons.ChevronRight,
                if (open) "收起高级选项" else "展开高级选项",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (open) {
            SwitchRow(
                icon = YunxiaIcons.Globe,
                title = "传输加速",
                subtitle = "走阿里云全球加速节点，跨地域更快，会产生加速流量费",
                checked = form.accelerate,
                onCheckedChange = { v -> onEdit { it.copy(accelerate = v) } },
            )
            SwitchRow(
                icon = YunxiaIcons.Bucket,
                title = "只访问指定 Bucket",
                subtitle = "子账号没有“列出 Bucket”权限时打开",
                checked = form.manualOnly,
                onCheckedChange = { v -> onEdit { it.copy(manualOnly = v) } },
            )
            if (form.manualOnly) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = form.bucketName,
                        onValueChange = { v -> onEdit { it.copy(bucketName = v.trim()) } },
                        label = { Text("Bucket 名称") },
                        textStyle = YunxiaMono,
                        singleLine = true,
                        isError = bucketError != null,
                        supportingText = { Text(bucketError ?: "无需「列出 Bucket」权限，地域默认自动检测") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(4.dp))
                            .clickable(role = Role.DropdownList, onClick = onPickRegion)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Bucket 所在地域", style = MaterialTheme.typography.bodySmall, color = YunxiaTheme.colors.mutedText)
                            Text(
                                if (form.bucketRegion.isEmpty()) "自动检测（推荐）" else regionDisplayName(form.bucketRegion),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                        Icon(YunxiaIcons.ChevronDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TestResultCard(
    result: ConnectionTestResult,
    onRetry: () -> Unit,
    onUseManualBucket: (() -> Unit)? = null,
) {
    if (!result.ok) {
        ErrorCard(
            error = result.error ?: UiError(ErrorKind.Unknown, "连接失败", "没有连上阿里云，请检查网络和密钥后重试。", retryable = true),
            onRetry = onRetry,
            onUseManualBucket = onUseManualBucket,
        )
        return
    }
    val colors = YunxiaTheme.colors
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.successContainer).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(YunxiaIcons.CheckCircle, null, tint = colors.onSuccessContainer)
            Text(
                if (result.canListBuckets) "连接成功，找到 ${result.bucketCount} 个 Bucket" else "连接成功，可以访问指定的 Bucket",
                style = MaterialTheme.typography.titleMedium, color = colors.onSuccessContainer,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ResultChip(if (result.canListBuckets) "列出 Bucket" else "访问指定 Bucket", true)
            ResultChip("读取对象", result.canReadObjects)
            if (result.regionCount > 0) ResultChip("${result.regionCount} 个地域", null)
            ResultChip(
                if (result.clockSkewSeconds > 0) "本机时间偏差 ${result.clockSkewSeconds} 秒，已校准" else "本机时间准确",
                null,
            )
        }
    }
}

/** [ok] true shows a check, false a cross-less dimmed label, null shows plain text. */
@Composable
private fun ResultChip(text: String, ok: Boolean?) {
    val colors = YunxiaTheme.colors
    Row(
        Modifier.heightIn(min = 32.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.6f))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = colors.onSuccessContainer)
        when (ok) {
            true -> Icon(YunxiaIcons.Check, "通过", Modifier.size(14.dp), tint = colors.success)
            false -> Text("未通过", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            null -> Unit
        }
    }
}

@Composable
private fun ErrorCard(
    error: UiError,
    onRetry: (() -> Unit)?,
    onUseManualBucket: (() -> Unit)? = null,
) {
    val copy = rememberCopier("RAM 权限策略")
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.errorContainer).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(YunxiaIcons.Warning, null, tint = MaterialTheme.colorScheme.onErrorContainer)
            Text(error.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onErrorContainer)
        }
        Text(error.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
        val small = listOfNotNull(error.code, error.requestId?.let { "请求 ID $it" }).joinToString(" · ")
        if (small.isNotEmpty()) Text(small, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onErrorContainer)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onUseManualBucket != null) TextButton(onUseManualBucket) { Text("只访问指定 Bucket") }
            if (onRetry != null && error.retryable) TextButton(onRetry) { Text("重试") }
            error.suggestedPolicy?.let { TextButton({ copy(it) }) { Text("复制权限策略") } }
        }
    }
}

@Composable
private fun <T> RadioDialog(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn {
                items(options) { option ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(option == selected, role = Role.RadioButton, onClick = { onSelect(option) }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(option == selected, onClick = null)
                        Text(label(option), Modifier.padding(start = 16.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

// ---------- Previews ----------

private val PreviewForm = AccountForm(
    name = "个人博客", accessKeyId = "LTAI5tQ8xKp3", accessKeySecret = "secretsecret", type = CredentialType.Sts,
    securityToken = "CAIS…", expiry = StsExpiryChoice.OneHour,
)

private val NoActions = AddAccountActions({}, {}, {}, {}, {}, {}, { _, _ -> })

@Preview(showBackground = true, heightDp = 1100)
@Composable
private fun AddAccountSuccessPreview() = YunxiaTheme {
    AddAccountContent(
        AddAccountUiState(
            form = PreviewForm,
            testResult = ConnectionTestResult(true, 4, 3, true, true, 12),
            testedForm = PreviewForm.fingerprint(),
        ),
        NoActions,
    )
}

@Preview(showBackground = true, heightDp = 1100)
@Composable
private fun AddAccountErrorPreview() = YunxiaTheme(darkTheme = true) {
    AddAccountContent(
        AddAccountUiState(
            form = AccountForm(manualOnly = true, bucketName = "Bad_Name"),
            showErrors = true,
            testResult = ConnectionTestResult(
                false,
                error = UiError(ErrorKind.InvalidCredentials, "AccessKey 不正确", "阿里云不认识这个 AccessKey ID，请检查是否复制完整。", code = "InvalidAccessKeyId", retryable = true),
            ),
        ),
        NoActions,
    )
}
