package com.helone.data

import android.content.Context
import com.helone.speech.ModelRegistry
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
    TINYASR
}

enum class AppThemeMode {
    SYSTEM,
    AMOLED_BLACK,
    LIGHT_WHITE
}

enum class AccentPalette {
    BRASS,
    ORANGE,
    EMERALD,
    COBALT,
    MONO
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
    val asrBackend: AsrBackendType = AsrBackendType.TINYASR,
    val activeAsrModelId: String = ModelRegistry.DEFAULT_MODEL_ID,
    val voiceAlwaysSco: Boolean = false,
    val adaptiveSpeedThresholdKmh: Float = 35f,
    val adaptiveParkedIdleMinutes: Int = 3,
    val ttsSpeechRate: Float = 1.0f,
    val spokenConfirmations: Boolean = true,
    val contactMatchThreshold: Float = 0.62f,
    val commandCaptureTimeoutSec: Int = 6,
    val autoReadNotifications: Boolean = false,
    val autoStartOnBtConnect: Boolean = false,
    val highwayVolumeBoost: Boolean = true,
    val disambiguationPrompts: Boolean = true,
    val ttsEnabled: Boolean = true,
    val autoControlEnabled: Boolean = true,
    val onboardingCompleted: Boolean = false,
    val customContactAliases: Map<String, String> = emptyMap(),
    val savedPlaces: Map<String, String> = emptyMap(),
    val customCommandAliases: Map<String, String> = emptyMap(),
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val accentPalette: AccentPalette = AccentPalette.BRASS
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
    private const val KEY_ASR_BACKEND = "asr_backend"
    private const val KEY_ACTIVE_ASR_MODEL_ID = "active_asr_model_id"
    private const val KEY_WAKE_MODE = "wake_mode"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_ACCENT_PALETTE = "accent_palette"
    private const val KEY_GAIN_NORM = "gain_norm_before_kws"
    private const val KEY_ADAPTIVE_SPEED = "adaptive_speed_threshold_kmh"
    private const val KEY_ADAPTIVE_IDLE = "adaptive_parked_idle_minutes"
    private const val KEY_TTS_SPEECH_RATE = "tts_speech_rate"
    private const val KEY_SPOKEN_CONFIRMATIONS = "spoken_confirmations"
    private const val KEY_CONTACT_MATCH_THRESHOLD = "contact_match_threshold"
    private const val KEY_COMMAND_TIMEOUT_SEC = "command_capture_timeout_sec"
    private const val KEY_AUTO_READ_NOTIFICATIONS = "auto_read_notifications"
    private const val KEY_AUTO_START_BT = "auto_start_on_bt_connect"
    private const val KEY_HIGHWAY_VOLUME_BOOST = "highway_volume_boost"
    private const val KEY_DISAMBIGUATION_PROMPTS = "disambiguation_prompts"
    private const val KEY_TTS_ENABLED = "tts_enabled"
    private const val KEY_AUTO_CONTROL_ENABLED = "auto_control_enabled"
    private const val KEY_ONBOARDING_COMPLETED = "onboarding_completed"
    private const val KEY_CUSTOM_CONTACT_ALIASES = "custom_contact_aliases"
    private const val KEY_SAVED_PLACES = "saved_places"
    private const val KEY_CUSTOM_COMMAND_ALIASES = "custom_command_aliases"

    private val LEGACY_MODEL_IDS = setOf(
        "whisper_small_en",
        "zipformer_indian_en",
        "parakeet_tdt",
        "moonshine_v2_small",
        "sensevoice_small"
    )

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
            voiceAlwaysSco = prefs.getBoolean(KEY_VOICE_ALWAYS_SCO, false),
            gainNormBeforeKws = prefs.getBoolean(KEY_GAIN_NORM, true),
            wakeMode = runCatching {
                WakeMode.valueOf(prefs.getString(KEY_WAKE_MODE, WakeMode.VAD_ASR.name) ?: WakeMode.VAD_ASR.name)
            }.getOrDefault(WakeMode.VAD_ASR),
            asrBackend = runCatching {
                val raw = prefs.getString(KEY_ASR_BACKEND, AsrBackendType.TINYASR.name) ?: AsrBackendType.TINYASR.name
                if (raw == "PARAKEET") AsrBackendType.TINYASR else AsrBackendType.valueOf(raw)
            }.getOrDefault(AsrBackendType.TINYASR),
            activeAsrModelId = prefs.getString(KEY_ACTIVE_ASR_MODEL_ID, ModelRegistry.DEFAULT_MODEL_ID)
                ?.takeIf { id ->
                    id !in LEGACY_MODEL_IDS && ModelRegistry.getSpec(id) != null
                }
                ?: ModelRegistry.DEFAULT_MODEL_ID,
            adaptiveSpeedThresholdKmh = prefs.getFloat(KEY_ADAPTIVE_SPEED, 35f).coerceIn(15f, 80f),
            adaptiveParkedIdleMinutes = prefs.getInt(KEY_ADAPTIVE_IDLE, 3).coerceIn(1, 15),
            ttsSpeechRate = prefs.getFloat(KEY_TTS_SPEECH_RATE, 1.0f).coerceIn(0.8f, 1.4f),
            spokenConfirmations = prefs.getBoolean(KEY_SPOKEN_CONFIRMATIONS, true),
            contactMatchThreshold = prefs.getFloat(KEY_CONTACT_MATCH_THRESHOLD, 0.62f).coerceIn(0.45f, 0.85f),
            commandCaptureTimeoutSec = prefs.getInt(KEY_COMMAND_TIMEOUT_SEC, 6).coerceIn(4, 12),
            autoReadNotifications = prefs.getBoolean(KEY_AUTO_READ_NOTIFICATIONS, false),
            autoStartOnBtConnect = prefs.getBoolean(KEY_AUTO_START_BT, false),
            highwayVolumeBoost = prefs.getBoolean(KEY_HIGHWAY_VOLUME_BOOST, true),
            disambiguationPrompts = prefs.getBoolean(KEY_DISAMBIGUATION_PROMPTS, true),
            ttsEnabled = prefs.getBoolean(KEY_TTS_ENABLED, true),
            autoControlEnabled = true,
            onboardingCompleted = prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false),
            customContactAliases = deserializeMap(prefs.getString(KEY_CUSTOM_CONTACT_ALIASES, "")),
            savedPlaces = deserializeMap(prefs.getString(KEY_SAVED_PLACES, "")),
            customCommandAliases = deserializeMap(prefs.getString(KEY_CUSTOM_COMMAND_ALIASES, "")),
            themeMode = runCatching {
                AppThemeMode.valueOf(prefs.getString(KEY_THEME_MODE, AppThemeMode.SYSTEM.name) ?: AppThemeMode.SYSTEM.name)
            }.getOrDefault(AppThemeMode.SYSTEM),
            accentPalette = runCatching {
                AccentPalette.valueOf(prefs.getString(KEY_ACCENT_PALETTE, AccentPalette.BRASS.name) ?: AccentPalette.BRASS.name)
            }.getOrDefault(AccentPalette.BRASS)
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
            .putBoolean(KEY_GAIN_NORM, updated.gainNormBeforeKws)
            .putString(KEY_WAKE_MODE, updated.wakeMode.name)
            .putString(KEY_ASR_BACKEND, updated.asrBackend.name)
            .putString(KEY_ACTIVE_ASR_MODEL_ID, updated.activeAsrModelId)
            .putFloat(KEY_ADAPTIVE_SPEED, updated.adaptiveSpeedThresholdKmh)
            .putInt(KEY_ADAPTIVE_IDLE, updated.adaptiveParkedIdleMinutes)
            .putFloat(KEY_TTS_SPEECH_RATE, updated.ttsSpeechRate)
            .putBoolean(KEY_SPOKEN_CONFIRMATIONS, updated.spokenConfirmations)
            .putFloat(KEY_CONTACT_MATCH_THRESHOLD, updated.contactMatchThreshold)
            .putInt(KEY_COMMAND_TIMEOUT_SEC, updated.commandCaptureTimeoutSec)
            .putBoolean(KEY_AUTO_READ_NOTIFICATIONS, updated.autoReadNotifications)
            .putBoolean(KEY_AUTO_START_BT, updated.autoStartOnBtConnect)
            .putBoolean(KEY_HIGHWAY_VOLUME_BOOST, updated.highwayVolumeBoost)
            .putBoolean(KEY_DISAMBIGUATION_PROMPTS, updated.disambiguationPrompts)
            .putBoolean(KEY_TTS_ENABLED, updated.ttsEnabled)
            .putBoolean(KEY_AUTO_CONTROL_ENABLED, updated.autoControlEnabled)
            .putBoolean(KEY_ONBOARDING_COMPLETED, updated.onboardingCompleted)
            .putString(KEY_CUSTOM_CONTACT_ALIASES, serializeMap(updated.customContactAliases))
            .putString(KEY_SAVED_PLACES, serializeMap(updated.savedPlaces))
            .putString(KEY_CUSTOM_COMMAND_ALIASES, serializeMap(updated.customCommandAliases))
            .putString(KEY_THEME_MODE, updated.themeMode.name)
            .putString(KEY_ACCENT_PALETTE, updated.accentPalette.name)
            .apply()
    }

    fun serializeMap(map: Map<String, String>): String {
        val json = org.json.JSONObject()
        map.entries.forEach { (rawKey, rawValue) ->
            val k = rawKey.trim()
            val v = rawValue.trim()
            if (k.isNotEmpty() && v.isNotEmpty()) {
                json.put(k, v)
            }
        }
        return if (json.length() == 0) "" else json.toString()
    }

    fun deserializeMap(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        val trimmed = raw.trim()
        if (trimmed.startsWith("{")) {
            val parsed = runCatching {
                val json = org.json.JSONObject(trimmed)
                val result = linkedMapOf<String, String>()
                val keys = json.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val k = key.trim()
                    val v = json.optString(key, "").trim()
                    if (k.isNotEmpty() && v.isNotEmpty()) {
                        result[k] = v
                    }
                }
                result
            }.getOrNull()
            if (parsed != null) return parsed
        }
        // Backward-compatible fallback for legacy "key=value\n..." entries
        val result = linkedMapOf<String, String>()
        raw.lineSequence().forEach { line ->
            val idx = line.indexOf('=')
            if (idx > 0) {
                val k = line.substring(0, idx).trim()
                val v = line.substring(idx + 1).trim()
                if (k.isNotEmpty() && v.isNotEmpty()) {
                    result[k] = v
                }
            }
        }
        return result
    }

    fun putSavedPlace(map: Map<String, String>, key: String, value: String): Map<String, String> {
        val k = key.trim()
        val v = value.trim()
        if (k.isEmpty() || v.isEmpty()) return map
        val next = linkedMapOf<String, String>()
        map.forEach { (existingKey, existingValue) ->
            if (!existingKey.trim().equals(k, ignoreCase = true)) {
                next[existingKey] = existingValue
            }
        }
        next[k] = v
        return next
    }

    fun removeSavedPlace(map: Map<String, String>, key: String): Map<String, String> {
        val k = key.trim()
        if (k.isEmpty()) return map
        return map.filterKeys { !it.trim().equals(k, ignoreCase = true) }
    }

    fun findSavedPlace(map: Map<String, String>, key: String): String? {
        val k = key.trim()
        if (k.isEmpty()) return null
        return map.entries
            .firstOrNull { it.key.trim().equals(k, ignoreCase = true) }
            ?.value
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }
}
