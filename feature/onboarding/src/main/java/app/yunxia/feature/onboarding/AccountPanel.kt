package app.yunxia.feature.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.yunxia.core.data.CredentialType
import app.yunxia.core.designsystem.component.ChoiceChipRow
import app.yunxia.core.designsystem.component.SegmentedChoice
import app.yunxia.core.designsystem.component.SwitchRow
import app.yunxia.core.designsystem.format.regionDisplayName
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.designsystem.theme.YunxiaMono
import app.yunxia.core.designsystem.theme.YunxiaTheme
import kotlinx.coroutines.flow.drop

internal enum class AccountSheet(val title: String) {
    Credentials("访问凭证"), Region("所在地域"), Help("如何选择访问范围"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountPanel(
    panel: AccountSheet, state: AddAccountUiState, actions: AddAccountActions, onDismiss: () -> Unit,
) {
    val form = state.form
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
        properties = ModalBottomSheetProperties(securePolicy = SecureFlagPolicy.SecureOn),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .imePadding().verticalScroll(rememberScrollState()).padding(bottom = 20.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(panel.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = onDismiss) { Icon(YunxiaIcons.Close, "关闭") }
            }
            when (panel) {
                AccountSheet.Credentials -> CredentialFields(state, actions, onDismiss)
                AccountSheet.Region -> (listOf("") + ManualRegionIds).forEach { id ->
                    SheetOption(if (id.isEmpty()) "自动检测" else regionDisplayName(id), form.bucketRegion == id) {
                        actions.onEdit { it.copy(bucketRegion = id) }
                        onDismiss()
                    }
                }
                AccountSheet.Help -> {
                    SheetOption("指定空间", form.manualOnly, "已知空间名称，或未获列出全部空间的权限。") {
                        actions.onUseManualBucket()
                        onDismiss()
                    }
                    SheetOption("自动发现", !form.manualOnly, "列出当前账号下可见的空间，需有 oss:ListBuckets 权限。") {
                        actions.onEdit { it.copy(manualOnly = false) }
                        onDismiss()
                    }
                    TextButton(actions.onHelp, Modifier.padding(horizontal = 12.dp)) { Text("如何创建 RAM 子账号") }
                }
            }
        }
    }
}

@Composable
private fun SheetOption(title: String, selected: Boolean, detail: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .selectable(selected, role = Role.RadioButton, onClick = onClick).padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = YunxiaTheme.colors.mutedText)
        }
        if (selected) Icon(YunxiaIcons.Check, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun CredentialFields(state: AddAccountUiState, actions: AddAccountActions, onDone: () -> Unit) {
    val form = state.form
    var validateNow by remember { mutableStateOf(state.showErrors) }
    var revealed by remember(form.type) { mutableStateOf<String?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { revealed = null }
    val errors = if (validateNow) state.errors else FormErrors()
    val sts = form.type == CredentialType.Sts
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SegmentedChoice(
            listOf("AccessKey", "STS 临时凭证"), if (sts) 1 else 0,
            { index ->
                actions.onEdit { it.copy(type = if (index == 0) CredentialType.AccessKey else CredentialType.Sts) }
            },
        )
        if (state.canKeepCredentials) {
            Text(
                "已保存 " + state.maskedId.orEmpty() + "，留空可保留原凭证。",
                style = MaterialTheme.typography.bodyMedium, color = YunxiaTheme.colors.mutedText,
            )
        }
        OutlinedTextField(
            value = form.name,
            onValueChange = { v -> actions.onEdit { it.copy(name = v) } },
            label = { Text("账号名称（可选）") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        )
        CredentialField(
            label = "AccessKey ID", value = form.accessKeyId, error = errors.accessKeyId,
            revealed = revealed, onReveal = { revealed = it },
            onChange = { v -> actions.onEdit { it.copy(accessKeyId = v.trim()) } },
            onPaste = { actions.onPaste(false, it) },
        )
        CredentialField(
            label = "AccessKey Secret", value = form.accessKeySecret, error = errors.accessKeySecret,
            revealed = revealed, onReveal = { revealed = it },
            onChange = { v -> actions.onEdit { it.copy(accessKeySecret = v) } },
            onPaste = { actions.onPaste(true, it) },
        )
        if (sts) {
            CredentialField(
                label = "Security Token", value = form.securityToken, error = errors.securityToken,
                revealed = revealed, onReveal = { revealed = it },
                onChange = { v -> actions.onEdit { it.copy(securityToken = v) } },
                onPaste = { actions.onPaste(true, it) },
            )
            Text("凭证剩余有效期（可选）", style = MaterialTheme.typography.titleSmall)
            ChoiceChipRow(
                options = StsExpiryChoice.entries.map { it.label }, selected = form.expiry.ordinal,
                onSelect = { i -> actions.onEdit { it.copy(expiry = StsExpiryChoice.entries[i]) } },
                contentPadding = PaddingValues(0.dp),
            )
        }
        Text(
            "本页禁止截屏。通过粘贴按钮填入 Secret 或 Token 后会清空剪贴板。",
            style = MaterialTheme.typography.bodySmall, color = YunxiaTheme.colors.mutedText,
        )
    }
    SwitchRow(
        icon = YunxiaIcons.Globe, title = "传输加速", subtitle = "使用全球加速节点，会产生加速流量费。",
        checked = form.accelerate, onCheckedChange = { v -> actions.onEdit { it.copy(accelerate = v) } },
        modifier = Modifier.padding(top = 8.dp),
    )
    Button(
        onClick = {
            if (state.errors.credentialsValid) onDone() else validateNow = true
        },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp).heightIn(min = 52.dp),
    ) { Text("完成") }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CredentialField(
    label: String,
    value: String,
    error: String?,
    revealed: String?,
    onReveal: (String?) -> Unit,
    onChange: (String) -> Unit,
    onPaste: ((String) -> Unit) -> Unit,
) {
    // Do not use rememberSaveable/rememberTextFieldState: credentials must never enter saved instance state.
    val field = remember { TextFieldState(value) }
    val visible = label == revealed
    LaunchedEffect(field) {
        snapshotFlow { field.text.toString() }.drop(1).collect { onChange(it) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        OutlinedSecureTextField(
            state = field,
            textStyle = YunxiaMono, isError = error != null,
            supportingText = error?.let { { Text(it) } },
            textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            trailingIcon = {
                Row {
                    IconButton({ onReveal(if (visible) null else label) }) {
                        Icon(
                            if (visible) YunxiaIcons.EyeOff else YunxiaIcons.Eye,
                            if (visible) "隐藏 $label" else "显示 $label",
                        )
                    }
                    IconButton({ onPaste { field.setTextAndPlaceCursorAtEnd(it) } }) {
                        Icon(YunxiaIcons.Paste, "粘贴 $label")
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label }, shape = MaterialTheme.shapes.medium,
        )
    }
}
