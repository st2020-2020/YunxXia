package app.yunxia.feature.preview

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.launch

/** Scale + translation of a zoomable surface; pivot is the surface centre. */
@Stable
internal class ZoomState(private val maxScale: Float = 5f) {
    var scale by mutableFloatStateOf(1f)
        private set
    var offsetX by mutableFloatStateOf(0f)
        private set
    var offsetY by mutableFloatStateOf(0f)
        private set
    var size: IntSize = IntSize.Zero

    val isZoomed: Boolean get() = scale > 1.01f

    fun reset() {
        scale = 1f
        offsetX = 0f
        offsetY = 0f
    }

    /** Applies a pinch/pan step; [centroid] is in surface coordinates. */
    fun transform(zoom: Float, centroid: Offset, pan: Offset, verticalPan: Boolean) {
        val newScale = (scale * zoom).coerceIn(1f, maxScale)
        if (newScale <= 1f) {
            reset()
            return
        }
        val ratio = newScale / scale
        val cx = centroid.x - size.width / 2f
        val cy = centroid.y - size.height / 2f
        val maxX = size.width * (newScale - 1f) / 2f
        val maxY = size.height * (newScale - 1f) / 2f
        offsetX = ((offsetX - cx) * ratio + cx + pan.x).coerceIn(-maxX, maxX)
        offsetY = if (verticalPan) ((offsetY - cy) * ratio + cy + pan.y).coerceIn(-maxY, maxY) else 0f
        scale = newScale
    }

    suspend fun animateScaleTo(target: Float, centroid: Offset, verticalPan: Boolean) {
        animate(scale, target) { v, _ -> transform(v / scale, centroid, Offset.Zero, verticalPan) }
    }
}

@Composable
internal fun rememberZoomState(): ZoomState = remember { ZoomState() }

/**
 * Pinch-to-zoom, double-tap zoom and pan. Single-finger drags are only consumed while zoomed, so a
 * parent pager still swipes at 1x. With [onVerticalPan] the vertical pan is forwarded (e.g. to a
 * list) instead of moving the content, which lets a zoomed document keep scrolling.
 */
@Composable
internal fun Modifier.zoomable(
    state: ZoomState,
    onTap: () -> Unit,
    onVerticalPan: ((Float) -> Unit)? = null,
): Modifier {
    val scope = rememberCoroutineScope()
    val tap by rememberUpdatedState(onTap)
    val vertical by rememberUpdatedState(onVerticalPan)
    return this
        .onSizeChanged { state.size = it }
        .pointerInput(state) {
            detectTapGestures(
                onTap = { tap() },
                onDoubleTap = { p ->
                    scope.launch {
                        state.animateScaleTo(if (state.isZoomed) 1f else 2.5f, p, vertical == null)
                    }
                },
            )
        }
        .pointerInput(state) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do {
                    val event = awaitPointerEvent()
                    if (event.changes.none { it.isConsumed }) {
                        val multi = event.changes.count { it.pressed } > 1
                        if (multi || state.isZoomed) {
                            val centroid = event.calculateCentroid(useCurrent = false)
                            var pan = event.calculatePan()
                            val zoom = event.calculateZoom()
                            val forward = vertical
                            if (forward != null) {
                                forward(pan.y)
                                pan = Offset(pan.x, 0f)
                            }
                            if (centroid != Offset.Unspecified) {
                                state.transform(zoom, centroid, pan, forward == null)
                            }
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    }
                } while (event.changes.any { it.pressed })
            }
        }
        .graphicsLayer {
            scaleX = state.scale
            scaleY = state.scale
            translationX = state.offsetX
            translationY = state.offsetY
        }
}
