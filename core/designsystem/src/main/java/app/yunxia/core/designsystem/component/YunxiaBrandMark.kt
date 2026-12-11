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
 * Yunxia brand mark (云霞层匣) matching the launcher icon: twilight-to-dawn aurora sky backdrop
 * with three cascading frosted folder-vault layers. Rendered purely on Canvas so feature modules
 * stay decoupled from app resources.
 */
@Composable
fun YunxiaBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 72.dp,
) {
    val shape = RoundedCornerShape(size * 0.28f)
    Canvas(modifier.size(size).clip(shape)) {
        val s = this.size.minDimension / 72f
        fun x(v: Float) = (v - 18f) * s
        fun y(v: Float) = (v - 18f) * s

        // 1. Twilight-to-dawn sky gradient (暮蓝 → 靛紫 → 绯红 → 暖霞)
        drawRect(
            brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to Color(0xFF1E1B4B),
                    0.40f to Color(0xFF4338CA),
                    0.76f to Color(0xFFC0569B),
                    1.0f to Color(0xFFF97316),
                ),
                start = Offset(x(18f), y(18f)),
                end = Offset(x(90f), y(90f)),
            ),
        )
        // Warm golden horizon glow
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to Color(0x85FDE68A),
                    0.55f to Color(0x29FB923C),
                    1.0f to Color(0x00FB923C),
                ),
                center = Offset(x(74f), y(80f)),
                radius = 44f * s,
            ),
            radius = 44f * s,
            center = Offset(x(74f), y(80f)),
        )

        // 2. Backmost translucent glass sheet
        drawRoundRect(
            color = Color(0x47FFFFFF),
            topLeft = Offset(x(37f), y(30f)),
            size = Size(34f * s, 22f * s),
            cornerRadius = CornerRadius(6f * s, 6f * s),
        )

        // 3. Middle frosted sheet
        drawRoundRect(
            color = Color(0x85FFFFFF),
            topLeft = Offset(x(32.5f), y(36f)),
            size = Size(43f * s, 26f * s),
            cornerRadius = CornerRadius(7.5f * s, 7.5f * s),
        )

        // 4. Soft ambient shadow beneath front vault card
        drawRoundRect(
            color = Color(0x381E1B4B),
            topLeft = Offset(x(28f), y(45f)),
            size = Size(52f * s, 33f * s),
            cornerRadius = CornerRadius(10f * s, 10f * s),
        )

        // 5. Front precision folder-vault card with refined top tab
        val front = Path().apply {
            moveTo(x(36f), y(42f))
            lineTo(x(47.5f), y(42f))
            cubicTo(x(49.5f), y(42f), x(50.8f), y(43.2f), x(52.2f), y(44.8f))
            lineTo(x(53.6f), y(46.4f))
            cubicTo(x(54.5f), y(47.4f), x(55.8f), y(48f), x(57.2f), y(48f))
            lineTo(x(72f), y(48f))
            cubicTo(x(76.4f), y(48f), x(80f), y(51.6f), x(80f), y(56f))
            lineTo(x(80f), y(68f))
            cubicTo(x(80f), y(73.5f), x(75.5f), y(78f), x(70f), y(78f))
            lineTo(x(38f), y(78f))
            cubicTo(x(32.5f), y(78f), x(28f), y(73.5f), x(28f), y(68f))
            lineTo(x(28f), y(50f))
            cubicTo(x(28f), y(45.6f), x(31.6f), y(42f), x(36f), y(42f))
            close()
        }
        drawPath(
            path = front,
            brush = Brush.linearGradient(
                colors = listOf(Color(0xF5FFFFFF), Color(0xDBFFF1E6)),
                start = Offset(x(30f), y(42f)),
                end = Offset(x(78f), y(78f)),
            ),
        )

        // 6. Luminous accent bar
        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color(0xE66366F1), Color(0xE6EC4899)),
                startX = x(44f),
                endX = x(64f),
            ),
            topLeft = Offset(x(44f), y(61f)),
            size = Size(20f * s, 4.2f * s),
            cornerRadius = CornerRadius(2.1f * s, 2.1f * s),
        )
    }
}
