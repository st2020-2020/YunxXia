package app.yunxia.core.designsystem.component

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.designsystem.theme.YunxiaPreviewTheme

/**
 * Confirmation dialog (28dp shape from the theme). [destructive] colours the icon and confirm button with the
 * error colour; [confirmEnabled] supports "type the number to confirm". [content] is extra body below [message].
 */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    icon: ImageVector? = null,
    dismissText: String = "取消",
    destructive: Boolean = false,
    confirmEnabled: Boolean = true,
    content: (@Composable () -> Unit)? = null,
) {
    val accent = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = icon?.let { { Icon(it, null, tint = accent) } },
        title = { Text(title) },
        text = {
            androidx.compose.foundation.layout.Column {
                Text(message, style = MaterialTheme.typography.bodyMedium)
                content?.invoke()
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm, enabled = confirmEnabled,
                colors = ButtonDefaults.textButtonColors(contentColor = accent),
            ) { Text(confirmText) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismissText) } },
    )
}

@YxPreviews
@Composable
private fun ConfirmDialogPreview() = YunxiaPreviewTheme {
    ConfirmDialog(
        title = "永久删除 3 个对象？", message = "共 12.4 MB，删除后无法恢复。",
        confirmText = "删除", onConfirm = {}, onDismiss = {}, icon = YunxiaIcons.Trash, destructive = true,
    )
}
