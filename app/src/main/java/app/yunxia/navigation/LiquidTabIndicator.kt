package app.yunxia.navigation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.yunxia.core.designsystem.component.GalleryEase
import kotlin.math.abs

/** Positions are in tab units so resizing the window never leaves the lens between slots. */
@Stable
internal class TabLens(
    private val selected: Float,
    private val front: State<Float>,
    private val back: State<Float>,
    private val pressure: State<Float>,
) {
    val center get() = (front.value + back.value) * .5f
    val stretch get() = (front.value - back.value).coerceIn(-.30f, .30f)
    val press get() = pressure.value
    // Soften the departing rim without blinking the lens off on a long jump or reversal.
    val opacity get() = (1f - .66f * abs(center - selected).coerceAtMost(1f) + 1.5f * abs(stretch)).coerceAtMost(1f)
}

@Composable
internal fun rememberTabLens(selected: Tab, pressedIndex: Int): TabLens {
    // Both ends retarget in place, including when a tap reverses a slide in flight.
    val pressed = pressedIndex >= 0
    val pull = if (pressed) (pressedIndex - selected.ordinal).coerceIn(-1, 1) * .06f else 0f
    val target = selected.ordinal + pull
    val front = animateFloatAsState(target, tween(195, easing = GalleryEase), label = "Lens front")
    val back = animateFloatAsState(target, tween(335, easing = GalleryEase), label = "Lens tail")
    val pressure = animateFloatAsState(
        if (pressed) 1f else 0f, tween(if (pressed) 90 else 185, easing = GalleryEase), label = "Lens pressure",
    )
    return remember(selected) { TabLens(selected.ordinal.toFloat(), front, back, pressure) }
}

/** One clipped layer for the entire group. All frame-by-frame reads stay in graphicsLayer. */
@Composable
internal fun BoxScope.LiquidTabIndicator(lens: TabLens, vertical: Boolean) {
    val surface = MaterialTheme.colorScheme.surface
    val ink = MaterialTheme.colorScheme.onSurface
    val dark = surface.luminance() < .5f
    val fill = remember(surface, ink) {
        Brush.verticalGradient(
            0f to lerp(surface, Color.White, .15f),
            .16f to surface.copy(alpha = .90f),
            .65f to surface.copy(alpha = .68f),
            .92f to lerp(surface, ink, .045f),
            1f to lerp(surface, Color.White, .13f),
        )
    }
    val rim = remember(ink, dark) {
        Brush.linearGradient(
            0f to ink.copy(alpha = .20f),
            .23f to ink.copy(alpha = if (dark) .48f else .055f),
            .52f to ink.copy(alpha = .12f),
            .84f to ink.copy(alpha = .20f),
            1f to ink.copy(alpha = if (dark) .34f else .06f),
        )
    }
    val reflection = remember {
        Brush.linearGradient(
            .15f to Color.Transparent,
            .44f to Color.White,
            .56f to Color.White,
            .85f to Color.Transparent,
        )
    }
    val fraction = 1f / Tab.entries.size
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    Box(Modifier.matchParentSize()) {
        Box(
            Modifier.fillMaxWidth(if (vertical) 1f else fraction).fillMaxHeight(if (vertical) fraction else 1f)
                .graphicsLayer {
                    val stretch = abs(lens.stretch)
                    val length = 1f + stretch - .035f * lens.press
                    val thickness = 1f - .31f * stretch - .065f * lens.press
                    alpha = lens.opacity
                    scaleX = if (vertical) thickness else length
                    scaleY = if (vertical) length else thickness
                    translationX = if (vertical) 0f else direction * size.width * lens.center
                    translationY = if (vertical) size.height * lens.center else 0f
                    shape = CircleShape
                    clip = true
                }
                .background(fill).border(.5.dp, rim, CircleShape),
        ) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val shift = lens.stretch * 1.5f
                    translationX = if (vertical) 0f else size.width * shift * direction
                    translationY = if (vertical) size.height * shift else 0f
                    alpha = (.04f + abs(shift) + .12f * lens.press) * if (dark) .22f else 1f
                }.background(reflection),
            )
        }
    }
}
