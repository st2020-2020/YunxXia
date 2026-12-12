package app.yunxia.preview

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.test.platform.app.InstrumentationRegistry
import app.yunxia.core.data.FilePage
import app.yunxia.core.data.LocalDataGraph
import app.yunxia.core.data.fake.FakeData
import app.yunxia.core.data.fake.FakeDataGraph
import app.yunxia.core.data.fake.FakeObjectRepository
import app.yunxia.core.designsystem.theme.YunxiaTheme
import app.yunxia.feature.preview.PreviewScreen
import org.junit.After
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Run the real Android ZIP/XML reader and file route with an isolated, versioned preview cache. */
class SpreadsheetPreviewTest {
    @get:Rule val compose = createComposeRule()
    private val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
    private val file = FakeData.file("月报.XLSX", 0)
    private val path = listOf(FakeData.account.id, file.bucket.name, file.bucket.region, file.key, file.eTag.orEmpty())
        .joinToString("\u0000").toByteArray()
    private val hash = MessageDigest.getInstance("SHA-256").digest(path).toHexString()
    private val target = File(cache, "preview-open/$hash/document.xlsx")

    @After fun tearDown() {
        target.delete()
        target.parentFile?.delete()
    }

    private fun launch() {
        target.parentFile?.mkdirs()
        ZipOutputStream(target.outputStream()).use { zip ->
            fun put(name: String, xml: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(xml.toByteArray())
                zip.closeEntry()
            }
            put("xl/workbook.xml", """<workbook xmlns:r="urn:rels"><sheets>
                <sheet name="概览" r:id="s2"/><sheet name="备注" r:id="s1"/>
                </sheets></workbook>""")
            put("xl/_rels/workbook.xml.rels", """<Relationships>
                <Relationship Type="r/worksheet" Id="s2" Target="worksheets/sheet2.xml"/>
                <Relationship Type="r/worksheet" Id="s1" Target="/xl/worksheets/sheet1.xml"/>
                </Relationships>""")
            put("xl/worksheets/sheet1.xml", "<worksheet><sheetData/></worksheet>")
            put("xl/worksheets/sheet2.xml", """<worksheet><sheetData>
                <row r="1"><c r="A1" t="inlineStr"><is><t>汇总</t></is></c></row>
                <row r="71"><c r="H71"><f>20+23</f><v>43</v></c></row>
                </sheetData></worksheet>""")
        }
        val graph = FakeDataGraph(objects = FakeObjectRepository(FilePage(listOf(file.copy(size = target.length())), null)))
        compose.setContent {
            CompositionLocalProvider(LocalDataGraph provides graph) {
                YunxiaTheme { PreviewScreen(file.bucket, file.key, {}, { _, _ -> }) }
            }
        }
        waitText("100%")
    }

    private fun waitText(label: String) {
        compose.waitUntil(timeoutMillis = 8_000) {
            compose.onNodeWithText(label).isDisplayed()
        }
    }

    private fun selectTab(name: String) {
        if (!compose.onNodeWithText(name).isDisplayed()) {
            compose.onNodeWithContentDescription("工作表列表").performClick()
            waitText(name)
        }
        compose.onNodeWithText(name).performClick()
    }

    @Test fun pinchGridAndRestoreOriginalScale() {
        launch()
        compose.onRoot().performTouchInput {
            val start = Offset(width * .13f, 0f)
            val end = Offset(width * .34f, 0f)
            pinch(start0 = center - start, end0 = center - end, start1 = center + start, end1 = center + end, durationMillis = 430)
        }
        compose.waitUntil(timeoutMillis = 3_000) { !compose.onNodeWithText("100%").isDisplayed() }
        val zoom = compose.onNodeWithText("%", substring = true)
        zoom.assertIsDisplayed().performClick()
        compose.onNodeWithText("100%").performClick()
        waitText("100%")
    }

    @Test fun switchEmptyTabAndReturnToZoomedGrid() {
        launch()
        compose.onNodeWithText("100%").performClick()
        compose.onNodeWithText("150%").performClick()
        waitText("150%")
        selectTab("备注")
        waitText("这张工作表没有内容")
        selectTab("概览")
        waitText("150%")
    }

    @Test fun findOffscreenCellAndReadCachedResultAndFormula() {
        launch()
        compose.onNodeWithContentDescription("查找单元格").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("H71")
        waitText("43")
        compose.onNodeWithText("43").performClick()
        waitText("43")
        compose.onNodeWithContentDescription("查看完整内容").performClick()
        waitText("文件保存的计算结果")
        compose.onNodeWithText("=20+23").assertIsDisplayed()
    }
}
