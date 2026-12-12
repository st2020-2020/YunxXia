package app.yunxia.navigation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.yunxia.core.designsystem.component.GalleryEase
import kotlin.math.abs
import kotlin.math.tanh

/** Distances are in dp, velocity in dp/s. A short flick must finish in the same direction. */
internal fun swipeStep(dx: Float, dy: Float, velocity: Float, width: Float, rtl: Boolean): Int {
    val distance = abs(dx)
    if (distance < 24f || distance < 1.4f * abs(dy)) return 0
    val fling = abs(velocity) >= 650f && dx * velocity > 0f
    if (!fling && distance < (width * .20f).coerceIn(48f, 88f)) return 0
    return if ((dx < 0f) != rtl) 1 else -1
}

/**
 * Listen inside the NavHost only. The content gets the Main pass first, so a space switch,
 * a consumed child scroll or long-press selection cannot also commit a page change.
 */
@Composable
internal fun Modifier.tabSwipes(selected: Tab?, onSelect: (Tab) -> Unit): Modifier {
    if (selected == null) return this
    val select by rememberUpdatedState(onSelect)
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val rtl = direction == LayoutDirection.Rtl
    val insets = WindowInsets.systemGestures
    val edge = with(density) { 16.dp.roundToPx() }
    val left = maxOf(edge, insets.getLeft(density, direction))
    val right = maxOf(edge, insets.getRight(density, direction))
    var pull by remember(selected) { mutableFloatStateOf(0f) }
    // Rebound only on cancellation. A restored tab must cover the old page from its first frame.
    val offset = key(selected) {
        animateFloatAsState(
            pull, if (pull == 0f) tween(150, easing = GalleryEase) else snap(), label = "Page drag",
        )
    }
    return this.pointerInput(selected, left, right, rtl) {
        val slop = viewConfiguration.touchSlop
        val velocity = VelocityTracker()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.position.x < left || down.position.x >= size.width - right) return@awaitEachGesture
            velocity.resetTracking()
            velocity.addPosition(down.uptimeMillis, down.position)
            var dragging = false
            try {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Main).changes.singleOrNull() ?: break
                    if (change.id != down.id || change.isConsumed) break
                    val delta = change.position - down.position
                    velocity.addPosition(change.uptimeMillis, change.position)
                    if (!dragging) {
                        if (!change.pressed) break
                        if (delta.getDistance() <= slop) continue
                        if (abs(delta.x) < 1.4f * abs(delta.y)) break
                        dragging = true
                    }
                    if (!change.pressed) {
                        if (change.changedToUp()) {
                            val step = swipeStep(
                                delta.x / density.density, delta.y / density.density,
                                velocity.calculateVelocity().x / density.density, size.width / density.density, rtl,
                            )
                            change.consume()
                            if (step != 0) Tab.entries.getOrNull(selected.ordinal + step)?.let(select)
                        }
                        break
                    }
                    // Consume even an outward swipe at the first/last tab to cancel the underlying row click.
                    change.consume()
                    val forward = (delta.x < 0f) != rtl
                    val canMove = if (forward) selected != Tab.entries.last() else selected != Tab.entries.first()
                    val limit = if (canMove) 16.dp.toPx() else 4.dp.toPx()
                    pull = limit * tanh(delta.x / 140.dp.toPx())
                }
            } finally {
                pull = 0f
            }
        }
    }.graphicsLayer { translationX = offset.value }
}
