package app.yunxia.feature.preview

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.ReadingProgress
import app.yunxia.core.data.UiError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingLogicTest {
    @Test fun changedDocumentNeedsTwoDifferentNonblankVersions() {
        assertTrue(ReadingProgress(eTag = "before").hasChanged("after"))
        assertFalse(ReadingProgress(eTag = "\"before\"").hasChanged("before"))
        assertFalse(ReadingProgress(eTag = "before").hasChanged(null))
        assertFalse(ReadingProgress(eTag = "").hasChanged("after"))
        assertFalse(null.hasChanged("after"))
    }

    @Test fun chapterNamesIgnoreFencedTextButKeepLinksAndFormatting() {
        val blocks = MarkdownParser.parse(
            "# **标题**\n\n正文\n\n~~~\n## 代码\n~~~\n\n### [说明](url) 与 `示例`\n\n## **标题**",
        )
        assertEquals(
            listOf(Section("标题", 1, 0), Section("说明 与 示例", 3, 3), Section("标题", 2, 4)),
            blocks.sections(),
        )
    }

    @Test fun blockPositionsMapAcrossSourceBlankLinesAndChunkedParagraphs() {
        val text = "# 文档\n\n" + "文".repeat(MAX_LINE_CHARS + 1) + "\n\n>\n\n## 章节\n正文"
        val lines = mutableListOf<Int>()
        val blocks = MarkdownParser.parse(text, lines)
        assertEquals(listOf(0, 2, 7, 8), lines)
        val rawLines = chunkLines(text)
        val reading = TextPositions(blocks.size, lines, rawLines.size)
        val source = TextPositions(rawLines.size)
        val chapter = reading.fraction(2)
        assertEquals("## 章节", rawLines[source.anchor(chapter).index])
        assertEquals(2, reading.anchor(source.fraction(7)).index)
        val offset = reading.anchor(reading.fraction(1, .68f))
        assertEquals(1, offset.index)
        assertEquals(.68f, offset.withinItem, .0001f)
    }

    @Test fun singleLineAndLongDocumentsPreservePositionAfterReflow() {
        for (count in listOf(1, 11, 1500, 500_000)) {
            val positions = TextPositions(count)
            for (fraction in listOf(0f, .013f, .47f, .999f, 1f)) {
                val anchor = positions.anchor(fraction)
                assertTrue(anchor.index in 0 until count)
                assertEquals(fraction, positions.fraction(anchor.index, anchor.withinItem), .0001f)
            }
        }
    }

    @Test fun invalidPositionsAndShorterNewVersionsAreClamped() {
        assertEquals(TextAnchor(0, 0f), TextPositions(0).anchor(.5f))
        assertEquals(TextAnchor(0, 0f), TextPositions(10).anchor(Float.NaN))
        assertEquals(TextAnchor(9, 1f), TextPositions(10).anchor(1.5f))
        assertEquals(1, (-4).safePage(100))
        assertEquals(1, 3.safePage(0))
        assertEquals(7, 31.safePage(7))
    }

    @Test fun onlyConfirmedMissingErrorsAllowRemoval() {
        ErrorKind.entries.forEach { kind ->
            assertEquals(kind == ErrorKind.NotFound, UiError(kind, "失败", "文件不可用").mayRemoveFavorite())
        }
    }

    @Test fun zoomedDocumentKeepsEdgesReachableAndPassesExcessDragToList() {
        val zoom = ZoomState().apply { size = IntSize(360, 600) }
        val center = Offset(180f, 300f)
        assertEquals(0f, zoom.transform(2f, center, Offset.Zero), 0f)
        assertEquals(0f, zoom.transform(1f, center, Offset(0f, 100f)), 0f)
        assertEquals(50f, zoom.transform(1f, center, Offset(0f, 250f)), 0f)
        assertEquals(300f, zoom.offsetY, 0f)
        assertEquals(-25f, zoom.transform(1f, center, Offset(0f, -625f)), 0f)
        assertEquals(-300f, zoom.offsetY, 0f)
    }
}
