package com.example.budgetapp.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class AiConfigAndUrlTest {

    @Test
    fun sanitizeSingleLine_stripsNewlinesAndTrims() {
        assertEquals("gemini-2.5-flash-lite", AiConfig.sanitizeSingleLine("  gemini-2.5-flash-lite\n"))
        assertEquals("gemini-2.5-flash-liteextra", AiConfig.sanitizeSingleLine("gemini-2.5-flash-lite\r\nextra"))
        assertEquals("", AiConfig.sanitizeSingleLine(null))
        assertEquals("", AiConfig.sanitizeSingleLine("\r\n   \n"))
    }

    @Test
    fun resolveUrlWithBase_handlesOpenAiGeminiZhipuArkAndTrailingSlashes() {
        // 标准 OpenAI / DeepSeek
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            AiAccountingClient.resolveUrlWithBase("https://api.openai.com", "/chat/completions")
        )
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            AiAccountingClient.resolveUrlWithBase("https://api.openai.com/v1", "/chat/completions")
        )
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            AiAccountingClient.resolveUrlWithBase("https://api.openai.com/v1/", "/chat/completions")
        )

        // Gemini OpenAI 兼容端点（不额外插 /v1）
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
            AiAccountingClient.resolveUrlWithBase(
                "https://generativelanguage.googleapis.com/v1beta/openai",
                "/chat/completions"
            )
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
            AiAccountingClient.resolveUrlWithBase(
                "https://generativelanguage.googleapis.com/v1beta/openai/",
                "/chat/completions"
            )
        )

        // 智谱 v4 / 火山豆包 v3 / 通义千问 compatible-mode/v1
        assertEquals(
            "https://open.bigmodel.cn/api/paas/v4/chat/completions",
            AiAccountingClient.resolveUrlWithBase(
                "https://open.bigmodel.cn/api/paas/v4",
                "/chat/completions"
            )
        )
        assertEquals(
            "https://ark.cn-beijing.volces.com/api/v3/chat/completions",
            AiAccountingClient.resolveUrlWithBase(
                "https://ark.cn-beijing.volces.com/api/v3",
                "/chat/completions"
            )
        )
        assertEquals(
            "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions",
            AiAccountingClient.resolveUrlWithBase(
                "https://dashscope.aliyuncs.com/compatible-mode/v1/",
                "/chat/completions"
            )
        )

        // 手写完整端点 & 音频端点切换
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/openai/audio/transcriptions",
            AiAccountingClient.resolveUrlWithBase(
                "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
                "/audio/transcriptions"
            )
        )

        // 普通自定义反代前缀仍补 /v1
        assertEquals(
            "https://proxy.example.com/my-api/v1/chat/completions",
            AiAccountingClient.resolveUrlWithBase(
                "https://proxy.example.com/my-api",
                "/chat/completions"
            )
        )
    }
}
