package app.yunxia.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import app.yunxia.core.data.LocalDataGraph
import app.yunxia.core.data.Location
import app.yunxia.core.data.fake.FakeBucketRepository
import app.yunxia.core.data.fake.FakeData
import app.yunxia.core.data.fake.FakeDataGraph
import app.yunxia.core.designsystem.theme.YunxiaTheme
import app.yunxia.feature.browser.BucketsScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class StorageHeaderTest {
    @get:Rule val compose = createComposeRule()

    private fun home(graph: FakeDataGraph, onTab: (Tab) -> Unit, onSearch: (Location) -> Unit = {}) {
        compose.setContent {
            YunxiaTheme {
                CompositionLocalProvider(LocalDataGraph provides graph) {
                    Box(Modifier.fillMaxSize().tabSwipes(Tab.Storage, onSelect = onTab)) {
                        BucketsScreen(
                            onOpenLocation = {}, onOpenPreview = { _, _ -> }, onShareLink = { _, _ -> },
                            onUpload = {}, onAddAccount = {}, onManageAccounts = {}, onSearch = onSearch,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun singleSpaceHeaderLetsHorizontalSwipesChangeTabs() {
        val tabs = mutableListOf<Tab>()
        home(FakeDataGraph(buckets = FakeBucketRepository(FakeData.buckets.take(1))), { tabs.add(it) })
        compose.onNodeWithText(FakeData.bucket.name).performTouchInput {
            swipe(center + Offset(width * .35f, 0f), center - Offset(width * .35f, 0f), 300)
        }
        compose.runOnIdle { assertEquals(listOf(Tab.Transfers), tabs) }
    }

    @Test
    fun bothSpacesRemainVisibleDuringTheSlide() {
        home(FakeDataGraph(), {})
        val first = compose.onNodeWithText(FakeData.bucket.name).assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        first.performTouchInput { swipeLeft() }
        compose.mainClock.advanceTimeBy(80)
        // The old space's trailing button and the new space's leading name should meet in-frame.
        val incoming = compose.onNodeWithText(FakeData.blogBucket.name).assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val buttons = compose.onAllNodesWithContentDescription("上传或新建").fetchSemanticsNodes()
        assertTrue(buttons.any {
            val bounds = it.boundsInRoot
            bounds.width > 0 && bounds.right <= incoming.left
        })
        compose.mainClock.advanceTimeBy(320)
        compose.onNodeWithContentDescription("上传或新建").assertIsDisplayed()
    }

    @Test
    fun foldedHeaderKeepsActionsAndSwipesToTheNextSpace() {
        var search: Location? = null
        val tabs = mutableListOf<Tab>()
        home(FakeDataGraph(), { tabs.add(it) }) { search = it }
        val first = compose.onNodeWithText(FakeData.bucket.name)
        val files = compose.onNodeWithText("全部文件")
        val top = files.fetchSemanticsNode().boundsInRoot.top
        val name = first.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val gap = top - name.bottom
        if (gap > name.height) {
            first.performTouchInput { swipe(center, center - Offset(0f, gap), durationMillis = 360) }
            assertTrue(files.fetchSemanticsNode().boundsInRoot.top < top)
        }
        first.assertIsDisplayed().performTouchInput { swipeLeft() }
        compose.onNodeWithText(FakeData.blogBucket.name).assertIsDisplayed()
        compose.runOnIdle { assertTrue(tabs.isEmpty()) }
        compose.onNodeWithContentDescription("搜索当前空间").performClick()
        compose.runOnIdle { assertEquals(FakeData.blogBucket, search?.bucket) }
        compose.onNodeWithText("常用").performClick().assertIsSelected()
        compose.onNodeWithText("浏览全部文件").performClick()
        files.assertIsSelected()
        compose.onNodeWithContentDescription("上传或新建").performClick()
        compose.onNodeWithText("新建文件夹").assertIsDisplayed()
    }
}
