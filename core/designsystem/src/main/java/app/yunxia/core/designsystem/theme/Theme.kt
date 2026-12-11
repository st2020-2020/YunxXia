package app.yunxia.core.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle

/** Colours that Material 3 has no slot for: warning / success / archive tones, file tiles, muted text. */
data class YunxiaColors(
    val mutedText: Color,
    val divider: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val warning: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val success: Color,
    val archiveContainer: Color,
    val onArchiveContainer: Color,
    val tileFolderBg: Color,
    val tileFolderFg: Color,
    val tileDocBg: Color,
    val tileDocFg: Color,
    val tileTextBg: Color,
    val tileTextFg: Color,
    val tileArchiveBg: Color,
    val tileArchiveFg: Color,
    val tileVideoBg: Color,
    val tileVideoFg: Color,
    /** Six avatar colours (background); text on them is [avatarOn]. */
    val avatars: List<Color>,
    val avatarOn: Color,
)

internal val LightExtended = YunxiaColors(
    mutedText = Color(0xFF5E616C), divider = Color(0xFFE1E3EC),
    warningContainer = Color(0xFFFFE1BF), onWarningContainer = Color(0xFF5C3300), warning = Color(0xFF8A4F00),
    successContainer = Color(0xFFC9F0DA), onSuccessContainer = Color(0xFF00391F), success = Color(0xFF1C6B4A),
    archiveContainer = Color(0xFFCDEBFA), onArchiveContainer = Color(0xFF003548),
    tileFolderBg = Color(0xFFDDE2FF), tileFolderFg = Color(0xFF3451C7),
    tileDocBg = Color(0xFFFFDAD6), tileDocFg = Color(0xFFB3261E),
    tileTextBg = Color(0xFFC9F0DA), tileTextFg = Color(0xFF1C6B4A),
    tileArchiveBg = Color(0xFFE1E2F3), tileArchiveFg = Color(0xFF454852),
    tileVideoBg = Color(0xFF2B2F3A), tileVideoFg = Color.White,
    avatars = listOf(
        Color(0xFF3451C7), Color(0xFF1C6B4A), Color(0xFFB3261E),
        Color(0xFF8A4F00), Color(0xFF6A3FA0), Color(0xFF00677F),
    ),
    avatarOn = Color.White,
)

internal val DarkExtended = YunxiaColors(
    mutedText = Color(0xFFA9ABB6), divider = Color(0xFF2E2F36),
    warningContainer = Color(0xFF5C3300), onWarningContainer = Color(0xFFFFDDB8), warning = Color(0xFFFFB86B),
    successContainer = Color(0xFF0B4F31), onSuccessContainer = Color(0xFFC9F0DA), success = Color(0xFF8FD9B1),
    archiveContainer = Color(0xFF004D68), onArchiveContainer = Color(0xFFCDEBFA),
    tileFolderBg = Color(0xFF243CAA), tileFolderFg = Color(0xFFDDE2FF),
    tileDocBg = Color(0xFF93000A), tileDocFg = Color(0xFFFFDAD6),
    tileTextBg = Color(0xFF0B4F31), tileTextFg = Color(0xFFC9F0DA),
    tileArchiveBg = Color(0xFF434659), tileArchiveFg = Color(0xFFE1E2F3),
    tileVideoBg = Color(0xFF2B2F3A), tileVideoFg = Color.White,
    avatars = listOf(
        Color(0xFF5B73E0), Color(0xFF3E9970), Color(0xFFD4574F),
        Color(0xFFC27A1F), Color(0xFF9A6FD0), Color(0xFF2A93AD),
    ),
    avatarOn = Color(0xFF0D0E13),
)

internal val LightScheme = lightColorScheme(
    primary = Color(0xFF3451C7), onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE2FF), onPrimaryContainer = Color(0xFF0B1A5E),
    secondary = Color(0xFF5A5D72), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE1E2F3), onSecondaryContainer = Color(0xFF1A1D2E),
    tertiary = Color(0xFF1C6B4A), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFC9F0DA), onTertiaryContainer = Color(0xFF00391F),
    error = Color(0xFFB3261E), onError = Color.White,
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410E0B),
    background = Color(0xFFF8F9FD), onBackground = Color(0xFF1A1C22),
    surface = Color(0xFFF8F9FD), onSurface = Color(0xFF1A1C22),
    surfaceVariant = Color(0xFFE1E2EC), onSurfaceVariant = Color(0xFF454852),
    surfaceDim = Color(0xFFD9DAE2), surfaceBright = Color(0xFFF8F9FD),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF2F3F9),
    surfaceContainer = Color(0xFFECEDF4), surfaceContainerHigh = Color(0xFFE6E7EF),
    surfaceContainerHighest = Color(0xFFE0E1E9),
    outline = Color(0xFF757885), outlineVariant = Color(0xFFC5C7D2),
    inverseSurface = Color(0xFF2F3037), inverseOnSurface = Color(0xFFF1F0F7), inversePrimary = Color(0xFFB9C3FF),
    scrim = Color.Black, surfaceTint = Color(0xFF3451C7),
)

internal val DarkScheme = darkColorScheme(
    primary = Color(0xFFB9C3FF), onPrimary = Color(0xFF0A2085),
    primaryContainer = Color(0xFF243CAA), onPrimaryContainer = Color(0xFFDDE2FF),
    secondary = Color(0xFFC3C5DC), onSecondary = Color(0xFF2C2F42),
    secondaryContainer = Color(0xFF434659), onSecondaryContainer = Color(0xFFE1E2F3),
    tertiary = Color(0xFF8FD9B1), onTertiary = Color(0xFF00391F),
    tertiaryContainer = Color(0xFF0B4F31), onTertiaryContainer = Color(0xFFC9F0DA),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF121318), onBackground = Color(0xFFE3E1E9),
    surface = Color(0xFF121318), onSurface = Color(0xFFE3E1E9),
    surfaceVariant = Color(0xFF45464F), onSurfaceVariant = Color(0xFFC5C6D0),
    surfaceDim = Color(0xFF121318), surfaceBright = Color(0xFF38393F),
    surfaceContainerLowest = Color(0xFF0D0E13), surfaceContainerLow = Color(0xFF1A1B21),
    surfaceContainer = Color(0xFF1E1F25), surfaceContainerHigh = Color(0xFF292A2F),
    surfaceContainerHighest = Color(0xFF34343A),
    outline = Color(0xFF8F909A), outlineVariant = Color(0xFF45464F),
    inverseSurface = Color(0xFFE3E1E9), inverseOnSurface = Color(0xFF2F3037), inversePrimary = Color(0xFF3451C7),
    scrim = Color.Black, surfaceTint = Color(0xFFB9C3FF),
)

internal val LocalYunxiaColors = staticCompositionLocalOf { LightExtended }

/** Accessors for Yunxia-specific theme values: `YunxiaTheme.colors`, `YunxiaTheme.mono`. */
object YunxiaTheme {
    /** Extended colours (warning / success / archive / file tiles / muted text). */
    val colors: YunxiaColors
        @Composable @ReadOnlyComposable get() = LocalYunxiaColors.current

    /** Monospace style for paths, keys and ETags. */
    val mono: TextStyle get() = YunxiaMono
}

/**
 * App theme. [dynamicColor] uses wallpaper colours on Android 12+ (extended colours stay fixed).
 */
@Composable
fun YunxiaTheme(
    darkTheme: Boolean = false,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val scheme: ColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkScheme
        else -> LightScheme
    }
    CompositionLocalProvider(LocalYunxiaColors provides if (darkTheme) DarkExtended else LightExtended) {
        MaterialTheme(colorScheme = scheme, typography = YunxiaTypography, shapes = YunxiaShapes, content = content)
    }
}

/** Convenience for previews: theme following the system dark mode. */
@Composable
internal fun YunxiaPreviewTheme(content: @Composable () -> Unit) =
    YunxiaTheme(darkTheme = isSystemInDarkTheme(), content = content)
