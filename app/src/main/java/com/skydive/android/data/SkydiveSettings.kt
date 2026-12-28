package com.skydive.android.data

enum class LlmProvider(val displayName: String, val defaultModel: String, val defaultBaseUrl: String) {
    OPENAI("OpenAI", "gpt-4o-mini", "https://api.openai.com/v1"),
    GEMINI("Gemini", "gemini-2.5-flash", "https://generativelanguage.googleapis.com/v1beta"),
    CUSTOM("Custom (OpenAI-Compatible)", "nvidia/llama-3.1-nemotron-70b-instruct", "http://10.0.2.2:8000/v1")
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
    val provider: LlmProvider = LlmProvider.OPENAI,
    val openAiApiKey: String = "",
    val openAiModel: String = LlmProvider.OPENAI.defaultModel,
    val geminiApiKey: String = "",
    val geminiModel: String = LlmProvider.GEMINI.defaultModel,
    val customBaseUrl: String = LlmProvider.CUSTOM.defaultBaseUrl,
    val customApiKey: String = "",
    val customModel: String = LlmProvider.CUSTOM.defaultModel,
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
    val activeApiKey: String
        get() = when (provider) {
            LlmProvider.OPENAI -> openAiApiKey
            LlmProvider.GEMINI -> geminiApiKey
            LlmProvider.CUSTOM -> customApiKey
        }

    val activeModel: String
        get() = when (provider) {
            LlmProvider.OPENAI -> openAiModel.ifBlank { LlmProvider.OPENAI.defaultModel }
            LlmProvider.GEMINI -> geminiModel.ifBlank { LlmProvider.GEMINI.defaultModel }
            LlmProvider.CUSTOM -> customModel.ifBlank { LlmProvider.CUSTOM.defaultModel }
        }

    val isConfigured: Boolean
        get() = when (provider) {
            LlmProvider.OPENAI -> openAiApiKey.isNotBlank()
            LlmProvider.GEMINI -> geminiApiKey.isNotBlank()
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
