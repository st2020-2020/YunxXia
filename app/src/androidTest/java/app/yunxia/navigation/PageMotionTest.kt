package app.yunxia.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Check the pixels *between* destinations. Final-state tests also pass when a page just snaps. */
class PageMotionTest {
    @get:Rule val compose = createComposeRule()
    private var tab by mutableStateOf(Tab.Storage)
    private val resumed = mutableListOf<Tab>()
    private val colors = listOf(Color.Red, Color.Green, Color.Blue)
    private val pages get() = compose.onNodeWithTag("pager")

    // Match MainActivity, including the side-mounted three-button navigation bar in landscape.
    @Composable
    private fun Modifier.viewport() = fillMaxSize()
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        .testTag("pager")

    private fun launch(direction: LayoutDirection = LayoutDirection.Ltr) {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                TabPager(tab, true, { tab = it }, Modifier.viewport()) { page ->
                    LifecycleResumeEffect(page) {
                        resumed.add(page)
                        onPauseOrDispose {}
                    }
                    Box(Modifier.fillMaxSize().background(colors[page.ordinal]))
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
    }

    /** Scan a row through the middle, with no overlap or exposed background allowed. */
    private fun fractions(): List<Float> {
        val image = pages.captureToImage().toPixelMap()
        val counts = IntArray(colors.size)
        val palette = colors.map(Color::toArgb)
        for (x in 0 until image.width) {
            val index = palette.indexOf(image[x, image.height / 2].toArgb())
            assertTrue("Gap at column $x", index >= 0)
            counts[index]++
        }
        return counts.map { it.toFloat() / image.width }
    }

    @Test fun dragTracksTheFingerAndCompletesFromTheReleasedPosition() {
        launch()
        pages.performTouchInput {
            down(Offset(width * .85f, center.y))
            moveBy(Offset(width * -.32f, 0f), 140)
        }
        compose.mainClock.advanceTimeBy(64)
        assertEquals(.32f, fractions()[1], .025f)
        assertEquals(Tab.Storage, tab)
        assertEquals(listOf(Tab.Storage), resumed)
        pages.performTouchInput { moveBy(Offset(width * -.2f, 0f), 95) }
        compose.mainClock.advanceTimeBy(48)
        assertEquals(.52f, fractions()[1], .025f)
        pages.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(64)
        assertTrue(fractions()[1] in 0.52f..0.995f)
        compose.mainClock.advanceTimeBy(320)
        assertEquals(1f, fractions()[1])
        assertEquals(Tab.Transfers, tab)
    }

    @Test fun cancellingAPeekSlidesBackWithoutActivatingTheNeighbour() {
        launch(LayoutDirection.Rtl)
        pages.performTouchInput {
            down(Offset(width * .15f, center.y))
            moveBy(Offset(width * .45f, 0f), 170)
        }
        compose.mainClock.advanceTimeBy(64)
        assertEquals(.45f, fractions()[1], .025f)
        pages.performTouchInput { cancel() }
        compose.mainClock.advanceTimeBy(64)
        assertTrue(fractions()[1] in 0.005f..0.44f)
        compose.mainClock.advanceTimeBy(320)
        assertEquals(1f, fractions()[0])
        assertEquals(listOf(Tab.Storage), resumed)
    }

    @Test fun detailSlidesInAndReversesOnPopWithoutUncoveringTheWindow() {
        lateinit var nav: NavHostController
        compose.setContent {
            nav = rememberNavController()
            PageNavigation(nav, BucketsRoute, Modifier.viewport()) {
                composable<BucketsRoute> { Box(Modifier.fillMaxSize().background(colors[0])) }
                composable<HistoryRoute> { Box(Modifier.fillMaxSize().background(colors[1])) }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { nav.navigate(HistoryRoute) }
        compose.mainClock.advanceTimeBy(96)
        val entering = fractions()[1]
        assertTrue("Entering $entering", entering in 0.05f..0.98f)
        compose.mainClock.advanceTimeBy(340)
        assertEquals(1f, fractions()[1])
        compose.runOnIdle { nav.popBackStack() }
        compose.mainClock.advanceTimeBy(80)
        val leaving = fractions()[1]
        assertTrue("Leaving $leaving", leaving in 0.02f..0.95f)
        compose.mainClock.advanceTimeBy(340)
        assertEquals(1f, fractions()[0])
    }

    @Test fun directEndToEndTapsSkipTheMiddleAndCanReverseInFlight() {
        launch()
        compose.runOnIdle { tab = Tab.Settings }
        compose.mainClock.advanceTimeBy(80)
        val first = fractions()
        assertEquals(0f, first[1])
        assertTrue(first[2] in 0.05f..0.96f)
        compose.runOnIdle { tab = Tab.Storage }
        compose.mainClock.advanceTimeBy(96)
        val reverse = fractions()
        assertEquals(0f, reverse[1])
        assertTrue(reverse[2] < first[2])
        compose.mainClock.advanceTimeBy(380)
        assertEquals(1f, fractions()[0])
        for (destination in listOf(Tab.Settings, Tab.Storage)) {
            compose.runOnIdle { tab = destination }
            repeat(5) {
                compose.mainClock.advanceTimeBy(64)
                assertEquals(0f, fractions()[1])
            }
            compose.mainClock.advanceTimeBy(80)
            assertEquals(1f, fractions()[destination.ordinal])
        }
        compose.runOnIdle { tab = Tab.Transfers }
        compose.mainClock.advanceTimeBy(400)
        assertEquals(1f, fractions()[1])
    }
}
