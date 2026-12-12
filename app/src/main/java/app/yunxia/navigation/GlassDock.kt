package app.yunxia.navigation

import android.app.ActivityManager
import android.content.Context
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Badge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.abs

@Composable
internal fun GalleryNavigation(selected: Tab, transferCount: Int, onSelect: (Tab) -> Unit) {
    Box(Modifier.fillMaxWidth().navigationBarsPadding(), contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.widthIn(max = 396.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
            // A three-destination tray is at most one file row high. Keep the hit areas usable in split screen.
            val tray = minOf(maxWidth, (maxWidth * .70f).coerceIn(192.dp, 240.dp))
            val height = maxOf(tray * (TrayHeight / TrayWidth), 48.dp)
            val layer = height + 16.dp
            val density = LocalDensity.current
            val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
            val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            val widthPx = constraints.maxWidth
            if (widthPx < 2) return@BoxWithConstraints
            val scene = remember(widthPx, density, dark, rtl) {
                with(density) { DockScene(widthPx, layer.roundToPx(), tray.toPx(), dark, rtl) }
            }
            var pointer by remember(scene) { mutableStateOf<Float?>(null) }
            val select by rememberUpdatedState(onSelect)
            GlassLayer(scene, selected, pointer, Modifier.fillMaxWidth().height(layer))
            Row(
                Modifier.size(tray, height).selectableGroup()
                    .pointerInput(scene) {
                        trackFinger(rtl, { pointer = it }) { select(it) }
                    }
                    .pointerInput(scene) {
                        // A mouse or a hovering stylus can move the glass without changing pages.
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull() ?: continue
                                if (change.pressed || change.type == PointerType.Touch) continue
                                when (event.type) {
                                    PointerEventType.Exit -> pointer = null
                                    PointerEventType.Enter, PointerEventType.Move ->
                                        pointer = pointerPosition(change.fraction(size.width, rtl))
                                }
                            }
                        }
                    },
            ) {
                Tab.entries.forEach { tab ->
                    DockTarget(tab, tab == selected, transferCount, Modifier.weight(1f)) { select(tab) }
                }
            }
        }
    }
}

private fun PointerInputChange.fraction(width: Int, rtl: Boolean): Float =
    (position.x / width.coerceAtLeast(1)).let { if (rtl) 1f - it else it }

private suspend fun PointerInputScope.trackFinger(
    rtl: Boolean,
    preview: (Float?) -> Unit,
    select: (Tab) -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val slop = viewConfiguration.touchSlop
        var dragging = false
        preview(pointerPosition(down.fraction(size.width, rtl)))
        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.singleOrNull()?.takeIf { it.id == down.id } ?: break
                val delta = change.position - down.position
                if (change.isConsumed || change.position.y !in -slop..(size.height + slop)) break
                if (!dragging && abs(delta.y) > slop && abs(delta.y) > abs(delta.x)) break
                if (abs(delta.x) > slop) dragging = true
                val fraction = change.fraction(size.width, rtl)
                if (!change.pressed) {
                    // Plain taps stay with selectable, preserving keyboard and TalkBack activation.
                    if (dragging && change.changedToUp() && fraction in 0f..1f) {
                        change.consume()
                        select(Tab.entries[nearestSlot(fraction, Tab.entries.size)])
                    }
                    break
                }
                if (dragging) change.consume()
                preview(pointerPosition(fraction))
            }
        } finally {
            preview(null)
        }
    }
}

@Composable
private fun DockTarget(tab: Tab, active: Boolean, count: Int, modifier: Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val accent = MaterialTheme.colorScheme.primary
    val badge = tab == Tab.Transfers && count > 0
    Box(
        modifier.fillMaxHeight().selectable(active, source, null, role = Role.Tab, onClick = onClick)
            .semantics {
                contentDescription = tab.label
                if (badge) stateDescription = "${count} 项传输待处理"
            }.drawBehind {
                // The marker always belongs to the live page, even while the lens is on patrol.
                if (active) drawCircle(accent, 2.dp.toPx(), Offset(center.x, size.height * .82f))
                if (focused) drawCircle(accent, size.height * .43f, style = Stroke(1.5.dp.toPx()))
            },
        contentAlignment = Alignment.Center,
    ) {
        if (badge) Badge(
            Modifier.offset(x = 17.dp, y = (-12).dp),
            containerColor = accent, contentColor = MaterialTheme.colorScheme.onPrimary,
        ) {
            Text(if (count > 99) "99+" else count.toString(), fontSize = 10.sp, lineHeight = 12.sp)
        }
    }
}

@Composable
private fun GlassLayer(scene: DockScene, selected: Tab, pointer: Float?, modifier: Modifier) {
    val context = LocalContext.current
    var available by remember {
        val service = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        mutableStateOf(service.deviceConfigurationInfo.reqGlEsVersion >= 0x30000)
    }
    val durationScale by produceState(1f) {
        val scale = coroutineContext[MotionDurationScale]
        snapshotFlow { scale?.scaleFactor ?: 1f }.collect { value = it }
    }
    val input = DockInput(scene, selected.ordinal, pointer, durationScale)
    Box(modifier) {
        // The unwarped texture is visible during EGL startup. A missing/failed driver keeps a working dock.
        if (available) {
            Canvas(Modifier.matchParentSize()) { drawImage(scene.image) }
            AndroidView(
                factory = { DockTexture(it).apply { fallback = { available = false } } },
                update = { it.bind(input) },
                modifier = Modifier.matchParentSize(),
            )
        } else {
            CanvasDock(input, Modifier.matchParentSize())
        }
    }
}

/** A missing EGL driver only changes the optics. Hit targets, timing and navigation stay identical. */
@Composable
private fun CanvasDock(input: DockInput, modifier: Modifier) {
    val scene = input.scene
    val latest by rememberUpdatedState(input)
    val running = input.durationScale > 0f && LocalWindowInfo.current.isWindowFocused
    var frame by remember(scene) { mutableStateOf(input.stillLens()) }
    LaunchedEffect(scene, running) {
        if (!running) return@LaunchedEffect
        val motion = DockMotion(Tab.entries.size, input.selected)
        var last = 0L
        while (true) {
            withInfiniteAnimationFrameNanos { now ->
                frame = latest.frame(motion, now, last)
                last = now
            }
        }
    }
    val path = remember { Path() }
    Canvas(modifier) {
        drawImage(scene.image)
        val lens = if (running) frame else input.stillLens()
        val c = Offset(scene.lensX(lens.position), center.y)
        val w = lens.halfWidth * scene.scale
        val h = lens.halfHeight * scene.scale
        val corner = CornerRadius(h)
        path.reset()
        path.addRoundRect(RoundRect(c.x - w, c.y - h, c.x + w, c.y + h, corner))
        clipPath(path) {
            scale(1.13f, c) { drawImage(scene.image) }
            drawRect(Color(0x2838BDF8))
        }
        drawRoundRect(
            Color.White.copy(alpha = .82f), c - Offset(w, h), Size(w * 2f, h * 2f), corner,
            style = Stroke(1.dp.toPx()),
        )
    }
}
