package app.yunxia.feature.preview

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.yunxia.core.designsystem.theme.YunxiaTheme

/** Documents follow the app palette. Media uses the immersive dark variant. */
internal object PreviewColors {
    val Background @Composable get() = MaterialTheme.colorScheme.surface
    val OnBackground @Composable get() = MaterialTheme.colorScheme.onSurface
    val Muted @Composable get() = YunxiaTheme.colors.mutedText
    val Danger @Composable get() = MaterialTheme.colorScheme.error
    val Pill @Composable get() = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = .96f)
    val Scrim @Composable get() = Background.copy(alpha = .97f)
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Hides the system bars while [hidden]; restores bars and appearance when leaving the screen. */
@Composable
internal fun ImmersiveSystemBars(hidden: Boolean, light: Boolean) {
    val view = LocalView.current
    val controller = remember(view) {
        view.context.findActivity()?.window?.let { WindowCompat.getInsetsController(it, view) }
    }
    DisposableEffect(controller, light) {
        val c = controller
        val lightStatus = c?.isAppearanceLightStatusBars
        val lightNav = c?.isAppearanceLightNavigationBars
        val behavior = c?.systemBarsBehavior
        c?.isAppearanceLightStatusBars = light
        c?.isAppearanceLightNavigationBars = light
        c?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        onDispose {
            c?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            lightStatus?.let { c.isAppearanceLightStatusBars = it }
            lightNav?.let { c.isAppearanceLightNavigationBars = it }
            behavior?.let { c.systemBarsBehavior = it }
        }
    }
    LaunchedEffect(hidden, controller) {
        if (hidden) controller?.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        else controller?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
    }
}
