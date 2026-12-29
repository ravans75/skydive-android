package com.skydive.android.local

import android.content.Context
import android.util.Base64
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.SamplerConfig
import com.skydive.android.agent.ActionParser
import com.skydive.android.agent.ActionPlan
import com.skydive.android.agent.ScreenState
import com.skydive.android.agent.SystemPromptBuilder
import com.skydive.android.data.AgentMode
import com.skydive.android.data.PerceptionMode
import com.skydive.android.llm.LlmClient
import com.skydive.android.llm.LlmException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

/**
 * Singleton owner of the on-device LiteRT-LM Engine.
 * Strictly follows LiteRT-LM lifecycle mandates:
 * - One single-thread executor owns Engine creation, inference, and closing
 * - Never closes an Engine twice or closes an Engine whose initialize() threw
 * - Supports GPU acceleration with automatic CPU fallback
 */
class LocalLiteRtRuntime(private val context: Context) {

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "SkydiveLiteRtEngine").apply { isDaemon = true }
    }
    private val dispatcher = executor.asCoroutineDispatcher()

    private var engine: Engine? = null
    private var loadedModelPath: String? = null
    private var loadedVisionEnabled: Boolean = false
    private var loadedBackendLabel: String = ""

    private val _status = MutableStateFlow("Not loaded")
    val status: StateFlow<String> = _status.asStateFlow()

    private val _isLoaded = MutableStateFlow(false)
    val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()

    suspend fun generateActionText(
        modelPath: String,
        systemPrompt: String,
        userPrompt: String,
        imageJpegBase64: String?,
        enableVision: Boolean,
        backendPref: LocalBackendPreference
    ): String = withContext(dispatcher) {
        val file = File(modelPath)
        if (!file.exists()) {
            throw LlmException("Local model file missing. Download or import a .litertlm model in the Brain tab.")
        }

        ensureLoaded(file.absolutePath, enableVision, backendPref)
        val activeEngine = engine ?: throw LlmException("Local LLM engine failed to initialize.")

        val config = ConversationConfig(
            systemInstruction = Contents.of(systemPrompt),
            samplerConfig = SamplerConfig(topK = 20, topP = 0.9, temperature = 0.1)
        )

        activeEngine.createConversation(config).use { conversation ->
            val contents = if (enableVision && loadedVisionEnabled && !imageJpegBase64.isNullOrBlank()) {
                val bytes = Base64.decode(imageJpegBase64, Base64.NO_WRAP)
                Contents.of(
                    Content.ImageBytes(bytes),
                    Content.Text(userPrompt)
                )
            } else {
                Contents.of(userPrompt)
            }
            val reply = conversation.sendMessage(contents)
            reply.toString().trim()
        }
    }

    private fun ensureLoaded(
        modelPath: String,
        wantVision: Boolean,
        backendPref: LocalBackendPreference
    ) {
        if (engine != null && loadedModelPath == modelPath && loadedVisionEnabled == wantVision) {
            return
        }
        unloadInternal()

        runCatching { Engine.setNativeMinLogSeverity(LogSeverity.ERROR) }

        val cacheDir = File(context.cacheDir, "litertlm_cache").apply { mkdirs() }.absolutePath
        _status.value = "Loading local model..."

        val candidates: List<Pair<String, Backend>> = if (backendPref == LocalBackendPreference.CPU_ONLY) {
            listOf("CPU" to Backend.CPU())
        } else {
            listOf("GPU" to Backend.GPU(), "CPU" to Backend.CPU())
        }

        var lastErr: Throwable? = null
        for ((label, backend) in candidates) {
            val visionBackend: Backend? = if (wantVision) {
                if (label == "GPU") Backend.GPU() else Backend.CPU()
            } else null

            val candidate = Engine(
                EngineConfig(
                    modelPath = modelPath,
                    backend = backend,
                    visionBackend = visionBackend,
                    cacheDir = cacheDir
                )
            )
            try {
                candidate.initialize()
                // Only store after initialize() returns cleanly
                engine = candidate
                loadedModelPath = modelPath
                loadedVisionEnabled = wantVision
                loadedBackendLabel = label
                _isLoaded.value = true
                _status.value = "Loaded ($label${if (wantVision) " + Vision" else ""})"
                Log.i(TAG, "LiteRT-LM initialized on $label (vision=$wantVision): $modelPath")
                return
            } catch (t: Throwable) {
                lastErr = t
                Log.w(TAG, "LiteRT-LM init failed on $label (vision=$wantVision)", t)
                // Do NOT call candidate.close() after initialize() threw!
            }
        }

        _isLoaded.value = false
        _status.value = "Load failed"
        throw LlmException("Local model load failed: ${lastErr?.message ?: "unsupported model or low memory"}")
    }

    suspend fun unload() = withContext(dispatcher) {
        unloadInternal()
    }

    private fun unloadInternal() {
        val current = engine
        engine = null
        loadedModelPath = null
        loadedVisionEnabled = false
        loadedBackendLabel = ""
        _isLoaded.value = false
        _status.value = "Unloaded"
        if (current != null) {
            runCatching { current.close() }
        }
    }

    fun release() {
        executor.execute { unloadInternal() }
        executor.shutdown()
    }

    companion object {
        private const val TAG = "LocalLiteRtRuntime"
    }
}

class LocalLiteRtClient(
    private val runtime: LocalLiteRtRuntime,
    private val modelPath: String,
    private val supportsVision: Boolean,
    private val backendPref: LocalBackendPreference
) : LlmClient {

    override val providerName: String = "On-Device (LiteRT-LM)"

    override suspend fun planNextAction(
        userGoal: String,
        screen: ScreenState,
        history: List<String>,
        stepNumber: Int,
        maxSteps: Int,
        agentMode: AgentMode,
        perceptionMode: PerceptionMode,
        steeringNote: String?
    ): ActionPlan {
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

        val useVision = supportsVision &&
            perceptionMode != PerceptionMode.UI_TREE_ONLY &&
            !screen.screenshotBase64.isNullOrBlank()

        val raw = runtime.generateActionText(
            modelPath = modelPath,
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            imageJpegBase64 = if (useVision) screen.screenshotBase64 else null,
            enableVision = supportsVision && perceptionMode != PerceptionMode.UI_TREE_ONLY,
            backendPref = backendPref
        )

        if (raw.isBlank()) {
            throw LlmException("Local model returned an empty response.")
        }

        return ActionParser.parse(raw, screen)
    }
}
