package app.yunxia.feature.onboarding

import android.content.ClipData
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.yunxia.core.data.ConnectionTestResult
import app.yunxia.core.data.CredentialType
import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.LocalDataGraph
import app.yunxia.core.data.UiError
import app.yunxia.core.designsystem.component.SegmentedChoice
import app.yunxia.core.designsystem.component.YunxiaBrandMark
import app.yunxia.core.designsystem.component.rememberCopier
import app.yunxia.core.designsystem.format.regionDisplayName
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.designsystem.theme.YunxiaTheme
import kotlinx.coroutines.launch

/** Callbacks of the add-account content, so the composable stays stateless. */
internal class AddAccountActions(
    val onBack: () -> Unit,
    val onHelp: () -> Unit,
    val onEdit: ((AccountForm) -> AccountForm) -> Unit,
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
        val alreadySecure = ((window?.attributes?.flags ?: 0) and WindowManager.LayoutParams.FLAG_SECURE) != 0
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (!alreadySecure) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddAccountContent(state: AddAccountUiState, actions: AddAccountActions) {
    val form = state.form
    val errors = state.visibleErrors
    val focus = LocalFocusManager.current
    val scroll = rememberScrollState()
    val notice = state.connectionNotice()
    var sheet by remember { mutableStateOf<AccountSheet?>(null) }

    fun open(target: AccountSheet) {
        focus.clearFocus()
        sheet = target
    }

    fun perform() {
        focus.clearFocus()
        when {
            state.canSave -> actions.onSave()
            state.canSwitchToManualBucket -> actions.onUseManualBucket()
            state.canDetectRegion -> {
                actions.onEdit { it.copy(bucketRegion = "") }
                actions.onTest()
            }
            state.needsCredentialUpdate -> open(AccountSheet.Credentials)
            else -> {
                actions.onTest()
                if (state.errors.bucketName == null && !state.errors.credentialsValid) open(AccountSheet.Credentials)
            }
        }
    }

    LaunchedEffect(notice, state.showErrors, state.testing) {
        if (notice != null || state.testing || state.showErrors) scroll.animateScrollTo(scroll.maxValue)
    }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val compact = maxHeight < 580.dp
        val inlineAction = maxHeight < 320.dp
        Column(Modifier.widthIn(max = 600.dp).fillMaxSize()) {
            TopAppBar(
                title = { Text(if (state.editing) "编辑账号" else "添加账号", style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = { IconButton(actions.onBack) { Icon(YunxiaIcons.Back, "返回") } },
                actions = { IconButton({ open(AccountSheet.Help) }) { Icon(YunxiaIcons.Info, "接入帮助") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            ) {
                if (!compact) {
                    YunxiaBrandMark(
                        Modifier.align(Alignment.CenterHorizontally).padding(bottom = 24.dp),
                        size = if (notice != null) 132.dp else 182.dp,
                        layers = if (form.manualOnly) 2 else 3,
                    )
                }
                Text("选择访问范围", style = MaterialTheme.typography.headlineMedium.copy(fontSize = 24.sp))
                Text(
                    if (form.manualOnly) "直接连接一个空间，无需列出全部空间。" else "查找此账号可列出的所有空间。",
                    Modifier.padding(top = 8.dp, bottom = 20.dp),
                    style = MaterialTheme.typography.bodyMedium, color = YunxiaTheme.colors.mutedText,
                )
                SegmentedChoice(
                    options = listOf("指定空间", "自动发现"), selected = if (form.manualOnly) 0 else 1,
                    onSelect = { index ->
                        focus.clearFocus()
                        actions.onEdit { it.copy(manualOnly = index == 0) }
                    },
                )
                if (form.manualOnly) {
                    SpaceName(form, errors.bucketName, actions)
                }
                AccountRow(
                    YunxiaIcons.Key, "访问凭证", state.credentialSummary, enabled = !state.saving,
                    modifier = Modifier.padding(top = 10.dp),
                ) { open(AccountSheet.Credentials) }
                if (!errors.credentialsValid) {
                    Text(
                        "请补全访问凭证", Modifier.padding(start = 38.dp, bottom = 8.dp),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    )
                }
                if (form.manualOnly) {
                    HorizontalDivider(Modifier.padding(start = 38.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    AccountRow(
                        YunxiaIcons.Globe, "所在地域",
                        if (form.bucketRegion.isEmpty()) "自动检测" else regionDisplayName(form.bucketRegion),
                        enabled = !state.saving,
                    ) { open(AccountSheet.Region) }
                }
                Box(Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                    when {
                        state.testing -> Row(
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("正在验证访问范围…", style = MaterialTheme.typography.bodyMedium)
                        }
                        notice != null -> TestFeedback(notice, if (state.canSave && state.saveError == null) actions.onTest else null)
                        else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(YunxiaIcons.Shield, null, Modifier.size(18.dp), tint = YunxiaTheme.colors.mutedText)
                            Text(
                                "凭证仅在本机加密保存。", style = MaterialTheme.typography.bodySmall,
                                color = YunxiaTheme.colors.mutedText,
                            )
                        }
                    }
                }
                if (inlineAction) PrimaryAction(state, ::perform, Modifier.padding(top = 16.dp))
            }
            if (!inlineAction) {
                PrimaryAction(state, ::perform, Modifier.navigationBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp))
            }
        }
    }

    sheet?.let { panel ->
        AccountPanel(panel, state, actions) {
            sheet = null
        }
    }
}

@Composable
private fun PrimaryAction(state: AddAccountUiState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick, enabled = !state.testing && !state.saving && !state.saved,
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp),
    ) { Text(state.primaryAction) }
}

@Composable
private fun SpaceName(form: AccountForm, error: String?, actions: AddAccountActions) {
    val surface = MaterialTheme.colorScheme.surfaceContainer
    Text(
        "空间名称（Bucket）", Modifier.padding(top = 20.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelLarge, color = YunxiaTheme.colors.mutedText,
    )
    OutlinedTextField(
        value = form.bucketName,
        onValueChange = { v -> actions.onEdit { it.copy(bucketName = v.trim()) } },
        placeholder = { Text("例如 studio-vault", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(YunxiaIcons.Bucket, null, Modifier.size(22.dp)) },
        trailingIcon = if (form.bucketName.isNotEmpty()) {
            {
                IconButton({ actions.onEdit { it.copy(bucketName = "") } }) {
                    Icon(YunxiaIcons.Close, "清空空间名称", Modifier.size(18.dp))
                }
            }
        } else null,
        singleLine = true, shape = RoundedCornerShape(16.dp), isError = error != null,
        supportingText = error?.let { { Text(it) } },
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = surface, unfocusedContainerColor = surface, errorContainerColor = surface,
            unfocusedBorderColor = Color.Transparent,
        ),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun AccountRow(
    icon: ImageVector, title: String, value: String, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit,
) {
    BoxWithConstraints(
        modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        val stacked = maxWidth < 296.dp || LocalDensity.current.fontScale > 1.25f
        Row(
            Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(icon, null, Modifier.size(22.dp))
            if (stacked) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(value, style = MaterialTheme.typography.bodyMedium, color = YunxiaTheme.colors.mutedText)
                }
            } else {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    value, Modifier.weight(1f), textAlign = TextAlign.End, style = MaterialTheme.typography.bodyMedium,
                    color = YunxiaTheme.colors.mutedText, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(YunxiaIcons.ChevronRight, null, Modifier.size(16.dp))
        }
    }
}

@Composable
private fun TestFeedback(notice: ConnectionNotice, onRetry: (() -> Unit)?) {
    val copy = rememberCopier("RAM 权限策略")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val icon = when {
            notice.confirmed -> YunxiaIcons.CheckCircle
            notice.error?.kind == ErrorKind.AccessDenied -> YunxiaIcons.Lock
            notice.error?.kind == ErrorKind.Network -> YunxiaIcons.Wifi
            else -> YunxiaIcons.Info
        }
        Icon(icon, null, Modifier.size(20.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(notice.title, style = MaterialTheme.typography.titleMedium)
            Text(notice.description, style = MaterialTheme.typography.bodyMedium)
            notice.error?.let { error ->
                val identifiers = listOfNotNull(error.code, error.requestId?.let { "请求 ID $it" })
                if (identifiers.isNotEmpty()) {
                    Text(identifiers.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = YunxiaTheme.colors.mutedText)
                }
                error.suggestedPolicy?.let { policy ->
                    TextButton({ copy(policy) }) { Text("复制权限策略") }
                }
            }
            if (onRetry != null && !notice.confirmed) TextButton(onRetry) { Text("重新测试") }
        }
    }
}

// ---------- Previews ----------

private val PreviewForm = AccountForm(
    name = "个人博客", accessKeyId = "demo-id", accessKeySecret = "demo-secret", type = CredentialType.Sts,
    securityToken = "CAIS…", expiry = StsExpiryChoice.OneHour,
)

private val NoActions = AddAccountActions({}, {}, {}, {}, {}, { _, _ -> })

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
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

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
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
