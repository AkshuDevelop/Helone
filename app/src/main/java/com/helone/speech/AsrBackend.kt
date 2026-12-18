package com.helone.speech

import android.content.Context
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Pluggable offline ASR backend interface for Whisper and Parakeet TDT-CTC 110M.
 */
interface AsrBackend {
    val name: String
    val isInitialized: Boolean
    suspend fun initialize(): Result<Unit>
    suspend fun transcribe(samples: FloatArray, sampleRate: Int = 16_000): String
    fun release()
}

class WhisperAsrBackend(private val context: Context) : AsrBackend {
    override val name: String = "Whisper base.en (int8)"
    private var recognizer: OfflineRecognizer? = null

    @Volatile
    override var isInitialized: Boolean = false
        private set

    override suspend fun initialize(): Result<Unit> = withContext(Dispatchers.IO) {
        if (isInitialized && recognizer != null) return@withContext Result.success(Unit)
        try {
            val files = context.assets.list("models/stt")?.toList().orEmpty()
            val enc = files.firstOrNull { it.contains("encoder") && it.endsWith(".onnx") }
                ?: return@withContext Result.failure(IllegalStateException("Missing Whisper encoder in assets/models/stt"))
            val dec = files.firstOrNull { it.contains("decoder") && it.endsWith(".onnx") }
                ?: return@withContext Result.failure(IllegalStateException("Missing Whisper decoder in assets/models/stt"))
            val tok = files.firstOrNull { it.endsWith("tokens.txt") }
                ?: return@withContext Result.failure(IllegalStateException("Missing Whisper tokens.txt in assets/models/stt"))

            val config = OfflineRecognizerConfig().apply {
                featConfig = FeatureConfig().apply {
                    sampleRate = 16_000
                    featureDim = 80
                }
                modelConfig = OfflineModelConfig().apply {
                    whisper = OfflineWhisperModelConfig().apply {
                        encoder = "models/stt/$enc"
                        decoder = "models/stt/$dec"
                        language = "en"
                        task = "transcribe"
                        tailPaddings = 800
                    }
                    tokens = "models/stt/$tok"
                    numThreads = 4
                    provider = "cpu"
                }
                decodingMethod = "greedy_search"
            }
            recognizer = OfflineRecognizer(context.assets, config)
            isInitialized = true
            Result.success(Unit)
        } catch (t: Throwable) {
            isInitialized = false
            Result.failure(t)
        }
    }

    override suspend fun transcribe(samples: FloatArray, sampleRate: Int): String = withContext(Dispatchers.IO) {
        val rec = recognizer ?: return@withContext ""
        if (samples.isEmpty()) return@withContext ""
        val stream = rec.createStream()
        try {
            stream.acceptWaveform(samples, sampleRate)
            rec.decode(stream)
            rec.getResult(stream).text.replace(Regex("\\[.*?]|\\(.*?\\)"), " ").replace(Regex("\\s+"), " ").trim()
        } finally {
            try {
                stream.release()
            } catch (_: Throwable) {
            }
        }
    }

    override fun release() {
        isInitialized = false
        try {
            recognizer?.release()
        } catch (_: Throwable) {
        }
        recognizer = null
    }
}

class ParakeetAsrBackend(private val context: Context) : AsrBackend {
    override val name: String = "Parakeet TDT-CTC 110M (int8)"
    private var recognizer: OfflineRecognizer? = null

    @Volatile
    override var isInitialized: Boolean = false
        private set

    override suspend fun initialize(): Result<Unit> = withContext(Dispatchers.IO) {
        if (isInitialized && recognizer != null) return@withContext Result.success(Unit)
        try {
            val files = context.assets.list("models/parakeet")?.toList().orEmpty()
            val modelFile = files.firstOrNull { it == "model.int8.onnx" }
                ?: return@withContext Result.failure(IllegalStateException("Missing model.int8.onnx in assets/models/parakeet"))
            val tok = files.firstOrNull { it == "tokens.txt" }
                ?: return@withContext Result.failure(IllegalStateException("Missing tokens.txt in assets/models/parakeet"))

            val config = OfflineRecognizerConfig().apply {
                featConfig = FeatureConfig().apply {
                    sampleRate = 16_000
                    featureDim = 80
                }
                modelConfig = OfflineModelConfig().apply {
                    nemo = OfflineNemoEncDecCtcModelConfig().apply {
                        model = "models/parakeet/$modelFile"
                    }
                    tokens = "models/parakeet/$tok"
                    numThreads = 4
                    provider = "cpu"
                }
                decodingMethod = "greedy_search"
            }
            recognizer = OfflineRecognizer(context.assets, config)
            isInitialized = true
            Result.success(Unit)
        } catch (t: Throwable) {
            isInitialized = false
            Result.failure(t)
        }
    }

    override suspend fun transcribe(samples: FloatArray, sampleRate: Int): String = withContext(Dispatchers.IO) {
        val rec = recognizer ?: return@withContext ""
        if (samples.isEmpty()) return@withContext ""
        val stream = rec.createStream()
        try {
            stream.acceptWaveform(samples, sampleRate)
            rec.decode(stream)
            rec.getResult(stream).text.trim()
        } finally {
            try {
                stream.release()
            } catch (_: Throwable) {
            }
        }
    }

    override fun release() {
        isInitialized = false
        try {
            recognizer?.release()
        } catch (_: Throwable) {
        }
        recognizer = null
    }
}
