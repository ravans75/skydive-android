package com.skydive.android.llm

import com.skydive.android.data.GoogleAuthMode
import com.skydive.android.data.LlmProvider
import com.skydive.android.data.SkydiveSettings

object LlmFactory {
    fun create(
        settings: SkydiveSettings,
        googleTokenProvider: (suspend () -> String?)? = null
    ): LlmClient {
        val useOAuth = settings.googleAuthMode == GoogleAuthMode.OAUTH_GOOGLE &&
            settings.googleSession.isSignedIn
        val bearerProvider: (suspend () -> String?)? = if (useOAuth) googleTokenProvider else null

        return when (settings.provider) {
            LlmProvider.ANTIGRAVITY_CLOUD -> AntigravityCloudClient(
                agentId = settings.antigravityAgentId.ifBlank { LlmProvider.ANTIGRAVITY_CLOUD.defaultModel },
                underlyingModel = settings.antigravityUnderlyingModel.ifBlank { "gemini-4-hydrogen" },
                apiKey = settings.geminiApiKey,
                bearerTokenProvider = bearerProvider
            )
            LlmProvider.ANTIGRAVITY_BRIDGE -> AntigravityBridgeClient(
                baseUrl = settings.bridgeBaseUrl.ifBlank { LlmProvider.ANTIGRAVITY_BRIDGE.defaultBaseUrl },
                pairingToken = settings.bridgePairingToken
            )
            LlmProvider.GEMINI -> GeminiClient(
                apiKey = settings.geminiApiKey,
                model = settings.geminiModel.ifBlank { LlmProvider.GEMINI.defaultModel },
                bearerTokenProvider = bearerProvider
            )
            LlmProvider.OPENAI -> OpenAiCompatibleClient(
                providerName = LlmProvider.OPENAI.displayName,
                baseUrl = LlmProvider.OPENAI.defaultBaseUrl,
                apiKey = settings.openAiApiKey,
                model = settings.openAiModel.ifBlank { LlmProvider.OPENAI.defaultModel },
                requireApiKey = true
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
