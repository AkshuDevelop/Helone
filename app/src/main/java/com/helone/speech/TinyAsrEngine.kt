package com.helone.speech

import android.content.Context
import android.util.Log
import com.helone.data.HeloneSettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * On-device ASR backend powered by Telegram TinyASR (INT4 Rust + ARM NEON/dotprod)
 * via `libhelone_tinyasr.so`.
 *
 * Audio contract: 16 kHz mono float32 PCM in `[-1.0f, 1.0f]` with 250 ms leading &
 * trailing silence padding before inference.
 */
class TinyAsrEngine(
    private val context: Context,
    private val beamWidth: Int = DEFAULT_BEAM_WIDTH,
    private val threads: Int = DEFAULT_THREADS
) : AsrBackend {

    override val name: String = "TinyASR English (INT4 Rust+NEON)"

    @Volatile
    private var nativeHandle: Long = 0L

    @Volatile
    override var isInitialized: Boolean = false
        private set

    override suspend fun initialize(): Result<Unit> = withContext(Dispatchers.IO) {
        if (isInitialized && nativeHandle != 0L) {
            return@withContext Result.success(Unit)
        }
        if (!nativeLibraryLoaded) {
            val err = nativeLoadError ?: UnsatisfiedLinkError("libhelone_tinyasr.so not loaded")
            return@withContext Result.failure(err)
        }

        val modelDir = ModelRegistry.getModelDir(context, MODEL_ID)
        ModelRegistry.ensureExtractedFromAssets(context, MODEL_ID)
        val asrFile = modelDir.listFiles()
            ?.firstOrNull { it.isFile && it.name.endsWith(".tzf") && it.length() > 0L }
            ?: return@withContext Result.failure(
                IllegalStateException("Missing TinyASR .tzf model in ${modelDir.absolutePath}")
            )
        val vadFile = File(modelDir, "silero_vad.onnx")
        if (!vadFile.exists() || vadFile.length() == 0L) {
            return@withContext Result.failure(
                IllegalStateException("Missing silero_vad.onnx in ${modelDir.absolutePath}")
            )
        }

        val handle = try {
            nativeLoad(asrFile.absolutePath, vadFile.absolutePath, threads)
        } catch (t: Throwable) {
            Log.e(TAG, "TinyASR nativeLoad threw", t)
            return@withContext Result.failure(t)
        }

        if (handle == 0L) {
            return@withContext Result.failure(
                IllegalStateException("tinyasr_load_file returned NULL for ${asrFile.name}")
            )
        }

        synchronized(this@TinyAsrEngine) {
            if (nativeHandle != 0L) {
                runCatching { nativeFree(nativeHandle) }
            }
            nativeHandle = handle
            isInitialized = true
        }
        Log.i(TAG, "TinyAsrEngine ready (${asrFile.name}, threads=$threads, beam=$beamWidth)")
        Result.success(Unit)
    }

    override suspend fun transcribe(samples: FloatArray, sampleRate: Int): String =
        withContext(Dispatchers.IO) {
            val handle = nativeHandle
            if (handle == 0L || samples.isEmpty()) return@withContext ""

            val normalized = normalizeForTinyAsr(samples)
            val padded = padWithSilence(normalized, sampleRate, SILENCE_PAD_MS)
            val (ctxTitle, ctxDesc) = buildContextBiasing()
            try {
                nativeTranscribe(
                    handle = handle,
                    pcm = padded,
                    lang = DEFAULT_LANGUAGE,
                    beam = beamWidth,
                    contextTitle = ctxTitle,
                    contextDescription = ctxDesc,
                    contextScore = DEFAULT_CONTEXT_SCORE
                ).trim()
            } catch (t: Throwable) {
                Log.e(TAG, "TinyASR transcribe failed", t)
                ""
            }
        }

    override fun release() {
        synchronized(this) {
            isInitialized = false
            val h = nativeHandle
            nativeHandle = 0L
            if (h != 0L) {
                runCatching { nativeFree(h) }
            }
        }
    }

    private fun buildContextBiasing(): Pair<String, String> {
        val coreTerms = listOf(
            "Hey Helone", "Hey Rider",
            "BitChord", "Mochy", "Mochi", "Google Maps", "Helone", "Gemini"
        )
        val settings = runCatching {
            HeloneSettingsStore.init(context)
            HeloneSettingsStore.settings.value
        }.getOrNull()

        val contactNames = settings?.customContactAliases
            ?.flatMap { (nick, target) -> listOf(nick, target) }
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            .orEmpty()

        val savedPlaces = settings?.savedPlaces
            ?.keys
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            .orEmpty()

        val title = (coreTerms + contactNames).distinct().joinToString(", ")
        val desc = savedPlaces.joinToString(", ")
        return title to desc
    }

    companion object {
        private const val TAG = "TinyAsrEngine"
        const val MODEL_ID = "tinyasr_en"
        const val DEFAULT_LANGUAGE = "en"
        const val DEFAULT_THREADS = 4
        const val DEFAULT_BEAM_WIDTH = 4
        const val DEFAULT_CONTEXT_SCORE = 1.5f
        const val SILENCE_PAD_MS = 250

        @Volatile
        private var nativeLoadError: Throwable? = null

        val nativeLibraryLoaded: Boolean = try {
            System.loadLibrary("helone_tinyasr")
            true
        } catch (t: Throwable) {
            nativeLoadError = t
            Log.w(TAG, "Failed to load libhelone_tinyasr.so: ${t.message}")
            false
        }

        fun getNativeVersion(): Int = if (nativeLibraryLoaded) {
            runCatching { nativeVersion() }.getOrDefault(0)
        } else {
            0
        }

        /**
         * Normalizes quiet mic audio toward ~-3 dBFS peak (0.707f), capped at 8.0x max gain
         * so pure silence/noise floors are not amplified into clipping.
         */
        fun normalizeForTinyAsr(
            samples: FloatArray,
            targetPeak: Float = 0.707f,
            maxGain: Float = 8.0f
        ): FloatArray {
            if (samples.isEmpty()) return samples
            var peak = 0f
            for (s in samples) {
                val a = kotlin.math.abs(s)
                if (a > peak) peak = a
            }
            if (peak < 1e-4f) return samples
            val gain = minOf(targetPeak / peak, maxGain)
            if (gain <= 1.0f && peak <= 1.0f) return samples
            val out = FloatArray(samples.size)
            for (i in samples.indices) {
                out[i] = (samples[i] * gain).coerceIn(-1.0f, 1.0f)
            }
            return out
        }

        /**
         * Pads 16 kHz mono float PCM with [padMs] ms of silence before and after the signal
         * to match TinyASR's optimal decoding window.
         */
        fun padWithSilence(samples: FloatArray, sampleRate: Int, padMs: Int = SILENCE_PAD_MS): FloatArray {
            if (samples.isEmpty() || sampleRate <= 0 || padMs <= 0) return samples
            val padSamples = ((sampleRate.toLong() * padMs) / 1000L).toInt()
            if (padSamples <= 0) return samples
            val out = FloatArray(samples.size + padSamples * 2)
            System.arraycopy(samples, 0, out, padSamples, samples.size)
            // Clamp to [-1.0f, 1.0f]
            for (i in padSamples until padSamples + samples.size) {
                val v = out[i]
                if (v > 1.0f) out[i] = 1.0f
                else if (v < -1.0f) out[i] = -1.0f
            }
            return out
        }

        @JvmStatic
        private external fun nativeVersion(): Int

        @JvmStatic
        private external fun nativeLoad(asrPath: String, vadPath: String, threads: Int): Long

        @JvmStatic
        private external fun nativeFree(handle: Long)

        @JvmStatic
        private external fun nativeTranscribe(
            handle: Long,
            pcm: FloatArray,
            lang: String,
            beam: Int,
            contextTitle: String?,
            contextDescription: String?,
            contextScore: Float
        ): String
    }
}
