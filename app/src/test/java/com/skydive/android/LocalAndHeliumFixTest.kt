package com.skydive.android

import com.skydive.android.llm.GeminiClient
import com.skydive.android.local.LocalModelCatalog
import com.skydive.android.local.formatBytes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalAndHeliumFixTest {

    @Test
    fun catalogHasPublicHttpsLiteRtModelsIncludingGemma4E4BFor12GbRam() {
        val e4b = LocalModelCatalog.byId("gemma4_e4b")!!
        assertTrue(e4b.downloadUrl.startsWith("https://huggingface.co/litert-community/"))
        assertTrue(e4b.fileName.endsWith(".litertlm"))
        assertTrue(e4b.supportsVision)
        assertTrue(e4b.badge.contains("12 GB"))

        val e2b = LocalModelCatalog.byId("gemma4_e2b")!!
        assertTrue(e2b.supportsVision)

        val qwen = LocalModelCatalog.byId("qwen3_06b")!!
        assertFalse(qwen.supportsVision)
        assertTrue(qwen.expectedSizeBytes < 700_000_000L)
    }

    @Test
    fun formatsModelSizesReadably() {
        assertEquals("0 MB", formatBytes(0L))
        assertEquals("585 MB", formatBytes(613_722_264L))
        assertEquals("3.25 GB", formatBytes(3_486_040_064L))
    }

    @Test
    fun geminiHeliumUsesMinimalThinkingLevelNotLegacyThinkingBudget() {
        val payload = GeminiClient.buildPayload(
            model = "gemini-helium",
            systemPrompt = "sys",
            userPrompt = "what is the time now",
            screenshotBase64 = null
        )
        val genConfig = payload.getJSONObject("generationConfig")
        assertEquals(1024, genConfig.getInt("maxOutputTokens"))
        val thinking = genConfig.getJSONObject("thinkingConfig")
        assertEquals("minimal", thinking.getString("thinkingLevel"))
        assertFalse(thinking.has("thinkingBudget"))
    }
}
