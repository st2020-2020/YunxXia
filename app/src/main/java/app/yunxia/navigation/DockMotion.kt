package app.yunxia.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalWindowInfo
import app.yunxia.core.designsystem.component.GalleryEase
import kotlin.math.abs

// Coordinates are relative to the 640-unit optical scene.
internal const val TrayFraction = .64f
internal const val TrayWidth = 640f * TrayFraction
internal const val TrayHeight = 102f

internal fun iconPosition(slot: Int, count: Int): Float =
    iconPosition(slot.toFloat(), count)

private fun iconPosition(slot: Float, count: Int): Float =
    .5f + ((slot + .5f) / count - .5f) * TrayFraction

internal fun nearestSlot(fraction: Float, count: Int): Int =
    (fraction * count).toInt().coerceIn(0, count - 1)

internal data class LensFrame(val position: Float, val velocity: Float = 0f) {
    val halfWidth get() = 46.08f * (1f + .22f * abs(velocity))
    val halfHeight get() = 45.60f * (1f - .07f * abs(velocity))
}

@Composable
internal fun rememberDockMotion(selected: Tab, scene: DockScene? = null): DockMotion {
    val motion = remember(scene) { DockMotion(Tab.entries.size, selected.ordinal) }
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(motion, selected, focused) {
        motion.select(selected.ordinal, focused)
    }
    return motion
}

/** One position in tab units for both the portrait glass and the landscape rail. */
internal class DockMotion(private val count: Int, initial: Int) {
    private val position = Animatable(initial.toFloat())
    private var clicked: Int? = null
    val center get() = position.value
    private val speed get() = if (position.isRunning) {
        (position.velocity * TrayFraction / count * .45f).coerceIn(-1f, 1f)
    } else 0f

    fun onClick(slot: Int) {
        clicked = slot
    }

    suspend fun select(slot: Int, focused: Boolean) {
        val destination = slot.toFloat()
        val slide = focused && clicked == slot
        clicked = null
        if (slide && center != destination) {
            // The caller cancels this effect on a new selection. Retarget from the current position.
            position.animateTo(destination, tween(285, easing = GalleryEase))
        } else {
            position.snapTo(destination)
        }
    }

    fun frame() = LensFrame(iconPosition(center, count), speed)

    // Keep the stretched ends of the landscape indicator inside the rail.
    val stretch: Float get() {
        val room = 2f * minOf(center, count - 1f - center).coerceAtLeast(0f)
        return (.26f * speed).coerceIn(-room, room)
    }
}
