package app.yunxia.feature.preview

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.yunxia.core.designsystem.theme.YunxiaTheme

/** Monospace, selectable, horizontally scrollable text; [topInset]/[bottomInset] clear the chrome. */
@Composable
internal fun TextPane(
    content: ContentState.Text,
    topInset: Dp,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val minWidth = maxWidth
        Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
            SelectionContainer {
                LazyColumn(
                    Modifier.padding(horizontal = 16.dp).widthIn(min = minWidth - 32.dp),
                    contentPadding = PaddingValues(top = topInset + 8.dp, bottom = bottomInset + 8.dp),
                ) {
                    itemsIndexed(content.lines) { _, line ->
                        Text(
                            line.ifEmpty { " " },
                            style = YunxiaTheme.mono,
                            color = PreviewColors.OnBackground,
                            softWrap = false,
                            maxLines = 1,
                            overflow = TextOverflow.Clip,
                        )
                    }
                    if (content.truncated) {
                        item {
                            Text(
                                "只显示前 512 KB",
                                style = MaterialTheme.typography.labelMedium,
                                color = PreviewColors.Muted,
                                modifier = Modifier.padding(top = 16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
