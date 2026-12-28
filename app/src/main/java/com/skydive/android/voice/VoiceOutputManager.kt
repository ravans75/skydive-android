package com.skydive.android.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class VoiceOutputManager(context: Context) {

    private var tts: TextToSpeech? = null
    private var initialized = false
    private val pending = ConcurrentHashMap<String, CompletableDeferred<Unit>>()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            initialized = (status == TextToSpeech.SUCCESS)
            if (initialized) {
                tts?.language = Locale.getDefault()
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _isSpeaking.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        _isSpeaking.value = false
                        utteranceId?.let { pending.remove(it)?.complete(Unit) }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _isSpeaking.value = false
                        utteranceId?.let { pending.remove(it)?.complete(Unit) }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        _isSpeaking.value = false
                        utteranceId?.let { pending.remove(it)?.complete(Unit) }
                    }
                })
            }
        }
    }

    suspend fun speakAndAwait(text: String, rate: Float = 1.05f, enabled: Boolean = true) {
        val clean = text.trim()
        if (!enabled || !initialized || clean.isEmpty()) return
        val engine = tts ?: return

        val utteranceId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<Unit>()
        pending[utteranceId] = deferred

        engine.setSpeechRate(rate.coerceIn(0.6f, 1.8f))
        val result = engine.speak(clean, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (result == TextToSpeech.ERROR) {
            pending.remove(utteranceId)
            return
        }

        // Timeout guard so the agent loop never hangs if TTS callback drops
        val timeoutMs = (clean.length * 110L).coerceIn(2500L, 18000L)
        withTimeoutOrNull(timeoutMs) {
            deferred.await()
        }
        pending.remove(utteranceId)
        _isSpeaking.value = false
    }

    fun stop() {
        runCatching { tts?.stop() }
        pending.values.forEach { it.complete(Unit) }
        pending.clear()
        _isSpeaking.value = false
    }

    fun release() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
        initialized = false
    }
}
