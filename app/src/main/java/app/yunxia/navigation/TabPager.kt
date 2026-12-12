package app.yunxia.navigation

import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner
import app.yunxia.core.designsystem.component.GalleryEase
import kotlin.math.abs
import kotlinx.coroutines.flow.filterNotNull

private val PagerState.position get() = currentPage + currentPageOffsetFraction

/**
 * Only the committed tab is saved. The pager owns the live layout of both sides of a swipe.
 * Stop an in-flight settle at its actual position if the user drags or selects another tab.
 */
@Composable
internal fun TabPager(
    selected: Tab,
    gesturesEnabled: Boolean,
    onSelect: (Tab) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (Tab) -> Unit,
) {
    val pager = remember { PagerState(currentPage = selected.ordinal) { Tab.entries.size } }
    var pages by remember { mutableStateOf<List<Tab>>(Tab.entries) }
    var drag by remember { mutableStateOf<Float?>(null) }
    val dragging by remember { derivedStateOf { drag != null } }

    LaunchedEffect(pager, selected, dragging) {
        if (dragging) {
            pager.scroll(MutatePriority.UserInput) {
                val start = pager.position
                snapshotFlow { drag }.filterNotNull().collect { delta ->
                    scrollBy((start + delta - pager.position) * pager.layoutInfo.pageSize)
                }
            }
        } else {
            // Make the end tabs neighbours for a direct tap. Keep the source in its slot and
            // the pages keyed by identity, so the middle page never flashes or loses its state.
            val from = pager.currentPage
            if (pager.currentPageOffsetFraction == 0f && abs(pages.indexOf(selected) - from) == 2) {
                pages = if (from == 0) listOf(pages.first(), selected, pages[1])
                else listOf(pages[1], selected, pages.last())
            }
            val target = pages.indexOf(selected)
            val distance = abs(target - pager.position)
            if (distance > 0f) {
                val duration = (160 + 150 * distance.coerceAtMost(1.4f)).toInt()
                pager.animateScrollToPage(target, animationSpec = tween(duration, easing = GalleryEase))
            }
            if (pages != Tab.entries) {
                pages = Tab.entries
                pager.requestScrollToPage(selected.ordinal)
            }
        }
    }

    // The recognizer gives child gestures, Android back and vertical scrolling priority.
    HorizontalPager(
        state = pager,
        modifier = modifier.fillMaxSize().clipToBounds().tabSwipes(
            selected.takeIf { gesturesEnabled }, onDrag = { drag = it }, onSelect = onSelect,
        ),
        key = { pages[it] },
        userScrollEnabled = false,
        overscrollEffect = null,
    ) { index ->
        val page = pages[index]
        val active = page == selected
        // A peek must not record history, restore a folder, or accept clicks on the departing page.
        val owner = rememberLifecycleOwner(if (active) Lifecycle.State.RESUMED else Lifecycle.State.STARTED)
        CompositionLocalProvider(LocalLifecycleOwner provides owner) {
            Box(Modifier.fillMaxSize().then(if (active) Modifier else inactivePage)) {
                content(page)
            }
        }
    }
}

private val inactivePage = Modifier.clearAndSetSemantics {}.pointerInput(Unit) {
    // Suppress a click here but allow the outer pager to take over a reversing drag.
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).consume()
    }
}
