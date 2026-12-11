package app.yunxia.core.designsystem.component

import android.content.ClipData
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.tooling.preview.Preview
import kotlinx.coroutines.launch

/** A labelled button-like action passed to panels, headers and banners. */
class YxAction(val label: String, val onClick: () -> Unit)

/** Light + dark previews. */
@Preview(name = "light", showBackground = true, backgroundColor = 0xFFF8F9FD)
@Preview(name = "dark", showBackground = true, backgroundColor = 0xFF121318, uiMode = Configuration.UI_MODE_NIGHT_YES)
internal annotation class YxPreviews

/** Returns a function that copies plain text to the system clipboard. */
@Composable
fun rememberCopier(label: String = "text"): (String) -> Unit {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    return remember(clipboard) {
        { text: String -> scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(label, text))) }; Unit }
    }
}
