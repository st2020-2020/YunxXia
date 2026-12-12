package app.yunxia.feature.preview.xlsx

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal fun testWorkbook(
    file: File,
    sheet: String = """<row r="1"><c r="A1"><v>42</v></c></row>""",
    prefix: String = "",
    after: String = "",
    shared: String = "<sst/>",
    styles: String = "<styleSheet/>",
    path: String = "worksheets/sheet7.xml",
    epoch: Boolean = false,
    declaration: String = "",
): File {
    ZipOutputStream(file.outputStream()).use { zip ->
        fun part(name: String, xml: String) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(xml.toByteArray())
            zip.closeEntry()
        }
        part("xl/workbook.xml", """
            <workbook xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
             <workbookPr date1904="$epoch"/>
             <bookViews><workbookView activeTab="2"/></bookViews>
             <sheets><sheet name="隐藏" r:id="b" state="hidden"/><sheet name="首张" r:id="a"/>
              <sheet name="第二张" r:id="c"/><sheet name="不可见" r:id="b" state="veryHidden"/>
              <sheet name="远程" r:id="d"/></sheets>
            </workbook>
        """.trimIndent())
        part("xl/_rels/workbook.xml.rels", """
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
             <Relationship Id="a" Target="$path" Type="r/worksheet"/>
             <Relationship Id="b" Target="worksheets/hidden.xml" Type="r/worksheet"/>
             <Relationship Id="c" Target="/xl/worksheets/empty.xml" Type="r/worksheet"/>
             <Relationship Id="d" TargetMode="External" Target="https://example.invalid/a" Type="r/worksheet"/>
            </Relationships>
        """.trimIndent())
        part("xl/worksheets/sheet7.xml", "$declaration<worksheet>$prefix<sheetData>$sheet</sheetData>$after</worksheet>")
        part("xl/worksheets/empty.xml", "<worksheet><sheetData/></worksheet>")
        part("xl/sharedStrings.xml", shared)
        part("xl/styles.xml", styles)
    }
    return file
}

class WorkbookTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun usesRelationshipsAndOnlyLoadsRequestedVisibleSheet() = runBlocking {
        val book = Workbook.open(testWorkbook(temp.newFile()))
        assertEquals(listOf("首张", "第二张"), book.sheets.map { it.title })
        assertEquals(1, book.active)
        assertTrue(book.readSheet(1).cells.isEmpty())
        assertEquals("42", book.readSheet(0).cells[Address(0, 0)]?.text)
    }

    @Test fun textRunsEntitiesPhoneticsBooleansErrorsAndFormulaCache() = runBlocking {
        val file = testWorkbook(
            temp.newFile(),
            shared = """<sst><si><r><t>云</t></r><rPh><t>yun</t></rPh><r><t>匣&amp;书</t></r></si></sst>""",
            sheet = """<row r="3">
                <c r="B3" t="s"><v>0</v></c>
                <c t="inlineStr"><is><r><t> 甲 </t></r><r><t>乙_x000A_丙</t></r></is></c>
                <c t="b"><v>1</v></c><c t="e"><v>#N/A</v></c>
                <c><f>SUM(A1:A2)</f><v>3</v></c><c><f>NOW()</f><v/></c>
                <c t="str"><f>"Hi"</f><v>Hi</v></c><c><f t="shared" si="0"/><v>0</v></c>
                </row>""",
        )
        val sheet = Workbook.open(file).readSheet(0)
        assertEquals(listOf("云匣&书", " 甲 乙\n丙", "TRUE", "#N/A", "3", "=NOW()", "Hi", "0"), sheet.cells.values.map { it.text })
        assertEquals("SUM(A1:A2)", sheet.cells[Address(2, 5)]?.formula)
        assertFalse(sheet.cells.getValue(Address(2, 6)).hasResult)
    }

    @Test fun distinguishesAnEmptyFormulaResultFromAnAbsentCache() = runBlocking {
        val sheet = Workbook.open(testWorkbook(temp.newFile(), """
            <row><c t="str"><f>IF(A3,"a","")</f><v/></c>
            <c t="str"><f>LOWER(A3)</f></c><c><f t="shared" si="1"/></c></row>
        """.trimIndent())).readSheet(0)
        val (blank, missing, shared) = sheet.cells.values.toList()
        assertTrue(blank.hasResult)
        assertEquals("", blank.text)
        assertFalse(missing.hasResult)
        assertEquals("=LOWER(A3)", missing.text)
        assertFalse(shared.hasResult)
        assertEquals("未保存结果", shared.text)
    }

    @Test fun limitsActualCellsAndExpandedXmlInsteadOfTrustingZipSize() = runBlocking {
        val rows = buildString {
            repeat(CELL_LIMIT / 100 + 1) {
                append("<row>")
                repeat(100) { append("<c><v>7</v></c>") }
                append("</row>")
            }
        }
        val sheet = Workbook.open(testWorkbook(temp.newFile(), sheet = rows)).readSheet(0)
        assertEquals(CELL_LIMIT, sheet.cells.size)
        assertEquals(100, sheet.columns.count)
        assertTrue(sheet.partial)
        val oversize = testWorkbook(temp.newFile(), styles = "<styleSheet>" + " ".repeat(4 * 1024 * 1024) + "</styleSheet>")
        assertTrue(oversize.length() < 10_000)
        assertThrows(WorkbookProblem::class.java) { runBlocking { Workbook.open(oversize) } }
        Unit
    }

    @Test fun supportsDatesCustomStylesMergedRangesAndHiddenAxes() = runBlocking {
        val file = testWorkbook(
            temp.newFile(),
            sheet = """<row r="1"><c r="A1" s="1"><v>0</v></c><c r="E1"><v>22</v></c></row>
                <row r="2" hidden="1"><c r="A2"><v>7</v></c></row>
                <row r="4"><c r="F4" s="2"><v>25.875</v></c></row>""",
            prefix = """<dimension ref="A1:XFD1048576"/><sheetViews><sheetView><pane xSplit="1" ySplit="2" state="frozen"/></sheetView></sheetViews><cols><col min="5" max="5" hidden="1"/></cols>""",
            after = """<mergeCells><mergeCell ref="A1:D1"/></mergeCells>""",
            styles = """<styleSheet><numFmts><numFmt numFmtId="164" formatCode="&quot;¥&quot;#,##0.00"/></numFmts>
                <fonts><font/><font><b/><sz val="14"/></font></fonts>
                <fills><fill/><fill><patternFill><fgColor rgb="FFEEEEEE"/></patternFill></fill></fills>
                <cellXfs><xf/><xf numFmtId="14" fontId="1" fillId="1"><alignment horizontal="center"/></xf>
                <xf numFmtId="164"/></cellXfs></styleSheet>""", epoch = true,
        )
        val sheet = Workbook.open(file).readSheet(0)
        assertEquals(2, sheet.frozenRows)
        assertEquals(1, sheet.frozenColumns)
        assertEquals(4, sheet.rows.count)
        assertEquals(6, sheet.columns.count)
        assertEquals(2, sheet.cells.size)
        val first = sheet.cells.getValue(sheet.anchor(Address(0, 2)))
        assertEquals("1904-01-01", first.text)
        assertTrue(first.style.bold)
        assertEquals(Align.Center, first.style.align)
        assertEquals(0xffeeeeee.toInt(), first.style.fill)
        assertEquals("\"¥\"#,##0.00", sheet.cells.getValue(Address(3, 5)).style.format)
        assertEquals("¥25.88", sheet.cells.getValue(Address(3, 5)).text)
        assertEquals(5, sheet.columns.indexAt(sheet.columns[4]))
        assertEquals(2, sheet.rows.indexAt(sheet.rows[1]))
    }

    @Test fun handlesExcelCalendarAndPercentagesWithoutChangingTextIds() {
        val format = ValueFormatter(false)
        assertEquals("1900-02-28", format.number("59", "yyyy/mm/dd"))
        assertEquals("1900-02-29", format.number("60", "m/d/yy"))
        assertEquals("1900-03-01 12:00", format.number("61.5", "m/d/yy h:mm"))
        assertEquals("36:00:00", format.number("1.5", "[h]:mm:ss"))
        assertEquals("2026-11-01", format.isoDate("2026-11-01T00:00:00.000Z", "yyyy-mm-dd"))
        assertEquals("2026-11-01 17:05", format.isoDate("2026-11-01T17:05:08+08:00", "yyyy-mm-dd hh:mm"))
        assertEquals("14:30:11", format.isoDate("2026-01-01T14:30:11", "hh:mm:ss"))
        assertEquals("33.3%", format.number("0.333333", "0.0%"))
        assertEquals("-1,234.50", format.number("-1234.5", "#,##0.00;[Red](#,##0.00)"))
        assertEquals("000043", format.number("43", "000000"))
        assertEquals("1E+999999", format.number("1E+999999", "0.0"))
        assertEquals("1.2345", format.number("1.2345", "0.0#0"))
    }

    @Test fun boundsAddressesAndKeepsSparseColumns() {
        listOf(0, 25, 26, 27, 701, 702, 16_383).forEach {
            assertEquals(Address(7, it), Address.parse(columnName(it) + "8"))
        }
        assertEquals("XFD1048576", Address(1_048_575, 16_383).label)
        listOf("XFE1", "A0", "AA-2", "7B", "B1048577", "K", "A+1").forEach { assertNull(Address.parse(it)) }
    }

    @Test fun noExternalPackagesEntitiesOrEncryptedFiles() {
        for (path in listOf("../outside.xml", "/xl/../evil.xml", "https://example.invalid", "file:///etc/invalid")) {
            assertThrows(WorkbookProblem::class.java) { runBlocking { Workbook.open(testWorkbook(temp.newFile(), path = path)) } }
        }
        val doc = testWorkbook(temp.newFile(), declaration = """<!DOCTYPE worksheet [<!ENTITY sample "x">]>""")
        assertThrows(Exception::class.java) { runBlocking { Workbook.open(doc).readSheet(0) } }
        val encrypted = temp.newFile().apply { writeBytes(byteArrayOf(0xd0.toByte(), 0xcf.toByte())) }
        assertThrows(WorkbookProblem::class.java) { runBlocking { Workbook.open(encrypted) } }
    }

    @Test fun rejectsInvalidStringIndexAndOverlappingMerges() {
        val files = listOf(
            testWorkbook(temp.newFile(), """<row><c t="s"><v>110</v></c></row>"""),
            testWorkbook(temp.newFile(), after = """<mergeCells><mergeCell ref="A1:B1"/><mergeCell ref="B1:D1"/></mergeCells>"""),
            testWorkbook(temp.newFile(), """<row><c t="str"><v>${"a".repeat(70_000)}</v></c></row>"""),
        )
        files.forEach { file ->
            assertThrows(WorkbookProblem::class.java) { runBlocking { Workbook.open(file).readSheet(0) } }
        }
    }
}
