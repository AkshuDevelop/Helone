package com.helone.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class WakeMode {
    KWS,
    VAD_ASR,
    BOTH
}

enum class AsrBackendType {
    WHISPER,
    PARAKEET
}

/**
 * Persistent settings for Helone data collection, audio front-end, and two-stage wake pipeline.
 */
data class HeloneSettings(
    val saveRideAudioClips: Boolean = false,
    val recordingTakesCount: Int = 30,
    val dailyStorageCapMb: Int = 500,
    val hpfCutoffHz: Double = 150.0,
    val notchCenterHz: Double = 0.0,
    val denoiserEnabled: Boolean = false,
    val gainNormBeforeKws: Boolean = true,
    val stage1Threshold: Float = 0.001f,
    val stage1KeywordScore: Float = 3.0f,
    val customWakeModelPath: String = "",
    val stage2AcceptThreshold: Float = 0.65f,
    val wakeMode: WakeMode = WakeMode.VAD_ASR,
    val asrBackend: AsrBackendType = AsrBackendType.WHISPER,
    val voiceAlwaysSco: Boolean = false,
    val adaptiveSpeedThresholdKmh: Float = 35f,
    val adaptiveParkedIdleMinutes: Int = 3
)

/**
 * Process-local [StateFlow] store backed by [android.content.SharedPreferences].
 */
object HeloneSettingsStore {
    private const val PREFS_NAME = "helone_settings"
    private const val KEY_SAVE_CLIPS = "save_ride_audio_clips"
    private const val KEY_TAKES_COUNT = "recording_takes_count"
    private const val KEY_DAILY_CAP_MB = "daily_storage_cap_mb"
    private const val KEY_HPF_HZ = "hpf_cutoff_hz"
    private const val KEY_NOTCH_HZ = "notch_center_hz"
    private const val KEY_DENOISER = "denoiser_enabled"
    private const val KEY_STAGE1_THRESH = "stage1_threshold"
    private const val KEY_STAGE1_SCORE = "stage1_keyword_score"
    private const val KEY_CUSTOM_MODEL = "custom_wake_model_path"
    private const val KEY_STAGE2_THRESH = "stage2_accept_threshold"
    private const val KEY_VOICE_ALWAYS_SCO = "voice_always_sco"

    private val _settings = MutableStateFlow(HeloneSettings())
    val settings: StateFlow<HeloneSettings> = _settings.asStateFlow()

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _settings.value = HeloneSettings(
            saveRideAudioClips = prefs.getBoolean(KEY_SAVE_CLIPS, false),
            recordingTakesCount = prefs.getInt(KEY_TAKES_COUNT, 30).coerceIn(1, 200),
            dailyStorageCapMb = prefs.getInt(KEY_DAILY_CAP_MB, 500).coerceIn(50, 5000),
            hpfCutoffHz = prefs.getFloat(KEY_HPF_HZ, 150.0f).toDouble(),
            notchCenterHz = prefs.getFloat(KEY_NOTCH_HZ, 0.0f).toDouble(),
            denoiserEnabled = prefs.getBoolean(KEY_DENOISER, false),
            stage1Threshold = prefs.getFloat(KEY_STAGE1_THRESH, 0.01f),
            stage1KeywordScore = prefs.getFloat(KEY_STAGE1_SCORE, 2.0f),
            customWakeModelPath = prefs.getString(KEY_CUSTOM_MODEL, "") ?: "",
            stage2AcceptThreshold = prefs.getFloat(KEY_STAGE2_THRESH, 0.65f),
            voiceAlwaysSco = prefs.getBoolean(KEY_VOICE_ALWAYS_SCO, false)
        )
        initialized = true
    }

    fun update(context: Context, transform: (HeloneSettings) -> HeloneSettings) {
        init(context)
        val updated = transform(_settings.value)
        _settings.value = updated
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_SAVE_CLIPS, updated.saveRideAudioClips)
            .putInt(KEY_TAKES_COUNT, updated.recordingTakesCount)
            .putInt(KEY_DAILY_CAP_MB, updated.dailyStorageCapMb)
            .putFloat(KEY_HPF_HZ, updated.hpfCutoffHz.toFloat())
            .putFloat(KEY_NOTCH_HZ, updated.notchCenterHz.toFloat())
            .putBoolean(KEY_DENOISER, updated.denoiserEnabled)
            .putFloat(KEY_STAGE1_THRESH, updated.stage1Threshold)
            .putFloat(KEY_STAGE1_SCORE, updated.stage1KeywordScore)
            .putString(KEY_CUSTOM_MODEL, updated.customWakeModelPath)
            .putFloat(KEY_STAGE2_THRESH, updated.stage2AcceptThreshold)
            .putBoolean(KEY_VOICE_ALWAYS_SCO, updated.voiceAlwaysSco)
            .apply()
    }
}
