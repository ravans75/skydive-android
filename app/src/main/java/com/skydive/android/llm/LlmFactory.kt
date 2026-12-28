package com.skydive.android.llm

import com.skydive.android.data.LlmProvider
import com.skydive.android.data.SkydiveSettings

object LlmFactory {
    fun create(settings: SkydiveSettings): LlmClient {
        return when (settings.provider) {
            LlmProvider.OPENAI -> OpenAiCompatibleClient(
                providerName = LlmProvider.OPENAI.displayName,
                baseUrl = LlmProvider.OPENAI.defaultBaseUrl,
                apiKey = settings.openAiApiKey,
                model = settings.openAiModel.ifBlank { LlmProvider.OPENAI.defaultModel },
                requireApiKey = true
            )
            LlmProvider.GEMINI -> GeminiClient(
                apiKey = settings.geminiApiKey,
                model = settings.geminiModel.ifBlank { LlmProvider.GEMINI.defaultModel }
            )
            LlmProvider.CUSTOM -> OpenAiCompatibleClient(
                providerName = "Custom Endpoint",
                baseUrl = settings.customBaseUrl.ifBlank { LlmProvider.CUSTOM.defaultBaseUrl },
                apiKey = settings.customApiKey,
                model = settings.customModel.ifBlank { LlmProvider.CUSTOM.defaultModel },
                requireApiKey = false
            )
        }
    }
}
