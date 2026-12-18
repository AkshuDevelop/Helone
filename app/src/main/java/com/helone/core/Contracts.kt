package com.helone.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Half-duplex lifecycle states of the Helone voice agent.
 */
enum class AgentState {
    IDLE,
    LISTENING_WAKE,
    CAPTURING_CMD,
    PROCESSING,
    SPEAKING_TTS,
    COOLDOWN
}

/**
 * Active ride trigger mode.
 * [WAKE_WORD_SCO] keeps Bluetooth SCO active for hands-free wake word detection.
 * [EARBUD_TAP_HIFI] keeps stereo A2DP active for music until an earbud tap or incoming call.
 */
enum class RideMode {
    WAKE_WORD_SCO,
    EARBUD_TAP_HIFI
}

/**
 * Deterministic intents produced by [CommandInterpreter].
 */
sealed class VoiceIntent {
    data class OpenApp(val packageName: String, val label: String) : VoiceIntent()
    data class CallContact(val query: String) : VoiceIntent()
    data object AnswerCall : VoiceIntent()
    data object DeclineCall : VoiceIntent()
    data object EndCall : VoiceIntent()
    data object NextTrack : VoiceIntent()
    data object PreviousTrack : VoiceIntent()
    data object PlayPauseMedia : VoiceIntent()
    data object PauseMedia : VoiceIntent()
    data object ResumeMedia : VoiceIntent()
    data class SeekRelative(val deltaSeconds: Int) : VoiceIntent()
    data class PlayQuery(val query: String) : VoiceIntent()
    data object StayListening : VoiceIntent()
    data object MusicMode : VoiceIntent()
    data object VolumeUp : VoiceIntent()
    data object VolumeDown : VoiceIntent()
    data object MuteMedia : VoiceIntent()
    data object BatteryStatus : VoiceIntent()
    data object CurrentTime : VoiceIntent()
    data class NavigateTo(val destination: String) : VoiceIntent()
    data object OpenGemini : VoiceIntent()
    data class ToggleFlashlight(val enabled: Boolean) : VoiceIntent()
    data class SetAlarm(val hour: Int, val minute: Int, val label: String = "") : VoiceIntent()
    data object CallbackLastCaller : VoiceIntent()
    data object ReadLastNotification : VoiceIntent()
    data class ReplyMessage(val appHint: String, val text: String) : VoiceIntent()
    data object Cancel : VoiceIntent()
    data object Unknown : VoiceIntent()
}

/**
 * Result from an on-device streaming speech recognition capture window.
 */
data class SttResult(
    val text: String,
    val durationMs: Long,
    val timedOut: Boolean
)

/**
 * Result of executing a [VoiceIntent] on the device.
 */
data class ActionResult(
    val success: Boolean,
    val spokenFeedback: String?,
    val message: String
)

/**
 * Routes communication audio between Bluetooth SCO (OnePlus Nord Buds 3) and phone mic fallback.
 */
interface AudioRouter {
    val isBluetoothScoActive: StateFlow<Boolean>
    val activeInputDeviceName: StateFlow<String>

    /**
     * Requests a Bluetooth SCO communication route (API 31+ setCommunicationDevice).
     * Returns true if Bluetooth SCO was acquired, or false when falling back to phone mic.
     */
    suspend fun acquireCommunicationSco(): Boolean

    /**
     * Releases the communication device via clearCommunicationDevice so A2DP stereo resumes.
     */
    suspend fun releaseCommunicationSco()

    /**
     * Returns true if a Bluetooth SCO/headset communication device is currently available.
     */
    fun isBluetoothHeadsetConnected(): Boolean
}

/**
 * Audio front-end hook for 16 kHz mono float PCM frames.
 * Phase 1 uses a pass-through no-op; Phase 2 plugs in HPF / RNNoise / Silero VAD here.
 */
interface AudioPreprocessor {
    fun process(samples: FloatArray, sampleRate: Int = 16_000): FloatArray
    fun reset() {}
}

/**
 * On-device streaming speech-to-text engine (Sherpa-ONNX Zipformer EN).
 */
interface SpeechRecognizerEngine {
    val isInitialized: Boolean
    suspend fun initialize(): Result<Unit>
    suspend fun captureAndRecognize(
        maxDurationMs: Long = 5_000L,
        silenceTimeoutMs: Long = 1_200L,
        onPartialResult: (String) -> Unit = {}
    ): SttResult
    fun cancelCapture()
    fun release()
}

/**
 * Continuous low-footprint keyword spotter (Sherpa-ONNX KWS).
 */
interface WakeWordEngine {
    val isInitialized: Boolean
    suspend fun initialize(): Result<Unit>
    fun wakeEvents(): Flow<String>
    suspend fun start()
    suspend fun stop()
    fun release()
}

/**
 * Half-duplex spoken feedback engine using navigation guidance audio focus.
 */
interface VoiceFeedback {
    val isSpeaking: StateFlow<Boolean>

    /**
     * Speaks [text], invokes [onCooldownStart] once utterance playback completes,
     * and suspends through the mandatory 250 ms post-TTS cooldown window.
     */
    suspend fun speak(text: String, onCooldownStart: () -> Unit = {})
    fun stop()
    fun release()
}

/**
 * Deterministic NLU parser mapping transcripts to [VoiceIntent].
 */
interface CommandInterpreter {
    fun parse(transcript: String): VoiceIntent
}

/**
 * Executes resolved [VoiceIntent] actions (app launching, call control).
 */
interface DeviceActionRunner {
    suspend fun execute(intent: VoiceIntent): ActionResult
}

/**
 * Shared UI state exposed by [com.helone.service.VoiceAgentForegroundService] to [com.helone.ui.MainActivity].
 */
data class AgentUiState(
    val isServiceRunning: Boolean = false,
    val agentState: AgentState = AgentState.IDLE,
    val rideMode: RideMode = RideMode.WAKE_WORD_SCO,
    val lastTranscript: String = "",
    val lastAction: String = "",
    val btHeadsetConnected: Boolean = false,
    val scoActive: Boolean = false,
    val activeInputDevice: String = "Phone Mic",
    val adaptiveStatus: String = "Earbud Wake SCO",
    val modelStatus: String = "Checking offline models...",
    val logs: List<String> = emptyList()
)

/**
 * Process-local observable state store updated by the foreground service and read by the UI.
 */
object HeloneStateStore {
    private val _uiState = MutableStateFlow(AgentUiState())
    val uiState: StateFlow<AgentUiState> = _uiState.asStateFlow()

    fun update(transform: (AgentUiState) -> AgentUiState) {
        _uiState.update(transform)
    }

    fun appendLog(entry: String) {
        _uiState.update { current ->
            val updated = (listOf(entry) + current.logs).take(30)
            current.copy(logs = updated)
        }
    }
}

/**
 * Frozen Intent actions and extras shared across MainActivity, AgentNotificationListener,
 * and VoiceAgentForegroundService.
 */
object HeloneServiceActions {
    const val ACTION_START_RIDE = "com.helone.action.START_RIDE"
    const val ACTION_STOP_RIDE = "com.helone.action.STOP_RIDE"
    const val ACTION_SET_MODE = "com.helone.action.SET_MODE"
    const val ACTION_TEST_LISTEN = "com.helone.action.TEST_LISTEN"
    const val ACTION_EARBUD_TRIGGER = "com.helone.action.EARBUD_TRIGGER"
    const val ACTION_INCOMING_CALL = "com.helone.action.INCOMING_CALL"
    const val ACTION_CALL_ENDED = "com.helone.action.CALL_ENDED"

    const val EXTRA_RIDE_MODE = "extra_ride_mode"
    const val EXTRA_CALLER_NAME = "extra_caller_name"
}
