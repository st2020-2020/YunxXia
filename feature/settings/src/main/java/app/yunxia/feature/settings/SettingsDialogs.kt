package app.yunxia.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

/** Simple radio-button picker; picking an option applies it and closes the dialog. */
@Composable
fun <T> RadioDialog(
    title: String,
    options: List<Option<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { option ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(option.value == selected, role = Role.RadioButton) { onSelect(option.value) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(option.value == selected, onClick = null)
                        Text(option.label, Modifier.padding(start = 16.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

/** Text dialog for the custom share domain; an empty value clears it. */
@Composable
fun CustomDomainDialog(
    current: String?,
    onSave: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(current.orEmpty()) }
    val result = normalizeDomain(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("自定义域名") },
        text = {
            Column {
                Text(
                    "已把域名解析到 Bucket 时，分享链接会使用它；留空则用阿里云默认域名。",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    placeholder = { Text("cdn.example.com") },
                    isError = result == DomainResult.Invalid,
                    supportingText = if (result == DomainResult.Invalid) {
                        { Text("请输入域名，例如 cdn.example.com") }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { (result as? DomainResult.Valid)?.let { onSave(it.domain) } },
                enabled = result is DomainResult.Valid,
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

private val Libraries = listOf(
    "Jetpack Compose · Material 3" to "Apache 2.0",
    "AndroidX Lifecycle · Room · DataStore · WorkManager" to "Apache 2.0",
    "Kotlin 与 kotlinx.coroutines" to "Apache 2.0",
    "Coil" to "Apache 2.0",
    "Media3 (ExoPlayer)" to "Apache 2.0",
    "OkHttp" to "Apache 2.0",
    "阿里云 OSS Android SDK" to "MIT",
    "ZXing" to "Apache 2.0",
)

@Composable
fun LicensesDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("开源许可") },
        text = {
            Column {
                Text("云匣使用了这些开源项目，感谢它们的作者：", style = MaterialTheme.typography.bodyMedium)
                Libraries.forEach { (name, license) ->
                    Column(Modifier.padding(top = 12.dp)) {
                        Text(name, style = MaterialTheme.typography.bodyLarge)
                        Text(license, style = MaterialTheme.typography.bodySmall, color = app.yunxia.core.designsystem.theme.YunxiaTheme.colors.mutedText)
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("好的") } },
    )
}
