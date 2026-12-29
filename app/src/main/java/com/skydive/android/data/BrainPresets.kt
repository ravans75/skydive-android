package com.skydive.android.data

data class BrainPreset(
    val id: String,
    val name: String,
    val badge: String,
    val description: String,
    val provider: LlmProvider,
    val baseUrl: String,
    val model: String,
    val requiresApiKey: Boolean,
    val recommendedPerception: PerceptionMode,
    val keySignupHint: String
)

object BrainPresets {

    val ALL: List<BrainPreset> = listOf(
        BrainPreset(
            id = "gemini_helium",
            name = "Gemini Helium",
            badge = "Best Free + Vision",
            description = "Google AI Studio free tier (no card). Supports live screen frames, strict JSON & Antigravity Cloud.",
            provider = LlmProvider.GEMINI,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            model = "gemini-helium",
            requiresApiKey = true,
            recommendedPerception = PerceptionMode.HYBRID,
            keySignupHint = "Free key at aistudio.google.com/apikey (no card)"
        ),
        BrainPreset(
            id = "pollinations",
            name = "Pollinations",
            badge = "Keyless / Free",
            description = "Anonymous OpenAI-compatible gateway. Use UI Tree Only for privacy; free key at enter.pollinations.ai boosts stability.",
            provider = LlmProvider.CUSTOM,
            baseUrl = "https://text.pollinations.ai/openai",
            model = "openai",
            requiresApiKey = false,
            recommendedPerception = PerceptionMode.UI_TREE_ONLY,
            keySignupHint = "No key required (optional free key at enter.pollinations.ai)"
        ),
        BrainPreset(
            id = "groq",
            name = "Groq",
            badge = "Fastest Free",
            description = "Ultra-fast inference (~100 req/day, 200K tok/day free, no card). Best with UI Tree Only mode.",
            provider = LlmProvider.CUSTOM,
            baseUrl = "https://api.groq.com/openai/v1",
            model = "openai/gpt-oss-120b",
            requiresApiKey = true,
            recommendedPerception = PerceptionMode.UI_TREE_ONLY,
            keySignupHint = "Free key at console.groq.com/keys (no card)"
        ),
        BrainPreset(
            id = "openrouter",
            name = "OpenRouter",
            badge = "Widest Free",
            description = "50 free req/day across open-weight `:free` models with a single key.",
            provider = LlmProvider.CUSTOM,
            baseUrl = "https://openrouter.ai/api/v1",
            model = "meta-llama/llama-3.3-70b-instruct:free",
            requiresApiKey = true,
            recommendedPerception = PerceptionMode.UI_TREE_ONLY,
            keySignupHint = "Free key at openrouter.ai/keys (no card)"
        ),
        BrainPreset(
            id = "nvidia_nim",
            name = "NVIDIA NIM",
            badge = "120+ Free Models",
            description = "Free prototyping tier via build.nvidia.com with Nemotron & multimodal models.",
            provider = LlmProvider.CUSTOM,
            baseUrl = "https://integrate.api.nvidia.com/v1",
            model = "nvidia/llama-3.3-nemotron-super-49b-v1",
            requiresApiKey = true,
            recommendedPerception = PerceptionMode.UI_TREE_ONLY,
            keySignupHint = "Free email signup at build.nvidia.com (no card)"
        )
    )

    fun byId(id: String): BrainPreset? = ALL.firstOrNull { it.id == id }

    fun applyTo(settings: SkydiveSettings, preset: BrainPreset): SkydiveSettings {
        return when (preset.provider) {
            LlmProvider.GEMINI -> settings.copy(
                provider = LlmProvider.GEMINI,
                googleAuthMode = GoogleAuthMode.API_KEY,
                geminiModel = preset.model,
                antigravityUnderlyingModel = preset.model,
                perceptionMode = preset.recommendedPerception,
                activePresetId = preset.id,
                onboardingCompleted = settings.onboardingCompleted || !preset.requiresApiKey
            )
            LlmProvider.ANTIGRAVITY_CLOUD -> settings.copy(
                provider = LlmProvider.ANTIGRAVITY_CLOUD,
                antigravityUnderlyingModel = preset.model,
                perceptionMode = preset.recommendedPerception,
                activePresetId = preset.id
            )
            LlmProvider.CUSTOM -> settings.copy(
                provider = LlmProvider.CUSTOM,
                customBaseUrl = preset.baseUrl,
                customModel = preset.model,
                perceptionMode = preset.recommendedPerception,
                activePresetId = preset.id,
                onboardingCompleted = settings.onboardingCompleted || !preset.requiresApiKey
            )
            else -> settings.copy(provider = preset.provider, activePresetId = preset.id)
        }
    }
}
