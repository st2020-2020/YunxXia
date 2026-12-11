package app.yunxia.core.designsystem

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * App-level chrome a screen may influence. The browser hides the bottom navigation while
 * multi-select shows its own action bar (set back to false when selection ends or the screen leaves).
 */
class AppChrome {
    var bottomBarHidden by mutableStateOf(false)
}

val LocalAppChrome = staticCompositionLocalOf { AppChrome() }
