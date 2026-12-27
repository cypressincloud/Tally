package com.example.budgetapp.miuix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiChatChartParserTest {

    @Test
    fun parse_extractsDonutAndPreservesProse() {
        val raw = """
            本月消费分析如下：
            ```chart
            {
              "type": "donut",
              "title": "本月支出构成",
              "subtitle": "共 3 类",
              "unit": "¥",
              "items": [
                {"label": "餐饮", "value": 850.5},
                {"label": "交通", "value": 210.0}
              ]
            }
            ```
            整体控制在预算范围内。
        """.trimIndent()

        val parsed = AiChatChartParser.parse(raw)
        assertEquals(1, parsed.charts.size)
        val donut = parsed.charts[0] as AiChartSpec.Donut
        assertEquals("本月支出构成", donut.title)
        assertEquals(2, donut.items.size)
        assertEquals(850.5, donut.items[0].value, 0.001)
        assertTrue(parsed.displayText.contains("本月消费分析如下"))
        assertTrue(parsed.displayText.contains("整体控制在预算范围内"))
    }

    @Test
    fun parse_supportsLineBarRankProgress() {
        val raw = """
            ```chart
            {"type":"line","title":"趋势","labels":["1日","2日"],"values":[10,20],"referenceValue":15,"referenceLabel":"日均"}
            ```
            ```chart
            {"type":"bar","title":"对比","labels":["1月","2月"],"series":[{"name":"支出","values":[100,120]}]}
            ```
            ```chart
            {"type":"rank","title":"排行","items":[{"label":"星巴克","value":98,"subLabel":"3次"}]}
            ```
            ```chart
            {"type":"progress","title":"预算","items":[{"label":"餐饮预算","current":600,"target":1000,"status":"normal"}]}
            ```
        """.trimIndent()

        val parsed = AiChatChartParser.parse(raw)
        assertEquals(4, parsed.charts.size)
        assertTrue(parsed.charts[0] is AiChartSpec.Line)
        assertTrue(parsed.charts[1] is AiChartSpec.Bar)
        assertTrue(parsed.charts[2] is AiChartSpec.Rank)
        assertTrue(parsed.charts[3] is AiChartSpec.Progress)
    }

    @Test
    fun parse_silentlySkipsMalformedJsonWithoutCrashing() {
        val raw = "分析完成：\n```chart\n{bad json!!!\n```\n请查收。"
        val parsed = AiChatChartParser.parse(raw)
        assertTrue(parsed.charts.isEmpty())
        assertTrue(parsed.displayText.contains("分析完成"))
    }

    @Test
    fun stripChartBlocks_removesFencedChartsCleanly() {
        val raw = "结论如下\n```chart\n{\"type\":\"rank\",\"title\":\"T\",\"items\":[{\"label\":\"A\",\"value\":1}]}\n```\n结束"
        val stripped = AiChatChartParser.stripChartBlocks(raw)
        assertTrue(stripped.contains("结论如下"))
        assertTrue(stripped.contains("结束"))
        assertTrue(!stripped.contains("```chart"))
    }
}
