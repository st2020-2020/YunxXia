package app.yunxia.feature.preview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownAndFormattersTest {

    @Test fun parsesHeadingsParagraphsCodeQuotesListsAndTables() {
        val md = """
            # 标题一
            
            普通段落包含 **加粗**、*斜体*、`inline()` 和 [链接](https://example.com)。
            
            > 引用第一行
            > 引用第二行
            
            - [x] 已完成任务
            - [ ] 待办任务
              - 缩进子项
            1. 有序一项
            
            | 名称 | 大小 |
            | --- | --- |
            | 报告.pdf | 1.2 MB |
            
            ```kotlin
            val x = 42
            ```
            
            ![架构图](./img/arch.png)
            
            ---
        """.trimIndent()

        val blocks = MarkdownParser.parse(md)
        assertTrue(blocks[0] is MdBlock.Heading && (blocks[0] as MdBlock.Heading).level == 1)
        val para = blocks[1] as MdBlock.Paragraph
        assertTrue(para.inlines.any { it == MdInline.Bold("加粗") })
        assertTrue(para.inlines.any { it == MdInline.Italic("斜体") })
        assertTrue(para.inlines.any { it == MdInline.Code("inline()") })
        assertTrue(para.inlines.any { it == MdInline.Link("链接", "https://example.com") })

        val quote = blocks[2] as MdBlock.Quote
        assertEquals(2, quote.lines.size)

        val taskDone = blocks[3] as MdBlock.ListItem
        assertEquals(true, taskDone.checked)
        val taskTodo = blocks[4] as MdBlock.ListItem
        assertEquals(false, taskTodo.checked)
        val nested = blocks[5] as MdBlock.ListItem
        assertEquals(1, nested.indent)
        val ordered = blocks[6] as MdBlock.ListItem
        assertTrue(ordered.ordered)
        assertEquals(1, ordered.number)

        val table = blocks[7] as MdBlock.Table
        assertEquals(2, table.headers.size)
        assertEquals(1, table.rows.size)

        val code = blocks[8] as MdBlock.CodeBlock
        assertEquals("kotlin", code.language)
        assertEquals("val x = 42", code.code)

        val img = blocks[9] as MdBlock.Image
        assertEquals("架构图", img.alt)
        assertEquals("./img/arch.png", img.url)

        assertEquals(MdBlock.Divider, blocks[10])
    }

    @Test fun prettyPrintsValidCompactJson() {
        val compact = """{"name":"云匣","items":[1,2,{"ok":true}],"empty":{}}"""
        val pretty = prettyPrintJson(compact)
        assertNotNull(pretty)
        assertTrue(pretty!!.contains("  \"name\": \"云匣\""))
        assertTrue(pretty.contains("\"empty\": {}"))
        assertNull(prettyPrintJson("not json at all"))
        assertNull(prettyPrintJson("{\"unterminated\": 1"))
    }

    @Test fun parsesCsvWithQuotedCommasAndTsv() {
        val csv = "\uFEFF姓名,备注,金额\n\"张,三\",\"他说\"\"你好\"\"\",120.5\n李四,正常,88"
        val parsed = parseCsv(csv)
        assertNotNull(parsed)
        assertEquals(listOf("姓名", "备注", "金额"), parsed!!.headers)
        assertEquals(2, parsed.rows.size)
        assertEquals(listOf("张,三", "他说\"你好\"", "120.5"), parsed.rows[0])

        val tsv = parseCsv("a\tb\n1\t2", delimiter = '\t')
        assertEquals(listOf("1", "2"), tsv!!.rows[0])
    }

    @Test fun resolvesRelativeMarkdownImageKeys() {
        assertEquals("docs/img/a.png", resolveRelativeKey("docs/readme.md", "./img/a.png"))
        assertEquals("img/a.png", resolveRelativeKey("docs/sub/readme.md", "../../img/a.png"))
        assertEquals("assets/logo.png", resolveRelativeKey("docs/readme.md", "/assets/logo.png"))
        assertNull(resolveRelativeKey("docs/readme.md", "https://example.com/a.png"))
        assertNull(resolveRelativeKey("docs/readme.md", "data:image/png;base64,abc"))
    }

    @Test fun classifiesTextKinds() {
        assertEquals(TextKind.Markdown, textKindOf("README.md"))
        assertEquals(TextKind.Markdown, textKindOf("notes.MARKDOWN"))
        assertEquals(TextKind.Json, textKindOf("config.json"))
        assertEquals(TextKind.Csv, textKindOf("report.csv"))
        assertEquals(TextKind.Csv, textKindOf("data.tsv"))
        assertEquals(TextKind.Code, textKindOf("Main.kt"))
        assertEquals(TextKind.Plain, textKindOf("server.log"))
    }
}
