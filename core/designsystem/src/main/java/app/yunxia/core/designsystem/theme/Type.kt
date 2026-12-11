package app.yunxia.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Monospace style for paths, keys, ETags (13sp). */
val YunxiaMono = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Normal,
    fontSize = 13.sp,
    lineHeight = 19.sp,
)

private fun s(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, spacing: Float = 0f) = TextStyle(
    fontFamily = FontFamily.SansSerif, fontWeight = weight,
    fontSize = size.sp, lineHeight = line.sp, letterSpacing = spacing.sp,
)

/** Title 22, body 16, secondary 14, caption 13, label 12. */
val YunxiaTypography = Typography(
    displaySmall = s(32, 40),
    headlineLarge = s(30, 38, FontWeight.Medium),
    headlineMedium = s(26, 34, FontWeight.Medium),
    headlineSmall = s(24, 32, FontWeight.Medium),
    titleLarge = s(22, 28, FontWeight.Medium),
    titleMedium = s(16, 24, FontWeight.Medium, 0.1f),
    titleSmall = s(14, 20, FontWeight.Medium, 0.1f),
    bodyLarge = s(16, 24, spacing = 0.2f),
    bodyMedium = s(14, 20, spacing = 0.2f),
    bodySmall = s(13, 18, spacing = 0.2f),
    labelLarge = s(14, 20, FontWeight.Medium, 0.1f),
    labelMedium = s(12, 16, FontWeight.Medium, 0.4f),
    labelSmall = s(12, 16, FontWeight.Medium, 0.4f),
)

/** Chips 8, list thumbnails 10 (use explicitly), cards 12/16, large cards 20, sheets & dialogs 28. */
val YunxiaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)
