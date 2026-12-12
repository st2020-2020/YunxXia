package app.yunxia.core.designsystem.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.yunxia.core.designsystem.R

/** Transparent renders of the same sculpture used in the reviewed prototype. */
@Composable
fun YunxiaBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 192.dp,
    layers: Int = 3,
) {
    val art = when (layers) {
        1 -> R.drawable.drive_1
        2 -> R.drawable.drive_2
        else -> R.drawable.drive_3
    }
    Image(painterResource(art), null, modifier.size(size, size * .775f))
}
