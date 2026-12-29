package com.skydive.android.data

import com.skydive.android.auth.GoogleAuthSession

enum class LlmProvider(val displayName: String, val defaultModel: String, val defaultBaseUrl: String) {
    LOCAL_LITERT(
        "On-Device (Local)",
        "gemma4_e4b",
        ""
    ),
    ANTIGRAVITY_CLOUD(
        "Antigravity Cloud",
        "antigravity-preview-09-2026",
        "https://generativelanguage.googleapis.com/v1beta"
    ),
    ANTIGRAVITY_BRIDGE(
        "Antigravity CLI Bridge",
        "agy-cli",
        "http://10.0.2.2:8787"
    ),
    GEMINI(
        "Gemini",
        "gemini-helium",
        "https://generativelanguage.googleapis.com/v1beta"
    ),
    OPENAI(
        "OpenAI",
        "gpt-4o-mini",
        "https://api.openai.com/v1"
    ),
    CUSTOM(
        "Custom (OpenAI-Compatible)",
        "nvidia/llama-3.3-nemotron-super-49b-v1",
        "http://10.0.2.2:8000/v1"
    )
}

enum class GoogleAuthMode(val label: String) {
    OAUTH_GOOGLE("Google Sign-In (OAuth 2.0)"),
    API_KEY("API Key")
}

enum class AgentMode(val label: String, val description: String) {
    ACT("Act", "Controls your phone directly with safety pauses"),
    GUIDE("Guide", "Draws circles & arrows to show you where to tap")
}

enum class PerceptionMode(val label: String) {
    HYBRID("Hybrid (UI Tree + Live Video)"),
    UI_TREE_ONLY("UI Tree Only (Fast & Private)"),
    VISION_ONLY("Live Video Stream Only")
}

enum class SafetyMode(val label: String, val description: String) {
    SENSITIVE_ONLY("Confirm Sensitive", "Pauses before send, delete, pay, call & password actions"),
    ALWAYS_ASK("Always Confirm", "Asks approval before every tap, swipe, or text input"),
    MINIMAL("Minimal Pauses", "Hands-free speed; still blocks password entry")
}

enum class SpeedProfile(
    val label: String,
    val stepDelayMs: Long,
    val postLaunchDelayMs: Long,
    val description: String
) {
    CAREFUL("Careful", 1200L, 1400L, "Slower pacing so you can watch every step"),
    BALANCED("Default", 600L, 950L, "Balanced Skydive speed and reliability"),
    FASTEST("Fastest", 260L, 650L, "Minimal settle delay for rapid execution")
}

data class SkydiveSettings(
    val onboardingCompleted: Boolean = false,
    val activePresetId: String = "gemini_helium",
    val provider: LlmProvider = LlmProvider.GEMINI,
    // On-device LiteRT-LM local LLM settings (default Gemma 4 E4B for 12 GB RAM phones)
    val localModelId: String = "gemma4_e4b",
    val localCustomModelPath: String = "",
    val localBackendName: String = "AUTO_GPU",
    // Google OAuth 2.0 PKCE (user's own Google Cloud OAuth Client ID)
    val googleAuthMode: GoogleAuthMode = GoogleAuthMode.API_KEY,
    val googleOAuthClientId: String = "",
    val googleIncludeCloudScope: Boolean = false,
    val googleEmail: String = "",
    val googleDisplayName: String = "",
    val googleAccessToken: String = "",
    val googleRefreshToken: String = "",
    val googleTokenExpiresAtMs: Long = 0L,
    // Antigravity Managed Agent Cloud settings
    val antigravityAgentId: String = LlmProvider.ANTIGRAVITY_CLOUD.defaultModel,
    val antigravityUnderlyingModel: String = "gemini-helium",
    // Antigravity CLI Companion Bridge settings (unmodified local agy binary)
    val bridgeBaseUrl: String = LlmProvider.ANTIGRAVITY_BRIDGE.defaultBaseUrl,
    val bridgePairingToken: String = "",
    // Existing providers
    val openAiApiKey: String = "",
    val openAiModel: String = LlmProvider.OPENAI.defaultModel,
    val geminiApiKey: String = "",
    val geminiModel: String = LlmProvider.GEMINI.defaultModel,
    val customBaseUrl: String = LlmProvider.CUSTOM.defaultBaseUrl,
    val customApiKey: String = "",
    val customModel: String = LlmProvider.CUSTOM.defaultModel,
    // Agent preferences
    val agentMode: AgentMode = AgentMode.ACT,
    val perceptionMode: PerceptionMode = PerceptionMode.HYBRID,
    val safetyMode: SafetyMode = SafetyMode.SENSITIVE_ONLY,
    val speedProfile: SpeedProfile = SpeedProfile.BALANCED,
    val confirmAutoCancelSec: Int = 0, // 0 = wait indefinitely for manual decision
    val handsFreeContinuous: Boolean = false,
    val ttsEnabled: Boolean = true,
    val ttsRate: Float = 1.05f,
    val maxStepsPerTask: Int = 15,
    // Live Video Screen Share settings
    val liveStreamFps: Int = 2,
    val jpegQuality: Int = 68,
    val maxImageDimension: Int = 720,
    val touchTakeoverEnabled: Boolean = true,
    val blockedPackages: Set<String> = DEFAULT_BLOCKED_PACKAGES,
    val savedMacros: List<String> = DEFAULT_MACROS
) {
    val googleSession: GoogleAuthSession
        get() = GoogleAuthSession(
            email = googleEmail,
            displayName = googleDisplayName,
            accessToken = googleAccessToken,
            refreshToken = googleRefreshToken,
            expiresAtEpochMs = googleTokenExpiresAtMs
        )

    val activeApiKey: String
        get() = when (provider) {
            LlmProvider.LOCAL_LITERT -> ""
            LlmProvider.ANTIGRAVITY_CLOUD -> geminiApiKey
            LlmProvider.ANTIGRAVITY_BRIDGE -> bridgePairingToken
            LlmProvider.OPENAI -> openAiApiKey
            LlmProvider.GEMINI -> geminiApiKey
            LlmProvider.CUSTOM -> customApiKey
        }

    val activeModel: String
        get() = when (provider) {
            LlmProvider.LOCAL_LITERT -> if (localCustomModelPath.isNotBlank()) {
                localCustomModelPath.substringAfterLast('/')
            } else {
                com.skydive.android.local.LocalModelCatalog.byId(localModelId)?.name ?: "Gemma 4 E4B"
            }
            LlmProvider.ANTIGRAVITY_CLOUD -> antigravityUnderlyingModel.ifBlank { "gemini-helium" }
            LlmProvider.ANTIGRAVITY_BRIDGE -> "agy CLI"
            LlmProvider.OPENAI -> openAiModel.ifBlank { LlmProvider.OPENAI.defaultModel }
            LlmProvider.GEMINI -> geminiModel.ifBlank { LlmProvider.GEMINI.defaultModel }
            LlmProvider.CUSTOM -> customModel.ifBlank { LlmProvider.CUSTOM.defaultModel }
        }

    val isConfigured: Boolean
        get() = when (provider) {
            LlmProvider.LOCAL_LITERT -> true // Verified against downloaded file inside engine/UI
            LlmProvider.ANTIGRAVITY_CLOUD -> geminiApiKey.isNotBlank() || googleSession.isSignedIn
            LlmProvider.ANTIGRAVITY_BRIDGE -> bridgeBaseUrl.isNotBlank() && bridgePairingToken.isNotBlank()
            LlmProvider.GEMINI -> geminiApiKey.isNotBlank() || googleSession.isSignedIn
            LlmProvider.OPENAI -> openAiApiKey.isNotBlank()
            LlmProvider.CUSTOM -> customBaseUrl.isNotBlank()
        }

    companion object {
        val DEFAULT_BLOCKED_PACKAGES = setOf(
            "com.android.settings.password",
            "com.google.android.apps.walletnfcrel",
            "com.lastpass.lpandroid",
            "com.x8bit.bitwarden",
            "com.agilebits.onepassword"
        )

        val DEFAULT_MACROS = listOf(
            "Open YouTube and search lo-fi beats",
            "Show me where Dark Mode is in Settings",
            "Open Calculator and compute 245 * 18",
            "Open Settings and go to Wi-Fi",
            "Scroll down slowly",
            "Go home"
        )
    }
}
