package app.yunxia.feature.preview

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat

/** The preview is always dark, whatever the app theme. */
internal object PreviewColors {
    val Background = Color(0xFF0E0F12)
    val OnBackground = Color(0xFFF2F3F7)
    val Muted = Color(0xFFB4B7C3)
    val Danger = Color(0xFFFF8A80)
    val Pill = Color(0x99000000)
    val Scrim = Color(0xB3000000)
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Hides the system bars while [hidden]; restores bars and appearance when leaving the screen. */
@Composable
internal fun ImmersiveSystemBars(hidden: Boolean) {
    val view = LocalView.current
    val controller = remember(view) {
        view.context.findActivity()?.window?.let { WindowCompat.getInsetsController(it, view) }
    }
    DisposableEffect(controller) {
        val c = controller
        val lightStatus = c?.isAppearanceLightStatusBars
        val lightNav = c?.isAppearanceLightNavigationBars
        val behavior = c?.systemBarsBehavior
        c?.isAppearanceLightStatusBars = false
        c?.isAppearanceLightNavigationBars = false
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
