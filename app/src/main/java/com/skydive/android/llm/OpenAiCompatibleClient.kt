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
import java.util.concurrent.TimeUnit

/**
 * Supports OpenAI Chat Completions AND any OpenAI-compatible endpoint
 * (NVIDIA Nemotron / NemoClaw / OpenShell, Ollama, vLLM, LM Studio, etc.).
 */
class OpenAiCompatibleClient(
    override val providerName: String,
    private val baseUrl: String,
    private val apiKey: String,
    private val model: String,
    private val requireApiKey: Boolean = true,
    private val httpClient: OkHttpClient = defaultHttpClient()
) : LlmClient {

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
        if (requireApiKey && apiKey.isBlank()) {
            throw LlmException("Missing API key for $providerName. Add it in Settings.")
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
        val userContent = if (includeImage) {
            JSONArray().apply {
                put(JSONObject().put("type", "text").put("text", userPrompt))
                put(
                    JSONObject()
                        .put("type", "image_url")
                        .put(
                            "image_url",
                            JSONObject()
                                .put("url", "data:image/jpeg;base64,${screen.screenshotBase64}")
                                .put("detail", "low")
                        )
                )
            }
        } else {
            userPrompt
        }

        val endpoint = "${baseUrl.trimEnd('/')}/chat/completions"
        val rawBody = buildRequestBody(systemPrompt, userContent, useJsonObjectFormat = true)
        val responseText = executeWithFallback(endpoint, rawBody, systemPrompt, userContent)

        val json = JSONObject(responseText)
        val content = json.optJSONArray("choices")
            ?.optJSONObject(0)
            ?.optJSONObject("message")
            ?.optString("content", "")
            ?.trim()
            .orEmpty()

        if (content.isBlank()) {
            throw LlmException("$providerName returned an empty completion.")
        }

        ActionParser.parse(content, screen)
    }

    private fun executeWithFallback(
        endpoint: String,
        bodyJson: JSONObject,
        systemPrompt: String,
        userContent: Any
    ): String {
        val (code, text) = post(endpoint, bodyJson)
        if (code in 200..299) return text

        // Some custom OpenAI-compatible servers reject response_format={"type":"json_object"}
        if (code == 400 && text.contains("response_format", ignoreCase = true)) {
            val fallbackBody = buildRequestBody(systemPrompt, userContent, useJsonObjectFormat = false)
            val (retryCode, retryText) = post(endpoint, fallbackBody)
            if (retryCode in 200..299) return retryText
            throw LlmException("$providerName HTTP $retryCode: ${extractErrorMessage(retryText)}")
        }

        throw LlmException("$providerName HTTP $code: ${extractErrorMessage(text)}")
    }

    private fun buildRequestBody(
        systemPrompt: String,
        userContent: Any,
        useJsonObjectFormat: Boolean
    ): JSONObject {
        val messages = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", systemPrompt))
            put(JSONObject().put("role", "user").put("content", userContent))
        }
        return JSONObject().apply {
            put("model", model)
            put("messages", messages)
            put("temperature", 0.1)
            put("max_tokens", 450)
            if (useJsonObjectFormat) {
                put("response_format", JSONObject().put("type", "json_object"))
            }
        }
    }

    private fun post(endpoint: String, bodyJson: JSONObject): Pair<Int, String> {
        val requestBuilder = Request.Builder()
            .url(endpoint)
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))

        if (apiKey.isNotBlank()) {
            requestBuilder.addHeader("Authorization", "Bearer $apiKey")
        }

        httpClient.newCall(requestBuilder.build()).execute().use { resp ->
            return resp.code to (resp.body?.string().orEmpty())
        }
    }

    private fun extractErrorMessage(body: String): String {
        return runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message")
        }.getOrNull()?.takeIf { !it.isNullOrBlank() } ?: body.take(240)
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
