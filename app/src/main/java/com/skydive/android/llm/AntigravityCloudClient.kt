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

/**
 * Connects Skydive to the official Google Antigravity Managed Agent via the
 * Gemini Interactions API (POST /v1beta/interactions, agent="antigravity-preview-09-2026").
 *
 * Authentication options (both Section 6 compliant):
 * 1) User's Google OAuth 2.0 PKCE access token (Authorization: Bearer <token>)
 * 2) User's Google AI Studio / Gemini API key (x-goog-api-key: <key>)
 */
class AntigravityCloudClient(
    private val agentId: String = "antigravity-preview-09-2026",
    private val underlyingModel: String = "gemini-4-hydrogen",
    private val apiKey: String = "",
    private val bearerTokenProvider: (suspend () -> String?)? = null,
    private val baseUrl: String = "https://generativelanguage.googleapis.com/v1beta",
    private val httpClient: OkHttpClient = OpenAiCompatibleClient.defaultHttpClient()
) : LlmClient {

    override val providerName: String = "Antigravity Cloud"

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
            throw LlmException("Sign in with Google or add a Gemini API key to use Antigravity Cloud.")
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

        val includeImage = perceptionMode != PerceptionMode.UI_TREE_ONLY && !screen.screenshotBase64.isNullOrBlank()
        val inputPayload: Any = if (includeImage) {
            JSONArray().apply {
                put(JSONObject().put("type", "text").put("text", userPrompt))
                put(
                    JSONObject()
                        .put("type", "image")
                        .put("mime_type", "image/jpeg")
                        .put("data", screen.screenshotBase64)
                )
            }
        } else {
            userPrompt
        }

        val endpoint = "${baseUrl.trimEnd('/')}/interactions"
        val requestJson = buildBody(systemPrompt, inputPayload)

        val (code, text) = post(endpoint, requestJson, oauthToken)
        val finalText = if (code == 400 && includeImage && text.contains("input", ignoreCase = true)) {
            // Graceful fallback to text-only prompt if an agent revision rejects multimodal array input
            val (retryCode, retryText) = post(endpoint, buildBody(systemPrompt, userPrompt), oauthToken)
            if (retryCode !in 200..299) {
                throw LlmException("Antigravity Cloud HTTP $retryCode: ${extractError(retryText)}")
            }
            retryText
        } else if (code !in 200..299) {
            throw LlmException("Antigravity Cloud HTTP $code: ${extractError(text)}")
        } else {
            text
        }

        val outputText = extractOutputText(finalText)
        if (outputText.isBlank()) {
            throw LlmException("Antigravity Cloud returned no actionable text output.")
        }

        ActionParser.parse(outputText, screen)
    }

    private fun buildBody(systemPrompt: String, inputPayload: Any): JSONObject {
        return JSONObject().apply {
            put("agent", agentId.ifBlank { "antigravity-preview-09-2026" })
            put("system_instruction", systemPrompt)
            put("input", inputPayload)
            put("store", false)
            if (underlyingModel.isNotBlank()) {
                val cfg = JSONObject().put("model", underlyingModel.trim())
                if (underlyingModel.contains("helium", ignoreCase = true)) {
                    cfg.put("thinking_level", "minimal")
                } else if (underlyingModel.contains("gemini-4", ignoreCase = true)) {
                    cfg.put("thinking_level", "low")
                }
                put("agent_config", cfg)
            }
        }
    }

    private fun post(endpoint: String, body: JSONObject, oauthToken: String?): Pair<Int, String> {
        val builder = Request.Builder()
            .url(endpoint)
            .addHeader("Content-Type", "application/json")
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))

        if (!oauthToken.isNullOrBlank()) {
            builder.addHeader("Authorization", "Bearer $oauthToken")
        } else if (apiKey.isNotBlank()) {
            builder.addHeader("x-goog-api-key", apiKey)
        }

        httpClient.newCall(builder.build()).execute().use { resp ->
            return resp.code to (resp.body?.string().orEmpty())
        }
    }

    internal fun extractOutputText(responseJson: String): String {
        val root = JSONObject(responseJson)

        val direct = root.optString("output_text", "").trim()
        if (direct.isNotEmpty()) return direct

        // Interactions API may return outputs[] with {type:"text", text:"..."} items
        val outputs = root.optJSONArray("outputs")
        if (outputs != null) {
            val collected = mutableListOf<String>()
            for (i in 0 until outputs.length()) {
                val item = outputs.optJSONObject(i) ?: continue
                val txt = item.optString("text", "").trim()
                if (txt.isNotEmpty()) collected += txt
                val nested = item.optJSONArray("content")
                if (nested != null) {
                    for (j in 0 until nested.length()) {
                        val part = nested.optJSONObject(j) ?: continue
                        val pTxt = part.optString("text", "").trim()
                        if (pTxt.isNotEmpty()) collected += pTxt
                    }
                }
            }
            if (collected.isNotEmpty()) return collected.last()
        }

        // Fallback if wrapped inside standard generateContent candidates[]
        val candidateText = root.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?.optJSONObject(0)
            ?.optString("text", "")
            ?.trim()
            .orEmpty()
        if (candidateText.isNotEmpty()) return candidateText

        return ""
    }

    private fun extractError(body: String): String {
        return runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message")
        }.getOrNull()?.takeIf { !it.isNullOrBlank() } ?: body.take(240)
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
