package app.yunxia.navigation

import android.app.ActivityManager
import android.content.Context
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
            val motion = rememberDockMotion(selected, scene)
            val select by rememberUpdatedState(onSelect)
            GlassLayer(scene, motion, Modifier.fillMaxWidth().height(layer))
            Row(
                Modifier.size(tray, height).selectableGroup()
                    .pointerInput(scene) { trackFinger(rtl) { select(it) } },
            ) {
                Tab.entries.forEach { tab ->
                    DockTarget(tab, tab == selected, transferCount, Modifier.weight(1f)) {
                        motion.onClick(tab.ordinal)
                        select(tab)
                    }
                }
            }
        }
    }
}

private fun PointerInputChange.fraction(width: Int, rtl: Boolean): Float =
    (position.x / width.coerceAtLeast(1)).let { if (rtl) 1f - it else it }

private suspend fun PointerInputScope.trackFinger(
    rtl: Boolean,
    select: (Tab) -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val slop = viewConfiguration.touchSlop
        var dragging = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.singleOrNull()?.takeIf { it.id == down.id } ?: break
            val delta = change.position - down.position
            if (change.isConsumed || change.position.y !in -slop..(size.height + slop)) break
            if (!dragging && abs(delta.y) > slop && abs(delta.y) > abs(delta.x)) break
            if (abs(delta.x) > slop) dragging = true
            if (!change.pressed) {
                // Plain taps stay with selectable, preserving keyboard and TalkBack activation.
                val fraction = change.fraction(size.width, rtl)
                if (dragging && change.changedToUp() && fraction in 0f..1f) {
                    change.consume()
                    select(Tab.entries[nearestSlot(fraction, Tab.entries.size)])
                }
                break
            }
            if (dragging) change.consume()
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
private fun GlassLayer(scene: DockScene, motion: DockMotion, modifier: Modifier) {
    val context = LocalContext.current
    var available by remember {
        val service = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        mutableStateOf(service.deviceConfigurationInfo.reqGlEsVersion >= 0x30000)
    }
    Box(modifier) {
        // The unwarped texture is visible during EGL startup. A missing/failed driver keeps a working dock.
        if (available) {
            Canvas(Modifier.matchParentSize()) { drawImage(scene.image) }
            AndroidView(
                factory = { DockTexture(it).apply { fallback = { available = false } } },
                update = { it.bind(DockInput(scene, motion.frame())) },
                modifier = Modifier.matchParentSize(),
            )
        } else {
            CanvasDock(scene, motion, Modifier.matchParentSize())
        }
    }
}

/** A missing EGL driver only changes the optics. Hit targets, timing and navigation stay identical. */
@Composable
private fun CanvasDock(scene: DockScene, motion: DockMotion, modifier: Modifier) {
    val path = remember { Path() }
    Canvas(modifier) {
        drawImage(scene.image)
        val lens = motion.frame()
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
