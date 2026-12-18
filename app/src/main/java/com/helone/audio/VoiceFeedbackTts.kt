package com.helone.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.helone.core.VoiceFeedback
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Half-duplex spoken feedback engine backed by [TextToSpeech] with navigation guidance
 * audio attributes, transient ducking audio focus, and a mandatory 250 ms post-TTS cooldown.
 */
class VoiceFeedbackTts(private val context: Context) : VoiceFeedback {

    private val appContext = context.applicationContext
    private val audioManager: AudioManager = appContext.getSystemService(AudioManager::class.java)
    private val speakMutex = Mutex()
    private val initDeferred = CompletableDeferred<Boolean>()
    private val isReleased = AtomicBoolean(false)
    private val utteranceCounter = AtomicLong(0L)
    private val activeUtterance = AtomicReference<Pair<String, CompletableDeferred<Unit>>?>(null)

    private val _isSpeaking = MutableStateFlow(false)
    override val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val ttsAudioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val audioFocusRequest: AudioFocusRequest =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(ttsAudioAttributes)
            .setAcceptsDelayedFocusGain(false)
            .build()

    private val utteranceListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit

        override fun onDone(utteranceId: String?) {
            completeUtterance(utteranceId)
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            completeUtterance(utteranceId)
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            completeUtterance(utteranceId)
        }

        override fun onStop(utteranceId: String?, interrupted: Boolean) {
            completeUtterance(utteranceId)
        }
    }

    private var tts: TextToSpeech? = null

    init {
        tts = TextToSpeech(appContext) { status ->
            val engine = tts
            if (status == TextToSpeech.SUCCESS && engine != null && !isReleased.get()) {
                val usResult = engine.setLanguage(Locale.US)
                if (usResult == TextToSpeech.LANG_MISSING_DATA ||
                    usResult == TextToSpeech.LANG_NOT_SUPPORTED
                ) {
                    engine.setLanguage(Locale.ENGLISH)
                }
                engine.setAudioAttributes(ttsAudioAttributes)
                engine.setOnUtteranceProgressListener(utteranceListener)
                initDeferred.complete(true)
            } else {
                initDeferred.complete(false)
            }
        }
    }

    override suspend fun speak(text: String, onCooldownStart: () -> Unit) {
        if (text.isBlank() || isReleased.get()) return

        speakMutex.withLock {
            if (isReleased.get()) return@withLock

            val ready = withTimeoutOrNull(INIT_TIMEOUT_MS) { initDeferred.await() } ?: false
            val engine = tts
            if (!ready || engine == null || isReleased.get()) return@withLock

            _isSpeaking.value = true
            audioManager.requestAudioFocus(audioFocusRequest)

            val utteranceId = "helone_tts_${utteranceCounter.incrementAndGet()}"
            val completion = CompletableDeferred<Unit>()
            activeUtterance.getAndSet(utteranceId to completion)?.second?.complete(Unit)

            try {
                val enqueueStatus = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
                if (enqueueStatus == TextToSpeech.SUCCESS) {
                    withTimeoutOrNull(SPEAK_TIMEOUT_MS) {
                        completion.await()
                    }
                }
            } finally {
                if (completion.isActive) {
                    engine.stop()
                }
                withContext(NonCancellable) {
                    activeUtterance.compareAndSet(utteranceId to completion, null)
                    completion.complete(Unit)

                    if (!isReleased.get()) {
                        onCooldownStart()
                        delay(POST_TTS_COOLDOWN_MS)
                    }

                    audioManager.abandonAudioFocusRequest(audioFocusRequest)
                    _isSpeaking.value = false
                }
            }
        }
    }

    override fun stop() {
        tts?.stop()
        activeUtterance.getAndSet(null)?.second?.complete(Unit)
    }

    override fun release() {
        if (!isReleased.compareAndSet(false, true)) return
        initDeferred.complete(false)
        stop()
        tts?.shutdown()
        tts = null
        audioManager.abandonAudioFocusRequest(audioFocusRequest)
        _isSpeaking.value = false
    }

    private fun completeUtterance(utteranceId: String?) {
        val current = activeUtterance.get() ?: return
        if (utteranceId == null || current.first == utteranceId) {
            if (activeUtterance.compareAndSet(current, null)) {
                current.second.complete(Unit)
            }
        }
    }

    private companion object {
        const val INIT_TIMEOUT_MS = 3_000L
        const val SPEAK_TIMEOUT_MS = 8_000L
        const val POST_TTS_COOLDOWN_MS = 250L
    }
}
