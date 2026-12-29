package com.skydive.android.llm

import com.skydive.android.data.GoogleAuthMode
import com.skydive.android.data.LlmProvider
import com.skydive.android.data.SkydiveSettings
import com.skydive.android.local.LocalBackendPreference
import com.skydive.android.local.LocalLiteRtClient
import com.skydive.android.local.LocalLiteRtRuntime
import com.skydive.android.local.LocalModelCatalog
import com.skydive.android.local.LocalModelManager

object LlmFactory {
    fun create(
        settings: SkydiveSettings,
        localRuntime: LocalLiteRtRuntime? = null,
        localModelManager: LocalModelManager? = null,
        googleTokenProvider: (suspend () -> String?)? = null
    ): LlmClient {
        val useOAuth = settings.googleAuthMode == GoogleAuthMode.OAUTH_GOOGLE &&
            settings.googleSession.isSignedIn
        val bearerProvider: (suspend () -> String?)? = if (useOAuth) googleTokenProvider else null

        return when (settings.provider) {
            LlmProvider.LOCAL_LITERT -> {
                val rt = localRuntime ?: throw LlmException("Local LiteRT-LM runtime unavailable.")
                val mgr = localModelManager ?: throw LlmException("Local model manager unavailable.")
                val path = mgr.resolveModelPath(settings.localModelId, settings.localCustomModelPath)
                    ?: throw LlmException("No local model downloaded yet. Download Gemma 4 E4B/E2B or Qwen 3 0.6B in the Brain tab.")
                val spec = LocalModelCatalog.byId(settings.localModelId)
                val supportsVision = if (settings.localCustomModelPath.isNotBlank()) true else (spec?.supportsVision ?: true)
                val backendPref = runCatching {
                    LocalBackendPreference.valueOf(settings.localBackendName)
                }.getOrDefault(LocalBackendPreference.AUTO_GPU)
                LocalLiteRtClient(
                    runtime = rt,
                    modelPath = path,
                    supportsVision = supportsVision,
                    backendPref = backendPref
                )
            }
            LlmProvider.ANTIGRAVITY_CLOUD -> AntigravityCloudClient(
                agentId = settings.antigravityAgentId.ifBlank { LlmProvider.ANTIGRAVITY_CLOUD.defaultModel },
                underlyingModel = settings.antigravityUnderlyingModel.ifBlank { "gemini-helium" },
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
