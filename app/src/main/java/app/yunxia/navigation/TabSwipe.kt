package app.yunxia.navigation

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs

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
internal fun Modifier.tabSwipes(
    selected: Tab?,
    onDrag: (Float?) -> Unit = {},
    onSelect: (Tab) -> Unit,
): Modifier {
    if (selected == null) return this
    val select by rememberUpdatedState(onSelect)
    val drag by rememberUpdatedState(onDrag)
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val rtl = direction == LayoutDirection.Rtl
    val insets = WindowInsets.systemGestures
    val edge = with(density) { 16.dp.roundToPx() }
    val left = maxOf(edge, insets.getLeft(density, direction))
    val right = maxOf(edge, insets.getRight(density, direction))
    return this.pointerInput(selected, left, right, rtl, density.density) {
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
                    val pages = delta.x / size.width.coerceAtLeast(1) * if (rtl) 1f else -1f
                    drag(pages.coerceIn(-1f, 1f))
                }
            } finally {
                if (dragging) drag(null)
            }
        }
    }
}
