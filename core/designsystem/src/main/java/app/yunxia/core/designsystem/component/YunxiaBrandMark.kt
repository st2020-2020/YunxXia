package app.yunxia.core.designsystem.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.yunxia.core.designsystem.R

/** The in-app mark has no launcher padding. Follow the app's own theme, including manual overrides. */
@Composable
fun YunxiaBrandMark(modifier: Modifier = Modifier, size: Dp = 72.dp) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
    Image(
        painter = painterResource(R.drawable.yunxia_mark),
        contentDescription = null,
        modifier = modifier.size(size),
        colorFilter = if (dark) ColorFilter.tint(Color.White) else null,
    )
}
