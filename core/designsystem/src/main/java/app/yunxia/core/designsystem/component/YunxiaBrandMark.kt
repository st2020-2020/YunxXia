package app.yunxia.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Yunxia brand mark matching the launcher icon: a luminous cloud nested inside a precision
 * sapphire-gradient vault/chest. Rendered purely on Canvas so feature modules stay decoupled.
 */
@Composable
fun YunxiaBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 72.dp,
) {
    val shape = RoundedCornerShape(size * 0.28f)
    Canvas(modifier.size(size).clip(shape)) {
        val s = this.size.minDimension / 108f
        fun x(v: Float) = v * s
        fun y(v: Float) = v * s

        // 1. Deep sapphire to azure diagonal gradient backdrop
        drawRect(
            brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to Color(0xFF152A75),
                    0.52f to Color(0xFF234ED4),
                    1.0f to Color(0xFF388BFF),
                ),
                start = Offset(x(10f), y(8f)),
                end = Offset(x(98f), y(100f)),
            ),
        )
        // Soft sky glow upper-right
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x5560E0FF), Color(0x0038BDF8)),
                center = Offset(x(82f), y(20f)),
                radius = x(68f),
            ),
            radius = x(68f),
            center = Offset(x(82f), y(20f)),
        )

        // 2. Back tray panel
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0x99BAE6FD), Color(0x6660A5FA)),
                startY = y(40f),
                endY = y(62f),
            ),
            topLeft = Offset(x(26f), y(40f)),
            size = Size(x(56f), y(24f)),
            cornerRadius = CornerRadius(x(8f), y(8f)),
        )

        // 3. Sculpted cloud rising from chest
        val cloud = Path().apply {
            moveTo(x(34f), y(58f))
            cubicTo(x(27f), y(58f), x(24.5f), y(52.5f), x(24.5f), y(46.5f))
            cubicTo(x(24.5f), y(40.2f), x(29.5f), y(35.2f), x(35.8f), y(35.2f))
            cubicTo(x(36.7f), y(35.2f), x(37.6f), y(35.3f), x(38.4f), y(35.6f))
            cubicTo(x(40.6f), y(27.5f), x(47.8f), y(21.5f), x(56.5f), y(21.5f))
            cubicTo(x(66.4f), y(21.5f), x(74.4f), y(29.0f), x(75.3f), y(38.6f))
            cubicTo(x(80.1f), y(39.7f), x(83.5f), y(44.0f), x(83.5f), y(49.0f))
            cubicTo(x(83.5f), y(53.9f), x(79.6f), y(58.0f), x(74.5f), y(58.0f))
            close()
        }
        drawPath(
            path = cloud,
            brush = Brush.verticalGradient(
                colors = listOf(Color.White, Color(0xFFEFF6FF), Color(0xFFCFE2FF)),
                startY = y(21.5f),
                endY = y(58f),
            ),
        )

        // 4. Front chest body with curved center tray notch
        val chest = Path().apply {
            moveTo(x(25f), y(49.5f))
            lineTo(x(39.5f), y(49.5f))
            cubicTo(x(42.5f), y(49.5f), x(43.4f), y(56f), x(47.2f), y(56f))
            lineTo(x(60.8f), y(56f))
            cubicTo(x(64.6f), y(56f), x(65.5f), y(49.5f), x(68.5f), y(49.5f))
            lineTo(x(83f), y(49.5f))
            cubicTo(x(85.8f), y(49.5f), x(88f), y(51.7f), x(88f), y(54.5f))
            lineTo(x(88f), y(74f))
            cubicTo(x(88f), y(81.2f), x(82.2f), y(87f), x(75f), y(87f))
            lineTo(x(33f), y(87f))
            cubicTo(x(25.8f), y(87f), x(20f), y(81.2f), x(20f), y(74f))
            lineTo(x(20f), y(54.5f))
            cubicTo(x(20f), y(51.7f), x(22.2f), y(49.5f), x(25f), y(49.5f))
            close()
        }
        drawPath(
            path = chest,
            brush = Brush.verticalGradient(
                colors = listOf(Color.White, Color(0xFFF1F6FF), Color(0xFFD6E6FF)),
                startY = y(49.5f),
                endY = y(87f),
            ),
        )

        // 5. Accent clasp pill
        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color(0xFF2563EB), Color(0xFF0EA5E9)),
                startX = x(44f),
                endX = x(64f),
            ),
            topLeft = Offset(x(44f), y(66.5f)),
            size = Size(x(20f), y(5.2f)),
            cornerRadius = CornerRadius(x(2.6f), y(2.6f)),
        )
    }
}
