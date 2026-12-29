package com.skydive.android.llm

import com.skydive.android.agent.ActionParser
import com.skydive.android.agent.ActionPlan
import com.skydive.android.agent.ScreenState
import com.skydive.android.agent.SystemPromptBuilder
import com.skydive.android.data.AgentMode
import com.skydive.android.data.PerceptionMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Connects Skydive to the user's own companion bridge running the unmodified official
 * `agy` CLI (`companion-bridge/skydive_agy_bridge.py`).
 *
 * Section 6 compliant: `agy` manages its own Google login locally and stays in the loop.
 * Skydive authenticates to the bridge solely via a user-generated pairing token.
 */
class AntigravityBridgeClient(
    private val baseUrl: String,
    private val pairingToken: String,
    private val httpClient: OkHttpClient = defaultBridgeClient()
) : LlmClient {

    override val providerName: String = "Antigravity CLI Bridge"

    override suspend fun planNextAction(
        userGoal: String,
        screen: ScreenState,
        history: List<String>,
        stepNumber: Int,
        maxSteps: Int,
        agentMode: AgentMode,
        perceptionMode: PerceptionMode,
        steeringNote: String?
    ): ActionPlan = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) {
            throw LlmException("Set your Antigravity CLI Bridge URL in Sign-In / Settings.")
        }
        if (pairingToken.isBlank()) {
            throw LlmException("Enter the pairing token printed by skydive_agy_bridge.py.")
        }

        val systemPrompt = SystemPromptBuilder.buildSystemPrompt(agentMode, perceptionMode)
        val userPrompt = SystemPromptBuilder.buildUserPrompt(
            userGoal = userGoal,
            screen = screen,
            history = history,
            stepNumber = stepNumber,
            maxSteps = maxSteps,
            perceptionMode = perceptionMode,
            steeringNote = steeringNote
        )

        val body = JSONObject().apply {
            put("system_prompt", systemPrompt)
            put("user_prompt", userPrompt)
            put("goal", userGoal)
            put("step", stepNumber)
            put("max_steps", maxSteps)
            put("mode", agentMode.name)
            put("app_package", screen.packageName)
            put("screen_width", screen.screenWidth)
            put("screen_height", screen.screenHeight)
            if (perceptionMode != PerceptionMode.UI_TREE_ONLY && !screen.screenshotBase64.isNullOrBlank()) {
                put("screenshot_base64", screen.screenshotBase64)
            }
        }

        val endpoint = "${baseUrl.trimEnd('/')}/v1/plan"
        val request = Request.Builder()
            .url(endpoint)
            .addHeader("Content-Type", "application/json")
            .addHeader("Authorization", "Bearer $pairingToken")
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val respText = httpClient.newCall(request).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (resp.code == 401 || resp.code == 403) {
                throw LlmException("Bridge rejected pairing token (HTTP ${resp.code}).")
            }
            if (resp.code !in 200..299) {
                throw LlmException("Bridge HTTP ${resp.code}: ${text.take(240)}")
            }
            text
        }

        val rawActionText = extractPlanText(respText)
        ActionParser.parse(rawActionText, screen)
    }

    suspend fun pingHealth(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val endpoint = "${baseUrl.trimEnd('/')}/health"
            val req = Request.Builder()
                .url(endpoint)
                .apply {
                    if (pairingToken.isNotBlank()) {
                        addHeader("Authorization", "Bearer $pairingToken")
                    }
                }
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (resp.code !in 200..299) {
                    error("HTTP ${resp.code}: ${text.take(160)}")
                }
                val json = runCatching { JSONObject(text) }.getOrNull()
                val version = json?.optString("agy_version", "").orEmpty()
                if (version.isNotBlank()) "Connected (agy $version)" else "Connected to bridge"
            }
        }
    }

    internal fun extractPlanText(respText: String): String {
        val json = runCatching { JSONObject(respText) }.getOrNull() ?: return respText
        if (json.has("action")) return respText
        val result = json.optString("result", "").trim()
        if (result.isNotEmpty()) return result
        val text = json.optString("text", "").trim()
        if (text.isNotEmpty()) return text
        val output = json.optString("output", "").trim()
        if (output.isNotEmpty()) return output
        return respText
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultBridgeClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
