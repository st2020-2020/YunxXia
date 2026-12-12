package app.yunxia.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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

internal enum class Tab(val label: String, val icon: ImageVector) {
    Storage("存储", YunxiaIcons.Bucket),
    Transfers("传输", YunxiaIcons.Transfer),
    Settings("设置", YunxiaIcons.Settings),
}

/** Slide the whole bar out on drill-down. Tab changes leave the bar and its single lens mounted. */
@Composable
internal fun NavigationChrome(selected: Tab?, count: Int, rail: Boolean, onSelect: (Tab) -> Unit) {
    var last by remember { mutableStateOf(Tab.Storage) }
    if (selected != null) SideEffect { last = selected }
    val enter = if (rail) expandHorizontally(tween(245, easing = GalleryEase), expandFrom = Alignment.End)
    else expandVertically(tween(245, easing = GalleryEase), expandFrom = Alignment.Top)
    val exit = if (rail) shrinkHorizontally(tween(205, easing = GalleryEase), shrinkTowards = Alignment.End)
    else shrinkVertically(tween(205, easing = GalleryEase), shrinkTowards = Alignment.Top)
    AnimatedVisibility(
        visible = selected != null,
        // Animate inside the safe area so no part of the dock crosses the system gesture handle.
        modifier = if (rail) Modifier else Modifier.navigationBarsPadding(),
        enter = enter + fadeIn(tween(215, easing = GalleryEase)),
        exit = exit + fadeOut(tween(185, easing = GalleryEase)),
    ) {
        val select: (Tab) -> Unit = { if (selected != null) onSelect(it) }
        if (rail) GalleryRail(selected ?: last, count, select)
        else GalleryNavigation(selected ?: last, count, select)
    }
}

/** A short landscape window needs its vertical space for files, especially with gesture insets. */
@Composable
internal fun GalleryRail(selected: Tab, count: Int, onSelect: (Tab) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.fillMaxHeight().statusBarsPadding().padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.width(72.dp).clip(CircleShape).background(scheme.surfaceContainer)
            .verticalScroll(rememberScrollState()).padding(4.dp)) {
            RailItems(selected, count, onSelect)
        }
    }
}

@Composable
private fun BoxScope.RailItems(selected: Tab, count: Int, onSelect: (Tab) -> Unit) {
    val lens = rememberDockMotion(selected)
    LiquidTabIndicator(lens)
    Column(Modifier.selectableGroup()) {
        Tab.entries.forEach { tab ->
            GalleryDestination(tab, tab == selected, count, lens, Modifier.fillMaxWidth()) {
                lens.onClick(tab.ordinal)
                onSelect(tab)
            }
        }
    }
}

@Composable
private fun GalleryDestination(
    tab: Tab,
    active: Boolean,
    count: Int,
    lens: DockMotion,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tint = if (active) scheme.primary else scheme.onSurface
    // A per-tab ripple can outlive the selection and look like a second indicator.
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val icon = Modifier.size(24.dp).graphicsLayer {
        // Magnification follows the lens. Only the selected tab gets the accent and selected semantics.
        val coverage = (1f - 2f * abs(lens.center - tab.ordinal)).coerceAtLeast(0f)
        scaleX = 1f + .075f * coverage
        scaleY = scaleX
    }
    Column(
        modifier.heightIn(min = 55.dp)
            .selectable(active, interactionSource = source, indication = null, role = Role.Tab, onClick = onClick)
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
