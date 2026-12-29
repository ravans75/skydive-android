package com.skydive.android.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.skydive.android.auth.GoogleAuthSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SettingsRepository(context: Context) {

    private val prefs: SharedPreferences = createPreferences(context.applicationContext)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<SkydiveSettings> = _settings.asStateFlow()

    private fun createPreferences(context: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (t: Throwable) {
            Log.w(TAG, "EncryptedSharedPreferences unavailable, falling back to private prefs", t)
            context.getSharedPreferences(PREFS_FALLBACK_NAME, Context.MODE_PRIVATE)
        }
    }

    private fun loadSettings(): SkydiveSettings {
        val providerName = prefs.getString(KEY_PROVIDER, LlmProvider.GEMINI.name)
        val provider = runCatching { LlmProvider.valueOf(providerName ?: "") }.getOrDefault(LlmProvider.GEMINI)

        val googleAuthMode = runCatching {
            GoogleAuthMode.valueOf(prefs.getString(KEY_GOOGLE_AUTH_MODE, GoogleAuthMode.API_KEY.name) ?: "")
        }.getOrDefault(GoogleAuthMode.API_KEY)

        val agentMode = runCatching {
            AgentMode.valueOf(prefs.getString(KEY_AGENT_MODE, AgentMode.ACT.name) ?: "")
        }.getOrDefault(AgentMode.ACT)

        val perceptionMode = runCatching {
            PerceptionMode.valueOf(prefs.getString(KEY_PERCEPTION_MODE, PerceptionMode.HYBRID.name) ?: "")
        }.getOrDefault(PerceptionMode.HYBRID)

        val safetyMode = runCatching {
            SafetyMode.valueOf(prefs.getString(KEY_SAFETY_MODE, SafetyMode.SENSITIVE_ONLY.name) ?: "")
        }.getOrDefault(SafetyMode.SENSITIVE_ONLY)

        val speedProfile = runCatching {
            SpeedProfile.valueOf(prefs.getString(KEY_SPEED_PROFILE, SpeedProfile.BALANCED.name) ?: "")
        }.getOrDefault(SpeedProfile.BALANCED)

        val blocked = prefs.getStringSet(KEY_BLOCKED_PACKAGES, null)
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?: SkydiveSettings.DEFAULT_BLOCKED_PACKAGES

        val rawMacros = prefs.getString(KEY_MACROS, null)
        val macros = if (rawMacros.isNullOrBlank()) {
            SkydiveSettings.DEFAULT_MACROS
        } else {
            rawMacros.lines().map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { SkydiveSettings.DEFAULT_MACROS }
        }

        return SkydiveSettings(
            onboardingCompleted = prefs.getBoolean(KEY_ONBOARDING_DONE, false),
            activePresetId = prefs.getString(KEY_ACTIVE_PRESET, "gemini_helium") ?: "gemini_helium",
            provider = provider,
            localModelId = prefs.getString(KEY_LOCAL_MODEL_ID, "gemma4_e4b") ?: "gemma4_e4b",
            localCustomModelPath = prefs.getString(KEY_LOCAL_CUSTOM_PATH, "") ?: "",
            localBackendName = prefs.getString(KEY_LOCAL_BACKEND, "AUTO_GPU") ?: "AUTO_GPU",
            googleAuthMode = googleAuthMode,
            googleOAuthClientId = prefs.getString(KEY_GOOGLE_OAUTH_CLIENT_ID, "") ?: "",
            googleIncludeCloudScope = prefs.getBoolean(KEY_GOOGLE_CLOUD_SCOPE, false),
            googleEmail = prefs.getString(KEY_GOOGLE_EMAIL, "") ?: "",
            googleDisplayName = prefs.getString(KEY_GOOGLE_NAME, "") ?: "",
            googleAccessToken = prefs.getString(KEY_GOOGLE_ACCESS_TOKEN, "") ?: "",
            googleRefreshToken = prefs.getString(KEY_GOOGLE_REFRESH_TOKEN, "") ?: "",
            googleTokenExpiresAtMs = prefs.getLong(KEY_GOOGLE_EXPIRES_AT, 0L),
            antigravityAgentId = prefs.getString(KEY_AGY_AGENT_ID, LlmProvider.ANTIGRAVITY_CLOUD.defaultModel)
                ?: LlmProvider.ANTIGRAVITY_CLOUD.defaultModel,
            antigravityUnderlyingModel = prefs.getString(KEY_AGY_MODEL, "gemini-helium") ?: "gemini-helium",
            bridgeBaseUrl = prefs.getString(KEY_BRIDGE_URL, LlmProvider.ANTIGRAVITY_BRIDGE.defaultBaseUrl)
                ?: LlmProvider.ANTIGRAVITY_BRIDGE.defaultBaseUrl,
            bridgePairingToken = prefs.getString(KEY_BRIDGE_TOKEN, "") ?: "",
            openAiApiKey = prefs.getString(KEY_OPENAI_API_KEY, "") ?: "",
            openAiModel = prefs.getString(KEY_OPENAI_MODEL, LlmProvider.OPENAI.defaultModel) ?: LlmProvider.OPENAI.defaultModel,
            geminiApiKey = prefs.getString(KEY_GEMINI_API_KEY, "") ?: "",
            geminiModel = prefs.getString(KEY_GEMINI_MODEL, LlmProvider.GEMINI.defaultModel) ?: LlmProvider.GEMINI.defaultModel,
            customBaseUrl = prefs.getString(KEY_CUSTOM_BASE_URL, LlmProvider.CUSTOM.defaultBaseUrl) ?: LlmProvider.CUSTOM.defaultBaseUrl,
            customApiKey = prefs.getString(KEY_CUSTOM_API_KEY, "") ?: "",
            customModel = prefs.getString(KEY_CUSTOM_MODEL, LlmProvider.CUSTOM.defaultModel) ?: LlmProvider.CUSTOM.defaultModel,
            agentMode = agentMode,
            perceptionMode = perceptionMode,
            safetyMode = safetyMode,
            speedProfile = speedProfile,
            confirmAutoCancelSec = prefs.getInt(KEY_CONFIRM_AUTO_CANCEL_SEC, 0).coerceIn(0, 60),
            handsFreeContinuous = prefs.getBoolean(KEY_HANDS_FREE, false),
            ttsEnabled = prefs.getBoolean(KEY_TTS_ENABLED, true),
            ttsRate = prefs.getFloat(KEY_TTS_RATE, 1.05f),
            maxStepsPerTask = prefs.getInt(KEY_MAX_STEPS, 15).coerceIn(3, 40),
            liveStreamFps = prefs.getInt(KEY_LIVE_STREAM_FPS, 2).coerceIn(1, 5),
            jpegQuality = prefs.getInt(KEY_JPEG_QUALITY, 68).coerceIn(30, 95),
            maxImageDimension = prefs.getInt(KEY_MAX_IMAGE_DIM, 720).coerceIn(480, 1280),
            touchTakeoverEnabled = prefs.getBoolean(KEY_TOUCH_TAKEOVER, true),
            blockedPackages = blocked,
            savedMacros = macros
        )
    }

    fun update(transform: (SkydiveSettings) -> SkydiveSettings) {
        val next = transform(_settings.value)
        saveSettings(next)
        _settings.value = next
    }

    fun applyPreset(preset: BrainPreset) {
        update { BrainPresets.applyTo(it, preset) }
    }

    fun saveGoogleSession(session: GoogleAuthSession, selectAntigravity: Boolean = true) {
        update { s ->
            s.copy(
                googleAuthMode = GoogleAuthMode.OAUTH_GOOGLE,
                googleEmail = session.email,
                googleDisplayName = session.displayName,
                googleAccessToken = session.accessToken,
                googleRefreshToken = session.refreshToken.ifBlank { s.googleRefreshToken },
                googleTokenExpiresAtMs = session.expiresAtEpochMs,
                provider = if (selectAntigravity) LlmProvider.ANTIGRAVITY_CLOUD else s.provider,
                onboardingCompleted = true
            )
        }
    }

    fun clearGoogleSession() {
        update { s ->
            s.copy(
                googleAuthMode = GoogleAuthMode.API_KEY,
                googleEmail = "",
                googleDisplayName = "",
                googleAccessToken = "",
                googleRefreshToken = "",
                googleTokenExpiresAtMs = 0L
            )
        }
    }

    private fun saveSettings(s: SkydiveSettings) {
        prefs.edit()
            .putBoolean(KEY_ONBOARDING_DONE, s.onboardingCompleted)
            .putString(KEY_ACTIVE_PRESET, s.activePresetId)
            .putString(KEY_PROVIDER, s.provider.name)
            .putString(KEY_LOCAL_MODEL_ID, s.localModelId)
            .putString(KEY_LOCAL_CUSTOM_PATH, s.localCustomModelPath)
            .putString(KEY_LOCAL_BACKEND, s.localBackendName)
            .putString(KEY_GOOGLE_AUTH_MODE, s.googleAuthMode.name)
            .putString(KEY_GOOGLE_OAUTH_CLIENT_ID, s.googleOAuthClientId)
            .putBoolean(KEY_GOOGLE_CLOUD_SCOPE, s.googleIncludeCloudScope)
            .putString(KEY_GOOGLE_EMAIL, s.googleEmail)
            .putString(KEY_GOOGLE_NAME, s.googleDisplayName)
            .putString(KEY_GOOGLE_ACCESS_TOKEN, s.googleAccessToken)
            .putString(KEY_GOOGLE_REFRESH_TOKEN, s.googleRefreshToken)
            .putLong(KEY_GOOGLE_EXPIRES_AT, s.googleTokenExpiresAtMs)
            .putString(KEY_AGY_AGENT_ID, s.antigravityAgentId)
            .putString(KEY_AGY_MODEL, s.antigravityUnderlyingModel)
            .putString(KEY_BRIDGE_URL, s.bridgeBaseUrl)
            .putString(KEY_BRIDGE_TOKEN, s.bridgePairingToken)
            .putString(KEY_OPENAI_API_KEY, s.openAiApiKey)
            .putString(KEY_OPENAI_MODEL, s.openAiModel)
            .putString(KEY_GEMINI_API_KEY, s.geminiApiKey)
            .putString(KEY_GEMINI_MODEL, s.geminiModel)
            .putString(KEY_CUSTOM_BASE_URL, s.customBaseUrl)
            .putString(KEY_CUSTOM_API_KEY, s.customApiKey)
            .putString(KEY_CUSTOM_MODEL, s.customModel)
            .putString(KEY_AGENT_MODE, s.agentMode.name)
            .putString(KEY_PERCEPTION_MODE, s.perceptionMode.name)
            .putString(KEY_SAFETY_MODE, s.safetyMode.name)
            .putString(KEY_SPEED_PROFILE, s.speedProfile.name)
            .putInt(KEY_CONFIRM_AUTO_CANCEL_SEC, s.confirmAutoCancelSec)
            .putBoolean(KEY_HANDS_FREE, s.handsFreeContinuous)
            .putBoolean(KEY_TTS_ENABLED, s.ttsEnabled)
            .putFloat(KEY_TTS_RATE, s.ttsRate)
            .putInt(KEY_MAX_STEPS, s.maxStepsPerTask)
            .putInt(KEY_LIVE_STREAM_FPS, s.liveStreamFps)
            .putInt(KEY_JPEG_QUALITY, s.jpegQuality)
            .putInt(KEY_MAX_IMAGE_DIM, s.maxImageDimension)
            .putBoolean(KEY_TOUCH_TAKEOVER, s.touchTakeoverEnabled)
            .putStringSet(KEY_BLOCKED_PACKAGES, s.blockedPackages)
            .putString(KEY_MACROS, s.savedMacros.joinToString("\n"))
            .apply()
    }

    companion object {
        private const val TAG = "SettingsRepository"
        private const val PREFS_NAME = "skydive_secure_prefs"
        private const val PREFS_FALLBACK_NAME = "skydive_prefs"
        private const val KEY_ONBOARDING_DONE = "onboarding_done"
        private const val KEY_ACTIVE_PRESET = "active_preset"
        private const val KEY_PROVIDER = "provider"
        private const val KEY_LOCAL_MODEL_ID = "local_model_id"
        private const val KEY_LOCAL_CUSTOM_PATH = "local_custom_path"
        private const val KEY_LOCAL_BACKEND = "local_backend"
        private const val KEY_GOOGLE_AUTH_MODE = "google_auth_mode"
        private const val KEY_GOOGLE_OAUTH_CLIENT_ID = "google_oauth_client_id"
        private const val KEY_GOOGLE_CLOUD_SCOPE = "google_cloud_scope"
        private const val KEY_GOOGLE_EMAIL = "google_email"
        private const val KEY_GOOGLE_NAME = "google_display_name"
        private const val KEY_GOOGLE_ACCESS_TOKEN = "google_access_token"
        private const val KEY_GOOGLE_REFRESH_TOKEN = "google_refresh_token"
        private const val KEY_GOOGLE_EXPIRES_AT = "google_expires_at"
        private const val KEY_AGY_AGENT_ID = "agy_agent_id"
        private const val KEY_AGY_MODEL = "agy_model"
        private const val KEY_BRIDGE_URL = "bridge_url"
        private const val KEY_BRIDGE_TOKEN = "bridge_token"
        private const val KEY_OPENAI_API_KEY = "openai_api_key"
        private const val KEY_OPENAI_MODEL = "openai_model"
        private const val KEY_GEMINI_API_KEY = "gemini_api_key"
        private const val KEY_GEMINI_MODEL = "gemini_model"
        private const val KEY_CUSTOM_BASE_URL = "custom_base_url"
        private const val KEY_CUSTOM_API_KEY = "custom_api_key"
        private const val KEY_CUSTOM_MODEL = "custom_model"
        private const val KEY_AGENT_MODE = "agent_mode"
        private const val KEY_PERCEPTION_MODE = "perception_mode"
        private const val KEY_SAFETY_MODE = "safety_mode"
        private const val KEY_SPEED_PROFILE = "speed_profile"
        private const val KEY_CONFIRM_AUTO_CANCEL_SEC = "confirm_auto_cancel_sec"
        private const val KEY_HANDS_FREE = "hands_free"
        private const val KEY_TTS_ENABLED = "tts_enabled"
        private const val KEY_TTS_RATE = "tts_rate"
        private const val KEY_MAX_STEPS = "max_steps"
        private const val KEY_LIVE_STREAM_FPS = "live_stream_fps"
        private const val KEY_JPEG_QUALITY = "jpeg_quality"
        private const val KEY_MAX_IMAGE_DIM = "max_image_dim"
        private const val KEY_TOUCH_TAKEOVER = "touch_takeover"
        private const val KEY_BLOCKED_PACKAGES = "blocked_packages"
        private const val KEY_MACROS = "macros"
    }
}
