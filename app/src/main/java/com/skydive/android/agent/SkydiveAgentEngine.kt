package com.skydive.android.agent

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.skydive.android.accessibility.AppLauncher
import com.skydive.android.accessibility.SkydiveAccessibilityService
import com.skydive.android.auth.GoogleOAuthManager
import com.skydive.android.capture.ScreenCaptureManager
import com.skydive.android.data.ActivityLogEntry
import com.skydive.android.data.ActivityLogRepository
import com.skydive.android.data.AgentMode
import com.skydive.android.data.LogStatus
import com.skydive.android.data.PerceptionMode
import com.skydive.android.data.SettingsRepository
import com.skydive.android.llm.LlmFactory
import com.skydive.android.local.LocalLiteRtRuntime
import com.skydive.android.local.LocalModelManager
import com.skydive.android.overlay.OverlayController
import com.skydive.android.voice.VoiceInputManager
import com.skydive.android.voice.VoiceOutputManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AgentUiSnapshot(
    val state: AgentLifecycleState = AgentLifecycleState.IDLE,
    val statusText: String = "Tap the orb and tell Skydive what to do",
    val activeGoal: String = "",
    val lastTranscript: String = "",
    val lastSpeech: String = "",
    val currentStep: Int = 0,
    val audioLevel: Float = 0f,
    val overlayVisible: Boolean = false,
    val pendingConfirmTitle: String? = null,
    val pendingConfirmReason: String? = null,
    val confirmRemainingSec: Int? = null
)

/**
 * Core real-time voice-to-action orchestrator inspired by GPT Skydive.
 * Coordinates: Voice I/O <-> Accessibility/Vision perception <-> Pluggable LLM (Cloud or On-Device) <-> SafetyGuard <-> Overlay cues.
 */
class SkydiveAgentEngine(
    private val context: Context,
    private val settingsRepo: SettingsRepository,
    private val logRepo: ActivityLogRepository,
    val captureManager: ScreenCaptureManager,
    private val googleOAuthManager: GoogleOAuthManager,
    private val localLiteRtRuntime: LocalLiteRtRuntime,
    private val localModelManager: LocalModelManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(AgentUiSnapshot())
    val uiState: StateFlow<AgentUiSnapshot> = _uiState.asStateFlow()

    private var activeTaskJob: Job? = null
    private var pendingConfirmation: CompletableDeferred<Boolean>? = null
    private var awaitingVoiceConfirm = false
    private var steeringQueue: String? = null
    private var pauseRequested = false

    val voiceOutput = VoiceOutputManager(context)

    val voiceInput = VoiceInputManager(
        context = context,
        onFinalTranscript = { transcript -> handleVoiceTranscript(transcript) },
        onError = { err ->
            if (_uiState.value.state == AgentLifecycleState.LISTENING) {
                if (awaitingVoiceConfirm) {
                    setState(AgentLifecycleState.CONFIRMING, "Waiting for confirmation (tap or say yes/no)")
                } else {
                    setState(AgentLifecycleState.IDLE, err)
                }
            }
        }
    )

    val overlay = OverlayController(
        context = context,
        onMicTap = { onPrimaryMicPressed() },
        onEmergencyStop = { emergencyStop("Stopped by double-tap") },
        onModeToggle = { toggleMode() },
        onConfirmDecision = { approved -> resolvePendingConfirmation(approved, via = "overlay button") }
    )

    init {
        scope.launch {
            voiceInput.audioLevel.collect { level ->
                _uiState.value = _uiState.value.copy(audioLevel = level)
            }
        }
        scope.launch {
            voiceInput.partialText.collect { partial ->
                if (_uiState.value.state == AgentLifecycleState.LISTENING && partial.isNotBlank()) {
                    _uiState.value = _uiState.value.copy(statusText = partial, lastTranscript = partial)
                    syncOverlay()
                }
            }
        }
        // Listen for human touch takeover events from AccessibilityService
        scope.launch {
            SkydiveAccessibilityService.userInteractionEvents.collect { pkg ->
                val st = _uiState.value.state
                if (settingsRepo.settings.value.touchTakeoverEnabled &&
                    (st == AgentLifecycleState.OBSERVING || st == AgentLifecycleState.THINKING || st == AgentLifecycleState.ACTING)
                ) {
                    pauseRequested = true
                    setState(AgentLifecycleState.PAUSED, "Paused — you took control ($pkg)")
                    logRepo.add(
                        ActivityLogEntry(
                            appPackage = pkg,
                            actionVerb = "takeover",
                            actionDetail = "User touched screen; agent paused.",
                            status = LogStatus.INFO
                        )
                    )
                }
            }
        }
    }

    fun showOverlay() {
        overlay.show()
        _uiState.value = _uiState.value.copy(overlayVisible = overlay.canDrawOverlays())
        syncOverlay()
    }

    fun hideOverlay() {
        overlay.hide()
        _uiState.value = _uiState.value.copy(overlayVisible = false)
    }

    fun toggleMode() {
        settingsRepo.update { s ->
            s.copy(agentMode = if (s.agentMode == AgentMode.ACT) AgentMode.GUIDE else AgentMode.ACT)
        }
        syncOverlay()
    }

    fun onPrimaryMicPressed() {
        val current = _uiState.value.state
        when (current) {
            AgentLifecycleState.LISTENING -> voiceInput.stopListening()
            AgentLifecycleState.CONFIRMING -> {
                awaitingVoiceConfirm = true
                voiceInput.startListening()
            }
            AgentLifecycleState.ACTING,
            AgentLifecycleState.OBSERVING,
            AgentLifecycleState.THINKING -> {
                // Allow mid-task voice steering
                voiceOutput.stop()
                setState(AgentLifecycleState.LISTENING, "Listening for redirect...")
                voiceInput.startListening()
            }
            else -> {
                voiceOutput.stop()
                pauseRequested = false
                setState(AgentLifecycleState.LISTENING, "Listening...")
                voiceInput.startListening()
            }
        }
    }

    fun submitTextGoal(goal: String) {
        val clean = goal.trim()
        if (clean.isEmpty()) return
        handleVoiceTranscript(clean)
    }

    fun resolvePendingConfirmation(approved: Boolean, via: String = "manual") {
        awaitingVoiceConfirm = false
        overlay.dismissConfirmCard()
        _uiState.value = _uiState.value.copy(pendingConfirmTitle = null, pendingConfirmReason = null)
        pendingConfirmation?.complete(approved)
        pendingConfirmation = null
        logRepo.add(
            ActivityLogEntry(
                actionVerb = "safety",
                actionDetail = if (approved) "Approved ($via)" else "Cancelled ($via)",
                status = if (approved) LogStatus.CONFIRMED else LogStatus.CANCELLED
            )
        )
    }

    fun emergencyStop(reason: String = "Stopped by user") {
        pauseRequested = false
        awaitingVoiceConfirm = false
        steeringQueue = null
        pendingConfirmation?.complete(false)
        pendingConfirmation = null
        activeTaskJob?.cancel()
        activeTaskJob = null
        voiceInput.cancel()
        voiceOutput.stop()
        overlay.dismissConfirmCard()
        overlay.clearPointerCues()
        _uiState.value = _uiState.value.copy(
            state = AgentLifecycleState.IDLE,
            statusText = reason,
            pendingConfirmTitle = null,
            pendingConfirmReason = null,
            currentStep = 0
        )
        syncOverlay()
        logRepo.add(ActivityLogEntry(actionVerb = "stop", actionDetail = reason, status = LogStatus.CANCELLED))
    }

    fun release() {
        emergencyStop("Service stopped")
        overlay.hide()
        voiceInput.release()
        voiceOutput.release()
        captureManager.endProjection()
    }

    private fun handleVoiceTranscript(transcript: String) {
        _uiState.value = _uiState.value.copy(lastTranscript = transcript)

        // Check universal voice stop command
        if (transcript.trim().equals("stop skydive", ignoreCase = true) ||
            transcript.trim().equals("emergency stop", ignoreCase = true)
        ) {
            emergencyStop("Stopped by voice command")
            return
        }

        // Handle voice answer during safety confirmation
        if (pendingConfirmation != null) {
            val decision = SafetyGuard.parseVoiceConfirmation(transcript)
            if (decision != null) {
                resolvePendingConfirmation(decision, via = "voice: \"$transcript\"")
                return
            } else {
                setState(AgentLifecycleState.CONFIRMING, "Say \"Yes\" to confirm or \"Cancel\" to stop")
                return
            }
        }

        // If a task is already running, treat this as mid-task steering!
        if (activeTaskJob?.isActive == true) {
            steeringQueue = transcript
            setState(AgentLifecycleState.THINKING, "Steering: $transcript")
            logRepo.add(
                ActivityLogEntry(
                    voiceTranscript = transcript,
                    actionVerb = "steer",
                    actionDetail = "Updated goal mid-task",
                    status = LogStatus.INFO
                )
            )
            return
        }

        startAgentLoop(transcript)
    }

    private fun startAgentLoop(goal: String) {
        val settings = settingsRepo.settings.value
        if (!settings.isConfigured) {
            val msg = "Sign in or configure ${settings.provider.displayName} in Account & Brain first."
            setState(AgentLifecycleState.ERROR, msg)
            scope.launch { voiceOutput.speakAndAwait(msg, settings.ttsRate, settings.ttsEnabled) }
            return
        }

        if (SkydiveAccessibilityService.instance == null) {
            val msg = "Enable Skydive Accessibility Service in Permissions."
            setState(AgentLifecycleState.ERROR, msg)
            scope.launch { voiceOutput.speakAndAwait(msg, settings.ttsRate, settings.ttsEnabled) }
            return
        }

        activeTaskJob?.cancel()
        pauseRequested = false
        val history = mutableListOf<String>()

        _uiState.value = _uiState.value.copy(
            activeGoal = goal,
            currentStep = 0,
            lastSpeech = ""
        )

        activeTaskJob = scope.launch {
            val llm = runCatching {
                LlmFactory.create(
                    settings = settings,
                    localRuntime = localLiteRtRuntime,
                    localModelManager = localModelManager
                ) {
                    val latest = settingsRepo.settings.value
                    val session = latest.googleSession
                    if (!session.isSignedIn) return@create null
                    if (session.isAccessTokenValid) return@create session.accessToken
                    val refreshed = googleOAuthManager.refreshAccessToken(latest.googleOAuthClientId, session)
                        .getOrNull()
                    if (refreshed != null) {
                        settingsRepo.saveGoogleSession(refreshed, selectAntigravity = false)
                        refreshed.accessToken
                    } else {
                        null
                    }
                }
            }.getOrElse { err ->
                val msg = err.message ?: "Brain not configured"
                setState(AgentLifecycleState.ERROR, msg)
                voiceOutput.speakAndAwait(msg, settings.ttsRate, settings.ttsEnabled)
                return@launch
            }
            val maxSteps = settings.maxStepsPerTask
            var lastActionSig = ""
            var repeatCount = 0

            for (step in 1..maxSteps) {
                if (pauseRequested) {
                    setState(AgentLifecycleState.PAUSED, "Paused. Tap mic to continue.")
                    return@launch
                }

                val service = SkydiveAccessibilityService.instance
                if (service == null) {
                    setState(AgentLifecycleState.ERROR, "Accessibility service disconnected")
                    return@launch
                }

                _uiState.value = _uiState.value.copy(currentStep = step)
                setState(AgentLifecycleState.OBSERVING, "Reading screen (step $step/$maxSteps)...")

                val currentSettings = settingsRepo.settings.value
                val screenshot = if (currentSettings.perceptionMode != PerceptionMode.UI_TREE_ONLY) {
                    captureManager.grabJpegBase64(
                        maxSidePx = currentSettings.maxImageDimension,
                        qualityPercent = currentSettings.jpegQuality
                    )
                } else null

                val screen = service.captureUiSnapshot(screenshotBase64 = screenshot)

                val steering = steeringQueue
                steeringQueue = null

                setState(AgentLifecycleState.THINKING, "Thinking (${llm.providerName})...")
                val startedAt = System.currentTimeMillis()
                val plan = runCatching {
                    llm.planNextAction(
                        userGoal = goal,
                        screen = screen,
                        history = history,
                        stepNumber = step,
                        maxSteps = maxSteps,
                        agentMode = currentSettings.agentMode,
                        perceptionMode = currentSettings.perceptionMode,
                        steeringNote = steering
                    )
                }.getOrElse { err ->
                    val errMsg = err.message ?: "Model request failed"
                    logRepo.add(
                        ActivityLogEntry(
                            stepNumber = step,
                            appPackage = screen.packageName,
                            voiceTranscript = if (step == 1) goal else "",
                            actionVerb = "error",
                            actionDetail = errMsg,
                            status = LogStatus.ERROR,
                            hadScreenshot = screenshot != null,
                            latencyMs = System.currentTimeMillis() - startedAt
                        )
                    )
                    setState(AgentLifecycleState.ERROR, errMsg.take(90))
                    voiceOutput.speakAndAwait("Sorry, I hit an error: ${errMsg.take(100)}", currentSettings.ttsRate, currentSettings.ttsEnabled)
                    return@launch
                }

                val latency = System.currentTimeMillis() - startedAt

                // Prevent infinite identical loops
                val sig = "${plan.action.verb}:${plan.action.describe()}"
                if (sig == lastActionSig) {
                    repeatCount++
                    if (repeatCount >= 3) {
                        val stopMsg = "Stopped after repeating the same action 3 times."
                        setState(AgentLifecycleState.IDLE, stopMsg)
                        voiceOutput.speakAndAwait(stopMsg, currentSettings.ttsRate, currentSettings.ttsEnabled)
                        return@launch
                    }
                } else {
                    lastActionSig = sig
                    repeatCount = 0
                }

                // In GUIDE mode, never let the model dispatch mutating gestures
                if (currentSettings.agentMode == AgentMode.GUIDE &&
                    plan.action !is AgentAction.PointGuide &&
                    plan.action !is AgentAction.ArrowGuide &&
                    plan.action !is AgentAction.Screenshot &&
                    plan.action !is AgentAction.Done &&
                    plan.action !is AgentAction.Hangup &&
                    plan.action !is AgentAction.AskUser &&
                    plan.action !is AgentAction.Wait
                ) {
                    val blockedMsg = "Guide mode blocked direct action: ${plan.action.describe()}"
                    logRepo.add(
                        ActivityLogEntry(
                            stepNumber = step,
                            appPackage = screen.packageName,
                            actionVerb = plan.action.verb,
                            actionDetail = blockedMsg,
                            thought = plan.thought,
                            status = LogStatus.BLOCKED,
                            latencyMs = latency
                        )
                    )
                    history += "Skipped mutating action in Guide mode; use 'point' or 'arrow' instead."
                    continue
                }

                // Guardian-style local safety evaluation
                val verdict = SafetyGuard.evaluate(
                    plan = plan,
                    screen = screen,
                    safetyMode = currentSettings.safetyMode,
                    blockedPackages = currentSettings.blockedPackages
                )

                if (verdict.isBlocked) {
                    logRepo.add(
                        ActivityLogEntry(
                            stepNumber = step,
                            appPackage = screen.packageName,
                            actionVerb = plan.action.verb,
                            actionDetail = plan.action.describe(),
                            thought = plan.thought,
                            status = LogStatus.BLOCKED,
                            safetyReason = verdict.reason,
                            hadScreenshot = screenshot != null,
                            latencyMs = latency
                        )
                    )
                    setState(AgentLifecycleState.PAUSED, verdict.reason.take(90))
                    voiceOutput.speakAndAwait(verdict.reason, currentSettings.ttsRate, currentSettings.ttsEnabled)
                    return@launch
                }

                if (verdict.needsConfirmation) {
                    val deferred = CompletableDeferred<Boolean>()
                    pendingConfirmation = deferred
                    val confirmAct = plan.action as? AgentAction.ConfirmPause
                    val timeoutSec = when {
                        confirmAct != null -> (confirmAct.durationMs / 1000L).toInt().coerceIn(3, 60)
                        currentSettings.confirmAutoCancelSec > 0 -> currentSettings.confirmAutoCancelSec
                        else -> 0
                    }

                    _uiState.value = _uiState.value.copy(
                        pendingConfirmTitle = verdict.category,
                        pendingConfirmReason = "${plan.action.describe()}\n${verdict.reason}",
                        confirmRemainingSec = if (timeoutSec > 0) timeoutSec else null
                    )
                    setState(AgentLifecycleState.CONFIRMING, "Confirm: ${verdict.category}")
                    overlay.showConfirmCard(verdict.category, verdict.reason, plan.action.describe())
                    voiceOutput.speakAndAwait(
                        "Safety check: ${plan.action.describe()}. Say yes to confirm or cancel to stop.",
                        currentSettings.ttsRate,
                        currentSettings.ttsEnabled
                    )

                    // Optional timed countdown that safely auto-cancels when it expires
                    val timerJob = if (timeoutSec > 0) {
                        scope.launch timer@{
                            for (sec in timeoutSec downTo 1) {
                                if (deferred.isCompleted) return@timer
                                _uiState.value = _uiState.value.copy(confirmRemainingSec = sec)
                                delay(1000L)
                            }
                            if (!deferred.isCompleted) {
                                resolvePendingConfirmation(false, via = "review timer expired")
                            }
                        }
                    } else null

                    val approved = deferred.await()
                    timerJob?.cancel()
                    _uiState.value = _uiState.value.copy(confirmRemainingSec = null)
                    if (!approved) {
                        setState(AgentLifecycleState.IDLE, "Cancelled sensitive action")
                        return@launch
                    }
                    if (confirmAct != null) {
                        history += "User approved review pause: ${confirmAct.message}"
                        continue
                    }
                }

                // Execute action with visual overlay cue
                setState(AgentLifecycleState.ACTING, plan.action.describe())
                val executedOk = executeAction(service, plan.action, currentSettings.speedProfile.postLaunchDelayMs)

                logRepo.add(
                    ActivityLogEntry(
                        stepNumber = step,
                        appPackage = screen.packageName,
                        voiceTranscript = if (step == 1) goal else steering.orEmpty(),
                        actionVerb = plan.action.verb,
                        actionDetail = plan.action.describe(),
                        thought = plan.thought,
                        status = if (executedOk) LogStatus.EXECUTED else LogStatus.ERROR,
                        safetyReason = verdict.reason.ifBlank { null },
                        hadScreenshot = screenshot != null,
                        latencyMs = latency
                    )
                )

                history += "${plan.action.describe()} -> ${if (executedOk) "ok" else "failed"}"

                if (plan.speech.isNotBlank()) {
                    _uiState.value = _uiState.value.copy(lastSpeech = plan.speech)
                    setState(AgentLifecycleState.SPEAKING, plan.speech)
                    voiceOutput.speakAndAwait(plan.speech, currentSettings.ttsRate, currentSettings.ttsEnabled)
                }

                when (val act = plan.action) {
                    is AgentAction.Hangup -> {
                        overlay.clearPointerCues()
                        setState(AgentLifecycleState.IDLE, act.summary)
                        return@launch
                    }
                    is AgentAction.Done -> {
                        setState(AgentLifecycleState.IDLE, act.summary)
                        if (currentSettings.handsFreeContinuous) {
                            delay(350L)
                            setState(AgentLifecycleState.LISTENING, "Listening...")
                            voiceInput.startListening()
                        }
                        return@launch
                    }
                    is AgentAction.AskUser -> {
                        setState(AgentLifecycleState.LISTENING, act.question)
                        voiceOutput.speakAndAwait(act.question, currentSettings.ttsRate, currentSettings.ttsEnabled)
                        voiceInput.startListening()
                        return@launch
                    }
                    is AgentAction.PointGuide, is AgentAction.ArrowGuide -> {
                        delay(1800L)
                    }
                    is AgentAction.Screenshot -> delay(250L)
                    is AgentAction.Wait -> delay(act.durationMs)
                    else -> delay(currentSettings.speedProfile.stepDelayMs)
                }
            }

            val doneMsg = "Reached max steps ($maxSteps). Say continue to keep going."
            setState(AgentLifecycleState.IDLE, doneMsg)
            voiceOutput.speakAndAwait(doneMsg, settings.ttsRate, settings.ttsEnabled)
        }
    }

    private suspend fun executeAction(
        service: SkydiveAccessibilityService,
        action: AgentAction,
        postLaunchDelayMs: Long
    ): Boolean {
        return when (action) {
            is AgentAction.Tap -> {
                overlay.showTapCue(action.x, action.y, action.label)
                service.performTap(action.x, action.y)
            }
            is AgentAction.DoubleTap -> {
                overlay.showTapCue(action.x, action.y, action.label)
                service.performDoubleTap(action.x, action.y)
            }
            is AgentAction.LongPress -> {
                overlay.showTapCue(action.x, action.y, action.label)
                service.performTap(action.x, action.y, action.durationMs)
            }
            is AgentAction.Drag -> {
                overlay.showSwipeCue(action.x1, action.y1, action.x2, action.y2)
                service.performDrag(action.x1, action.y1, action.x2, action.y2, action.durationMs)
            }
            is AgentAction.Swipe -> {
                overlay.showSwipeCue(action.x1, action.y1, action.x2, action.y2)
                service.performSwipe(action.x1, action.y1, action.x2, action.y2, action.durationMs)
            }
            is AgentAction.Scroll -> {
                val (w, h) = service.getScreenMetrics()
                val frac = action.amount / 2f
                when (action.direction) {
                    ScrollDirection.DOWN -> overlay.showSwipeCue(w / 2, (h * (0.5f + frac)).toInt(), w / 2, (h * (0.5f - frac)).toInt())
                    ScrollDirection.UP -> overlay.showSwipeCue(w / 2, (h * (0.5f - frac)).toInt(), w / 2, (h * (0.5f + frac)).toInt())
                    ScrollDirection.RIGHT -> overlay.showSwipeCue((w * (0.5f + frac)).toInt(), h / 2, (w * (0.5f - frac)).toInt(), h / 2)
                    ScrollDirection.LEFT -> overlay.showSwipeCue((w * (0.5f - frac)).toInt(), h / 2, (w * (0.5f + frac)).toInt(), h / 2)
                }
                service.performScroll(action.direction, action.amount)
            }
            is AgentAction.TypeText -> service.performTypeText(action.text, action.nodeIndex, action.clearFirst, action.submit)
            is AgentAction.PasteText -> service.performPaste(action.text, action.nodeIndex)
            is AgentAction.PressKey -> service.performSystemKey(action.key)
            is AgentAction.LaunchApp -> {
                val (ok, _) = AppLauncher.launchByName(context, action.appName)
                if (ok) delay(postLaunchDelayMs)
                ok
            }
            is AgentAction.OpenUrl -> {
                runCatching {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(action.url)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                    delay(postLaunchDelayMs)
                    true
                }.getOrDefault(false)
            }
            is AgentAction.Global -> service.performDeviceGlobalAction(action.globalAction)
            is AgentAction.PointGuide -> {
                overlay.showGuideCue(action.x, action.y, action.radius, action.label, action.explanation)
                true
            }
            is AgentAction.ArrowGuide -> {
                overlay.showGuideArrowCue(action.x1, action.y1, action.x2, action.y2, action.label, action.explanation)
                true
            }
            is AgentAction.ConfirmPause,
            is AgentAction.Screenshot,
            is AgentAction.Wait,
            is AgentAction.AskUser,
            is AgentAction.Done,
            is AgentAction.Hangup -> true
        }
    }

    private fun setState(state: AgentLifecycleState, statusText: String) {
        _uiState.value = _uiState.value.copy(state = state, statusText = statusText)
        syncOverlay()
    }

    private fun syncOverlay() {
        val snap = _uiState.value
        overlay.updateStatus(
            state = snap.state,
            subtitle = snap.statusText,
            mode = settingsRepo.settings.value.agentMode,
            isLiveStreaming = captureManager.hasMediaProjection.value
        )
    }
}
