package app.yunxia.navigation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.yunxia.core.designsystem.component.GalleryEase
import app.yunxia.core.designsystem.icon.YunxiaIcons
import kotlin.math.abs

internal enum class Tab(val route: Any, val label: String, val icon: ImageVector) {
    Storage(BucketsRoute, "存储", YunxiaIcons.Bucket),
    Transfers(TransfersRoute, "传输", YunxiaIcons.Transfer),
    Settings(SettingsRoute, "设置", YunxiaIcons.Settings),
}

@Composable
internal fun GalleryNavigation(selected: Tab, transferCount: Int, onSelect: (Tab) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.widthIn(max = 310.dp).fillMaxWidth().clip(CircleShape)
                .background(scheme.surfaceContainer).border(.5.dp, scheme.outlineVariant, CircleShape).padding(5.dp),
        ) {
            NavigationItems(selected, transferCount, vertical = false, onSelect)
        }
    }
}

/** A short landscape window needs its vertical space for files, especially with gesture insets. */
@Composable
internal fun GalleryRail(selected: Tab, count: Int, onSelect: (Tab) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.fillMaxHeight().statusBarsPadding().padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.width(72.dp).clip(CircleShape).background(scheme.surfaceContainer)
            .verticalScroll(rememberScrollState()).padding(4.dp)) {
            NavigationItems(selected, count, vertical = true, onSelect)
        }
    }
}

@Composable
private fun BoxScope.NavigationItems(selected: Tab, count: Int, vertical: Boolean, onSelect: (Tab) -> Unit) {
    val sources = remember { Tab.entries.map { MutableInteractionSource() } }
    val pressed = sources.map { it.collectIsPressedAsState().value }
    val lens = rememberTabLens(selected, pressed.indexOfFirst { it })
    LiquidTabIndicator(lens, vertical)

    @Composable
    fun item(tab: Tab, modifier: Modifier) {
        GalleryDestination(
            tab, tab == selected, count, sources[tab.ordinal], pressed[tab.ordinal], lens, modifier, onSelect,
        )
    }
    if (vertical) {
        Column(Modifier.selectableGroup()) {
            Tab.entries.forEach { item(it, Modifier.fillMaxWidth()) }
        }
    } else {
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            Tab.entries.forEach { item(it, Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun GalleryDestination(
    tab: Tab,
    active: Boolean,
    count: Int,
    source: MutableInteractionSource,
    pressed: Boolean,
    lens: TabLens,
    modifier: Modifier,
    onSelect: (Tab) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tint = if (active) scheme.primary else scheme.onSurface
    // A per-tab ripple can outlive the selection and look like a second indicator.
    val focused by source.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        if (pressed) .9f else 1f, tween(if (pressed) 80 else 150, easing = GalleryEase), label = "Tab press",
    )
    val icon = Modifier.size(24.dp).graphicsLayer {
        // Magnification follows the lens. Only the selected tab gets the accent and selected semantics.
        val coverage = (1f - 2f * abs(lens.center - tab.ordinal)).coerceAtLeast(0f)
        scaleX = scale * (1f + .075f * coverage)
        scaleY = scaleX
    }
    Column(
        modifier.heightIn(min = 55.dp)
            .selectable(active, interactionSource = source, indication = null, role = Role.Tab) { onSelect(tab) }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        if (tab == Tab.Transfers && count > 0) {
            BadgedBox(badge = {
                Badge(Modifier.offset(x = 10.dp, y = 2.dp)) {
                    Text(if (count > 99) "99+" else count.toString(), fontSize = 10.sp, lineHeight = 12.sp)
                }
            }) { Icon(tab.icon, null, icon, tint) }
        } else Icon(tab.icon, null, icon, tint)
        Text(
            tab.label, color = tint, style = MaterialTheme.typography.labelSmall, fontSize = 11.sp, maxLines = 1,
            textDecoration = if (focused) TextDecoration.Underline else null,
        )
    }
}
