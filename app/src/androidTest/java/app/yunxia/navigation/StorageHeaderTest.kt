package app.yunxia.navigation

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import app.yunxia.core.data.LocalDataGraph
import app.yunxia.core.data.Location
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

    @Test
    fun foldedHeaderKeepsActionsAndSwipesToTheNextSpace() {
        val graph = FakeDataGraph()
        var search: Location? = null
        compose.setContent {
            YunxiaTheme {
                CompositionLocalProvider(LocalDataGraph provides graph) {
                    BucketsScreen(
                        onOpenLocation = {}, onOpenPreview = { _, _ -> }, onShareLink = { _, _ -> },
                        onUpload = {}, onAddAccount = {}, onManageAccounts = {}, onSearch = { search = it },
                    )
                }
            }
        }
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
        compose.onNodeWithContentDescription("搜索当前空间").performClick()
        compose.runOnIdle { assertEquals(FakeData.blogBucket, search?.bucket) }
        compose.onNodeWithText("常用").performClick().assertIsSelected()
        compose.onNodeWithText("浏览全部文件").performClick()
        files.assertIsSelected()
        compose.onNodeWithContentDescription("上传或新建").performClick()
        compose.onNodeWithText("新建文件夹").assertIsDisplayed()
    }
}
