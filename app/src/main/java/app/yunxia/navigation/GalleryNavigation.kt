package app.yunxia.navigation

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.yunxia.core.designsystem.component.GalleryEase

@Composable
internal fun GalleryNavigation(tabs: List<Tab>, selected: Int, transferCount: Int, onSelect: (Tab) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            Modifier.widthIn(max = 310.dp).fillMaxWidth().clip(CircleShape)
                .background(scheme.surfaceContainer).border(.5.dp, scheme.outlineVariant, CircleShape).padding(5.dp),
        ) {
            val cell = maxWidth / tabs.size
            val position by animateDpAsState(cell * selected.coerceAtLeast(0), tween(360, easing = GalleryEase))
            Box(Modifier.matchParentSize()) {
                Box(Modifier.offset { IntOffset(position.roundToPx(), 0) }.width(cell).fillMaxHeight().background(scheme.surface, CircleShape)
                    .border(.5.dp, scheme.outlineVariant, CircleShape))
            }
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                tabs.forEachIndexed { i, tab ->
                    GalleryDestination(tab, i == selected, transferCount, Modifier.weight(1f), onSelect)
                }
            }
        }
    }
}

/** A short landscape window needs its vertical space for files, especially with gesture insets. */
@Composable
internal fun GalleryRail(tabs: List<Tab>, selected: Int, count: Int, onSelect: (Tab) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.fillMaxHeight().statusBarsPadding().padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.width(72.dp).clip(CircleShape).background(scheme.surfaceContainer)
            .verticalScroll(rememberScrollState()).padding(4.dp).selectableGroup()) {
            tabs.forEachIndexed { i, tab ->
                val background = if (selected == i) scheme.surface else scheme.surfaceContainer
                GalleryDestination(tab, selected == i, count, Modifier.fillMaxWidth().background(background, CircleShape), onSelect)
            }
        }
    }
}

@Composable
private fun GalleryDestination(tab: Tab, active: Boolean, count: Int, modifier: Modifier, onSelect: (Tab) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val tint = if (active) scheme.primary else scheme.onSurface
    Column(
        modifier.heightIn(min = 55.dp).clip(CircleShape)
            .selectable(active, role = Role.Tab) { onSelect(tab) }.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        if (tab.route == TransfersRoute && count > 0) {
            BadgedBox(badge = {
                Badge(Modifier.offset(x = 10.dp, y = 2.dp)) {
                    Text(if (count > 99) "99+" else count.toString(), fontSize = 10.sp, lineHeight = 12.sp)
                }
            }) { Icon(tab.icon, null, Modifier.size(24.dp), tint) }
        } else Icon(tab.icon, null, Modifier.size(24.dp), tint)
        Text(tab.label, color = tint, style = MaterialTheme.typography.labelSmall, fontSize = 11.sp, maxLines = 1)
    }
}
