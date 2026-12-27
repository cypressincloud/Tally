package com.example.budgetapp.miuix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MiuixMarkdownParserTest {

    @Test
    fun parseBlocks_handlesHeadingsListsQuotesCodeAndRules() {
        val md = """
            ### 本月支出概览
            总支出 **¥3,250.00**，环比下降 12%。

            - 餐饮：¥1,200
              - 外卖：¥420
            - 交通：¥300

            1. 控制夜宵频次
            2. 启用预算提醒

            > 建议下月餐饮预算控制在 ¥1,000 以内。

            ---

            ```txt
            餐饮 37% | 交通 9%
            ```
        """.trimIndent()

        val blocks = MiuixMarkdownParser.parseBlocks(md)
        assertTrue(blocks[0] is MarkdownBlock.Heading)
        assertEquals(3, (blocks[0] as MarkdownBlock.Heading).level)
        assertEquals("本月支出概览", (blocks[0] as MarkdownBlock.Heading).text)

        assertTrue(blocks[1] is MarkdownBlock.Paragraph)
        assertTrue(blocks[2] is MarkdownBlock.BulletItem)
        assertEquals(0, (blocks[2] as MarkdownBlock.BulletItem).indentLevel)
        assertTrue(blocks[3] is MarkdownBlock.BulletItem)
        assertEquals(1, (blocks[3] as MarkdownBlock.BulletItem).indentLevel)
        assertTrue(blocks[4] is MarkdownBlock.BulletItem)

        assertTrue(blocks[5] is MarkdownBlock.OrderedItem)
        assertEquals("1", (blocks[5] as MarkdownBlock.OrderedItem).number)
        assertTrue(blocks[6] is MarkdownBlock.OrderedItem)
        assertEquals("2", (blocks[6] as MarkdownBlock.OrderedItem).number)

        assertTrue(blocks[7] is MarkdownBlock.Quote)
        assertEquals("建议下月餐饮预算控制在 ¥1,000 以内。", (blocks[7] as MarkdownBlock.Quote).text)

        assertTrue(blocks[8] is MarkdownBlock.HorizontalRule)

        assertTrue(blocks[9] is MarkdownBlock.CodeBlock)
        val code = blocks[9] as MarkdownBlock.CodeBlock
        assertEquals("txt", code.language)
        assertEquals("餐饮 37% | 交通 9%", code.code)
    }

    @Test
    fun parseBlocks_handlesMarkdownTableWithAlignments() {
        val md = """
            | 分类 | 笔数 | 金额 |
            | :--- | :---: | ---: |
            | 餐饮 | 18 | **¥1,200** |
            | 交通 | 6 | ¥300 |
        """.trimIndent()

        val blocks = MiuixMarkdownParser.parseBlocks(md)
        assertEquals(1, blocks.size)
        val table = blocks[0] as MarkdownBlock.Table
        assertEquals(listOf("分类", "笔数", "金额"), table.headers)
        assertEquals(listOf(TableAlign.LEFT, TableAlign.CENTER, TableAlign.RIGHT), table.alignments)
        assertEquals(2, table.rows.size)
        assertEquals(listOf("餐饮", "18", "**¥1,200**"), table.rows[0])
    }

    @Test
    fun parseInline_handlesBoldItalicCodeStrikeAndLinks() {
        val tokens = MiuixMarkdownParser.parseInline(
            "本月 **餐饮** 共 `18` 笔，*日均* ~~¥80~~ ***¥40***，详见 [报告](https://example.com)。"
        )
        assertTrue(tokens.contains(MarkdownInlineToken.Bold("餐饮")))
        assertTrue(tokens.contains(MarkdownInlineToken.InlineCode("18")))
        assertTrue(tokens.contains(MarkdownInlineToken.Italic("日均")))
        assertTrue(tokens.contains(MarkdownInlineToken.Strikethrough("¥80")))
        assertTrue(tokens.contains(MarkdownInlineToken.BoldItalic("¥40")))
        assertTrue(tokens.contains(MarkdownInlineToken.Link("报告", "https://example.com")))
    }

    @Test
    fun parseInline_streamingUnclosedMarkersDoNotCrashOrDropText() {
        val tokens = MiuixMarkdownParser.parseInline("正在分析 **本月支出 2 * 3 = 6 和 `未闭合")
        val combined = tokens.joinToString("") {
            when (it) {
                is MarkdownInlineToken.Plain -> it.text
                is MarkdownInlineToken.Bold -> it.text
                is MarkdownInlineToken.Italic -> it.text
                is MarkdownInlineToken.BoldItalic -> it.text
                is MarkdownInlineToken.Strikethrough -> it.text
                is MarkdownInlineToken.InlineCode -> it.code
                is MarkdownInlineToken.Link -> it.label
            }
        }
        assertEquals("正在分析 **本月支出 2 * 3 = 6 和 `未闭合", combined)
    }
}
