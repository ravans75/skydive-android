package com.skydive.android.data

import com.skydive.android.auth.GoogleAuthSession

enum class LlmProvider(val displayName: String, val defaultModel: String, val defaultBaseUrl: String) {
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
        "gemini-2.5-flash",
        "https://generativelanguage.googleapis.com/v1beta"
    ),
    OPENAI(
        "OpenAI",
        "gpt-4o-mini",
        "https://api.openai.com/v1"
    ),
    CUSTOM(
        "Custom (OpenAI-Compatible)",
        "nvidia/llama-3.1-nemotron-70b-instruct",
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
    HYBRID("Hybrid (UI Tree + Vision)"),
    UI_TREE_ONLY("UI Tree Only (Fast)"),
    VISION_ONLY("Vision Screenshot Only")
}

enum class SafetyMode(val label: String, val description: String) {
    SENSITIVE_ONLY("Confirm Sensitive", "Pauses before send, delete, pay, call & password actions"),
    ALWAYS_ASK("Always Confirm", "Asks approval before every tap, swipe, or text input"),
    MINIMAL("Minimal Pauses", "Hands-free speed; still blocks password entry")
}

data class SkydiveSettings(
    val onboardingCompleted: Boolean = false,
    val provider: LlmProvider = LlmProvider.ANTIGRAVITY_CLOUD,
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
    val antigravityUnderlyingModel: String = "gemini-4-hydrogen",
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
    val handsFreeContinuous: Boolean = false,
    val ttsEnabled: Boolean = true,
    val ttsRate: Float = 1.05f,
    val maxStepsPerTask: Int = 15,
    val jpegQuality: Int = 70,
    val maxImageDimension: Int = 1080,
    val touchTakeoverEnabled: Boolean = true,
    val blockedPackages: Set<String> = DEFAULT_BLOCKED_PACKAGES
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
            LlmProvider.ANTIGRAVITY_CLOUD -> geminiApiKey
            LlmProvider.ANTIGRAVITY_BRIDGE -> bridgePairingToken
            LlmProvider.OPENAI -> openAiApiKey
            LlmProvider.GEMINI -> geminiApiKey
            LlmProvider.CUSTOM -> customApiKey
        }

    val activeModel: String
        get() = when (provider) {
            LlmProvider.ANTIGRAVITY_CLOUD -> antigravityUnderlyingModel.ifBlank { "gemini-4-hydrogen" }
            LlmProvider.ANTIGRAVITY_BRIDGE -> "agy CLI"
            LlmProvider.OPENAI -> openAiModel.ifBlank { LlmProvider.OPENAI.defaultModel }
            LlmProvider.GEMINI -> geminiModel.ifBlank { LlmProvider.GEMINI.defaultModel }
            LlmProvider.CUSTOM -> customModel.ifBlank { LlmProvider.CUSTOM.defaultModel }
        }

    val isConfigured: Boolean
        get() = when (provider) {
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
    }
}
