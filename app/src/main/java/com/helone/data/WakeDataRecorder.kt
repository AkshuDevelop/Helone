package com.helone.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.ToneGenerator
import androidx.core.content.ContextCompat
import com.helone.audio.BluetoothAudioRouter
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

data class RecordingProgress(
    val currentTake: Int,
    val totalTakes: Int,
    val lastRms: Float,
    val inputDevice: String,
    val statusMessage: String
)

data class CandidatePhraseResult(
    val phrase: String,
    val detectedKeyword: String,
    val thresholdUsed: Float,
    val rms: Float,
    val peak: Float,
    val passed: Boolean
)

/**
 * Guided wake-phrase recorder and candidate-phrase tester using the exact same
 * SCO/HFP 16 kHz mono audio path as live riding.
 */
class WakeDataRecorder(
    private val context: Context,
    private val storage: DatasetStorage = DatasetStorage(context)
) {
    private val isRecording = AtomicBoolean(false)

    fun cancel() {
        isRecording.set(false)
    }

    suspend fun recordGuidedTakes(
        phrase: String,
        condition: String,
        totalTakes: Int,
        onProgress: (RecordingProgress) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        if (!hasRecordPermission()) {
            onProgress(RecordingProgress(0, totalTakes, 0f, "None", "Microphone permission missing"))
            return@withContext 0
        }

        isRecording.set(true)
        val router = BluetoothAudioRouter(context)
        var savedCount = 0

        try {
            val scoAcquired = router.acquireCommunicationSco()
            val inputName = router.activeInputDeviceName.value
            onProgress(
                RecordingProgress(
                    0,
                    totalTakes,
                    0f,
                    inputName,
                    if (scoAcquired) "BT SCO active ($inputName)" else "Phone Mic fallback"
                )
            )

            for (take in 1..totalTakes) {
                if (!isRecording.get() || !isActive) break

                playBeep()
                delay(150L)

                onProgress(RecordingProgress(take, totalTakes, 0f, inputName, "Speak '$phrase' now..."))
                val samples = captureFixedWindow(TAKE_DURATION_MS)
                val rms = computeRms(samples)

                if (samples.isNotEmpty()) {
                    storage.saveWakeTake(
                        phrase = phrase,
                        condition = condition,
                        samples = samples,
                        sampleRate = SAMPLE_RATE,
                        inputDevice = inputName,
                        estimatedNoiseRms = rms
                    )
                    savedCount++
                }

                onProgress(
                    RecordingProgress(
                        take,
                        totalTakes,
                        rms,
                        inputName,
                        "Saved take $take/$totalTakes (RMS=${"%.4f".format(rms)})"
                    )
                )

                if (take < totalTakes && isRecording.get()) {
                    delay(INTER_TAKE_PAUSE_MS)
                }
            }
        } finally {
            isRecording.set(false)
            router.releaseCommunicationSco()
            router.release()
        }

        savedCount
    }

    suspend fun testCandidatePhrases(
        phrases: List<String>,
        onStatus: (String) -> Unit
    ): List<CandidatePhraseResult> = withContext(Dispatchers.IO) {
        if (!hasRecordPermission()) {
            onStatus("Microphone permission missing")
            return@withContext emptyList()
        }

        isRecording.set(true)
        val router = BluetoothAudioRouter(context)
        val results = ArrayList<CandidatePhraseResult>()
        val spotter = createSpotterOrNull()

        try {
            router.acquireCommunicationSco()
            for (phrase in phrases) {
                if (!isRecording.get() || !isActive) break
                playBeep()
                delay(250L) // Start recording after beep finishes
                onStatus("Speak '$phrase' now (3.0s)...")

                val rawSamples = captureFixedWindow(3_300L)
                // Discard first 300ms (4800 samples) to guarantee no beep tail
                val samples = if (rawSamples.size > 4_800) rawSamples.copyOfRange(4_800, rawSamples.size) else rawSamples
                val rms = computeRms(samples)
                var peak = 0f
                for (s in samples) {
                    val a = kotlin.math.abs(s / 32768.0f)
                    if (a > peak) peak = a
                }

                if (samples.isNotEmpty()) {
                    storage.saveWakeTake(
                        phrase = "candidate_${phrase}",
                        condition = "candidate_debug",
                        samples = samples,
                        sampleRate = SAMPLE_RATE,
                        inputDevice = router.activeInputDeviceName.value,
                        estimatedNoiseRms = rms
                    )
                }

                val settings = HeloneSettingsStore.settings.value
                val detected = if (spotter != null && samples.isNotEmpty()) {
                    runSpotter(spotter, samples, settings.gainNormBeforeKws)
                } else {
                    ""
                }

                results.add(
                    CandidatePhraseResult(
                        phrase = phrase,
                        detectedKeyword = detected.ifEmpty { "Not detected" },
                        thresholdUsed = settings.stage1Threshold,
                        rms = rms,
                        peak = peak,
                        passed = detected.isNotEmpty()
                    )
                )
                delay(400L)
            }
        } finally {
            isRecording.set(false)
            try {
                spotter?.release()
            } catch (_: Throwable) {
            }
            router.releaseCommunicationSco()
            router.release()
        }

        results
    }

    /**
     * Records a single prompted utterance over the same SCO/HFP 16 kHz path and appends
     * an entry to prompted_takes/manifest.jsonl.
     */
    suspend fun recordPromptedTake(
        promptText: String,
        condition: String,
        durationMs: Long = 3_500L,
        onStatus: (String) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        isRecording.set(true)
        val router = BluetoothAudioRouter(context)
        try {
            onStatus("Opening BT SCO...")
            router.acquireCommunicationSco()
            delay(350L)

            val audioManager = context.getSystemService(AudioManager::class.java)
            val deviceName = audioManager?.communicationDevice?.productName?.toString() ?: "BT_SCO"
            onStatus("Speak now: \"$promptText\"")
            playBeep()
            delay(350L)
            val rawSamples = captureFixedWindow(durationMs + 300L)
            val trimSamples = (SAMPLE_RATE * 300L / 1000L).toInt()
            val samples = if (rawSamples.size > trimSamples) {
                rawSamples.copyOfRange(trimSamples, rawSamples.size)
            } else {
                rawSamples
            }
            val rms = computeRms(samples)
            val file = storage.savePromptedTake(
                promptText = promptText,
                condition = condition,
                samples = samples,
                sampleRate = SAMPLE_RATE,
                inputDevice = deviceName,
                estimatedNoiseRms = rms
            )
            onStatus("Saved ${file.name} (RMS=${"%.4f".format(rms)})")
            Result.success(file)
        } catch (t: Throwable) {
            onStatus("Error: ${t.message}")
            Result.failure(t)
        } finally {
            isRecording.set(false)
            router.releaseCommunicationSco()
            router.release()
        }
    }

    @SuppressLint("MissingPermission")
    private fun captureFixedWindow(durationMs: Long): ShortArray {
        val targetSamples = ((SAMPLE_RATE * durationMs) / 1000L).toInt()
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return ShortArray(0)

        val audioManager = context.getSystemService(AudioManager::class.java)
        val isSco = audioManager?.communicationDevice?.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        val source = if (isSco) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.VOICE_RECOGNITION

        val record = AudioRecord(
            source,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuf, 3200)
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            try {
                record.release()
            } catch (_: Throwable) {
            }
            return ShortArray(0)
        }

        val out = ShortArray(targetSamples)
        var offset = 0
        try {
            record.startRecording()
            while (offset < targetSamples && isRecording.get()) {
                val toRead = minOf(800, targetSamples - offset)
                val read = record.read(out, offset, toRead)
                if (read <= 0) break
                offset += read
            }
        } finally {
            try {
                if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    record.stop()
                }
            } catch (_: Throwable) {
            }
            try {
                record.release()
            } catch (_: Throwable) {
            }
        }

        return if (offset == targetSamples) out else out.copyOf(offset)
    }

    private fun createSpotterOrNull(): KeywordSpotter? {
        return try {
            val files = context.assets.list("models/kws")?.toList().orEmpty()
            val enc = files.firstOrNull { it.startsWith("encoder") && it.endsWith(".onnx") } ?: return null
            val dec = files.firstOrNull { it.startsWith("decoder") && it.endsWith(".onnx") } ?: return null
            val joiner = files.firstOrNull { it.startsWith("joiner") && it.endsWith(".onnx") } ?: return null
            val tokensFile = files.firstOrNull { it == "tokens.txt" } ?: return null
            val keywords = files.firstOrNull { it == "keywords.txt" } ?: return null

            val config = KeywordSpotterConfig().apply {
                featConfig = FeatureConfig().apply {
                    sampleRate = SAMPLE_RATE
                    featureDim = 80
                }
                modelConfig = OnlineModelConfig().apply {
                    transducer = OnlineTransducerModelConfig().apply {
                        encoder = "models/kws/$enc"
                        decoder = "models/kws/$dec"
                        this.joiner = "models/kws/$joiner"
                    }
                    this.tokens = "models/kws/$tokensFile"
                    numThreads = 2
                    provider = "cpu"
                    modelType = "zipformer2"
                }
                val settings = HeloneSettingsStore.settings.value
                keywordsFile = "models/kws/$keywords"
                keywordsScore = settings.stage1KeywordScore
                keywordsThreshold = settings.stage1Threshold
                maxActivePaths = 8
            }
            KeywordSpotter(context.assets, config)
        } catch (_: Throwable) {
            null
        }
    }

    private fun runSpotter(spotter: KeywordSpotter, samples: ShortArray, gainNorm: Boolean): String {
        val floats = FloatArray(samples.size) { samples[it] / 32768.0f }
        if (gainNorm && floats.isNotEmpty()) {
            var peak = 0f
            var sumSq = 0.0
            for (f in floats) {
                val a = kotlin.math.abs(f)
                if (a > peak) peak = a
                sumSq += (f * f).toDouble()
            }
            val rms = kotlin.math.sqrt(sumSq / floats.size).toFloat()
            if (rms > 0.003f && peak > 0.01f) {
                val gain = minOf(0.707f / peak, 10.0f)
                for (i in floats.indices) {
                    floats[i] = (floats[i] * gain).coerceIn(-1.0f, 1.0f)
                }
            }
        }
        val stream = spotter.createStream("")
        return try {
            stream.acceptWaveform(floats, SAMPLE_RATE)
            stream.acceptWaveform(FloatArray(6400), SAMPLE_RATE)
            stream.inputFinished()
            while (spotter.isReady(stream)) {
                spotter.decode(stream)
            }
            spotter.getResult(stream).keyword.trim()
        } finally {
            try {
                stream.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun playBeep() {
        var tg: ToneGenerator? = null
        try {
            tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 90)
        } catch (_: Throwable) {
        } finally {
            try {
                tg?.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun computeRms(samples: ShortArray): Float {
        if (samples.isEmpty()) return 0f
        var sum = 0.0
        for (s in samples) {
            val f = s / 32768.0
            sum += f * f
        }
        return sqrt(sum / samples.size).toFloat()
    }

    private fun hasRecordPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private companion object {
        const val SAMPLE_RATE = 16_000
        const val TAKE_DURATION_MS = 2_000L
        const val INTER_TAKE_PAUSE_MS = 350L
    }
}
