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
import org.json.JSONArray
import org.json.JSONObject

class GeminiClient(
    private val apiKey: String = "",
    private val model: String,
    private val bearerTokenProvider: (suspend () -> String?)? = null,
    private val baseUrl: String = "https://generativelanguage.googleapis.com/v1beta",
    private val httpClient: OkHttpClient = OpenAiCompatibleClient.defaultHttpClient()
) : LlmClient {

    override val providerName: String = "Gemini"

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
        val oauthToken = bearerTokenProvider?.invoke()?.takeIf { it.isNotBlank() }
        if (oauthToken == null && apiKey.isBlank()) {
            throw LlmException("Sign in with Google or add a Gemini API key in Settings.")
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

        val parts = JSONArray().apply {
            put(JSONObject().put("text", userPrompt))
            if (perceptionMode != PerceptionMode.UI_TREE_ONLY && !screen.screenshotBase64.isNullOrBlank()) {
                put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject()
                            .put("mime_type", "image/jpeg")
                            .put("data", screen.screenshotBase64)
                    )
                )
            }
        }

        val payload = JSONObject().apply {
            put(
                "system_instruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            )
            put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0.1)
                    .put("maxOutputTokens", 450)
                    .put("responseMimeType", "application/json")
            )
        }

        val baseEndpoint = "${baseUrl.trimEnd('/')}/models/$model:generateContent"
        val requestBuilder = Request.Builder()
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))

        if (!oauthToken.isNullOrBlank()) {
            requestBuilder.url(baseEndpoint).addHeader("Authorization", "Bearer $oauthToken")
        } else {
            requestBuilder.url("$baseEndpoint?key=$apiKey")
        }

        val bodyText = httpClient.newCall(requestBuilder.build()).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (resp.code !in 200..299) {
                val msg = runCatching {
                    JSONObject(text).optJSONObject("error")?.optString("message")
                }.getOrNull()?.takeIf { !it.isNullOrBlank() } ?: text.take(240)
                throw LlmException("Gemini HTTP ${resp.code}: $msg")
            }
            text
        }

        val json = JSONObject(bodyText)
        val candidateText = json.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?.optJSONObject(0)
            ?.optString("text", "")
            ?.trim()
            .orEmpty()

        if (candidateText.isBlank()) {
            throw LlmException("Gemini returned an empty response.")
        }

        ActionParser.parse(candidateText, screen)
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
