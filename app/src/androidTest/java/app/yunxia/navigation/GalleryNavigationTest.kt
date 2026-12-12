package app.yunxia.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.yunxia.core.designsystem.theme.YunxiaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

class GalleryNavigationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun bottomBarKeepsOneSelection() = checkSelection(rail = false)

    @Test fun railKeepsOneSelection() = checkSelection(rail = true)

    @Test
    fun glassStretchesAndRetargetsWithinTheTrack() {
        var selected by mutableStateOf(Tab.Storage)
        lateinit var lens: TabLens
        compose.setContent { lens = rememberTabLens(selected, pressedIndex = -1) }
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { selected = Tab.Settings }
        compose.mainClock.advanceTimeBy(80)
        assertTrue(lens.stretch > 0f)
        compose.runOnIdle { selected = Tab.Storage }
        var reversed = false
        repeat(26) {
            compose.mainClock.advanceTimeByFrame()
            val halfStretch = abs(lens.stretch) / 2
            assertTrue(lens.center - halfStretch >= -.001f)
            assertTrue(lens.center + halfStretch <= Tab.entries.lastIndex + .001f)
            assertTrue(lens.opacity > 0f)
            if (lens.stretch < 0f) reversed = true
        }
        assertTrue(reversed)
        assertEquals(0f, lens.center, .001f)
        assertEquals(0f, lens.stretch, .001f)
    }

    @Test
    fun lastTapWinsWhileRestoringFolder() {
        lateinit var nav: NavHostController
        val folder = BrowserRoute("sample", "cn-shanghai", "docs/")
        compose.setContent {
            YunxiaTheme {
                nav = rememberNavController()
                val entry by nav.currentBackStackEntryAsState()
                val tabs = rememberTabNavigation(nav, entry)
                Column {
                    NavHost(nav, startDestination = BucketsRoute, modifier = Modifier.weight(1f)) {
                        tabScreen<BucketsRoute> { Text("首页") }
                        tabScreen<BrowserRoute> { Text(it.toRoute<BrowserRoute>().prefix) }
                        tabScreen<TransfersRoute> { Text("任务列表") }
                        tabScreen<SettingsRoute> { Text("偏好设置") }
                    }
                    tabs.selected?.let { GalleryNavigation(it, 0, tabs.select) }
                }
            }
        }
        compose.runOnIdle { nav.navigate(folder) }
        compose.onNodeWithText(folder.prefix).assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        for (target in listOf(Tab.Transfers, Tab.Settings, Tab.Storage, Tab.Transfers, Tab.Settings)) {
            compose.onNodeWithText(target.label).performTouchInput { click() }
            compose.mainClock.advanceTimeBy(48)
            compose.onNodeWithText(target.label).assertIsSelected()
        }
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText("偏好设置").assertIsDisplayed()
        compose.onNodeWithText(Tab.Storage.label).performTouchInput { click() }
        compose.onNodeWithText(folder.prefix).assertIsDisplayed()
        compose.runOnIdle { assertEquals(folder, nav.currentBackStackEntry!!.toRoute<BrowserRoute>()) }
    }

    private fun checkSelection(rail: Boolean) {
        compose.setContent {
            YunxiaTheme {
                var selected by remember { mutableStateOf(Tab.Storage) }
                if (rail) GalleryRail(selected, 0) { selected = it }
                else GalleryNavigation(selected, 0) { selected = it }
            }
        }
        val storage = compose.onNodeWithText(Tab.Storage.label)
        val transfers = compose.onNodeWithText(Tab.Transfers.label)
        val settings = compose.onNodeWithText(Tab.Settings.label)
        val track = transfers.backgroundPixel()
        val indicator = storage.backgroundPixel()
        assertNotEquals(indicator, track)
        compose.mainClock.autoAdvance = false

        // A pressed but unselected tab must not paint a second pill.
        transfers.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(160)
        storage.assertIsSelected()
        transfers.assertIsNotSelected()
        assertEquals(track, transfers.backgroundPixel())
        transfers.performTouchInput { cancel() }
        compose.mainClock.advanceTimeBy(400)
        storage.assertIsSelected()
        assertEquals(indicator, storage.backgroundPixel())
        transfers.performTouchInput { click() }
        compose.mainClock.advanceTimeBy(32)
        transfers.assertIsSelected()

        // Interrupt the slide, reverse it, then reselect the current tab before it settles.
        for (target in listOf(settings, storage, settings, transfers, transfers)) {
            target.performTouchInput { click() }
            compose.mainClock.advanceTimeBy(48)
            compose.onAllNodes(isSelected()).assertCountEquals(1)
            target.assertIsSelected()
        }
        compose.mainClock.advanceTimeBy(400)
        assertEquals(track, storage.backgroundPixel())
        assertEquals(indicator, transfers.backgroundPixel())
        assertEquals(track, settings.backgroundPixel())
    }

    // Sample inside the rounded ends, clear of the icon, label and edge stroke.
    private fun SemanticsNodeInteraction.backgroundPixel() = captureToImage().toPixelMap().let {
        it[it.width / 5, it.height / 2]
    }
}
