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
import java.io.File

/**
 * Pluggable offline ASR backend interface for TinyASR (default) and Sherpa-ONNX engines.
 */
interface AsrBackend {
    val name: String
    val isInitialized: Boolean
    suspend fun initialize(): Result<Unit>
    suspend fun transcribe(samples: FloatArray, sampleRate: Int = 16_000): String
    fun release()
}

class ParakeetCtcAsrBackend(private val context: Context) : AsrBackend {
    override val name: String = "Parakeet TDT-CTC 110M (int8)"
    private var recognizer: OfflineRecognizer? = null

    @Volatile
    override var isInitialized: Boolean = false
        private set

    override suspend fun initialize(): Result<Unit> = withContext(Dispatchers.IO) {
        if (isInitialized && recognizer != null) return@withContext Result.success(Unit)
        try {
            val modelDir = ModelRegistry.getModelDir(context, "parakeet_tdt_ctc_110m")
            val files = modelDir.listFiles()
                ?.filter { it.isFile && it.length() > 0L }
                ?.map { it.name }
                .orEmpty()
            val modelFile = files.filter { it.contains("model") && it.endsWith(".onnx") }
                .let { matches -> matches.firstOrNull { it.contains("int8") } ?: matches.firstOrNull() }
                ?: return@withContext Result.failure(
                    IllegalStateException("Missing Parakeet *model*.onnx in ${modelDir.absolutePath}")
                )
            val tokensFile = files.firstOrNull { it.endsWith("tokens.txt") }
                ?: return@withContext Result.failure(
                    IllegalStateException("Missing Parakeet tokens.txt in ${modelDir.absolutePath}")
                )

            val config = OfflineRecognizerConfig().apply {
                featConfig = FeatureConfig().apply {
                    sampleRate = 16_000
                    featureDim = 80
                }
                modelConfig = OfflineModelConfig().apply {
                    nemo = OfflineNemoEncDecCtcModelConfig().apply {
                        model = File(modelDir, modelFile).absolutePath
                    }
                    tokens = File(modelDir, tokensFile).absolutePath
                    numThreads = 4
                    provider = "cpu"
                }
                decodingMethod = "greedy_search"
            }
            recognizer = OfflineRecognizer(assetManager = null, config = config)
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
            rec.getResult(stream).text.replace(Regex("\\s+"), " ").trim()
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

class WhisperAsrBackend(private val context: Context) : AsrBackend {
    override val name: String = "Whisper Base EN (int8)"
    private var recognizer: OfflineRecognizer? = null

    @Volatile
    override var isInitialized: Boolean = false
        private set

    override suspend fun initialize(): Result<Unit> = withContext(Dispatchers.IO) {
        if (isInitialized && recognizer != null) return@withContext Result.success(Unit)
        try {
            // Prefer downloaded whisper_base_en directory first.
            val modelDir = ModelRegistry.getModelDir(context, "whisper_base_en")
            val dirFiles = modelDir.listFiles()
                ?.filter { it.isFile && it.length() > 0L }
                ?.map { it.name }
                .orEmpty()
            val dirEnc = dirFiles.firstOrNull { it.contains("encoder") && it.endsWith(".onnx") }
            val dirDec = dirFiles.firstOrNull { it.contains("decoder") && it.endsWith(".onnx") }
            val dirTok = dirFiles.firstOrNull { it.endsWith("tokens.txt") }

            if (dirEnc != null && dirDec != null && dirTok != null) {
                val config = OfflineRecognizerConfig().apply {
                    featConfig = FeatureConfig().apply {
                        sampleRate = 16_000
                        featureDim = 80
                    }
                    modelConfig = OfflineModelConfig().apply {
                        whisper = OfflineWhisperModelConfig().apply {
                            encoder = File(modelDir, dirEnc).absolutePath
                            decoder = File(modelDir, dirDec).absolutePath
                            language = "en"
                            task = "transcribe"
                            tailPaddings = 800
                        }
                        tokens = File(modelDir, dirTok).absolutePath
                        numThreads = 4
                        provider = "cpu"
                    }
                    decodingMethod = "greedy_search"
                }
                recognizer = OfflineRecognizer(assetManager = null, config = config)
                isInitialized = true
                return@withContext Result.success(Unit)
            }

            // Fallback to bundled assets/models/stt if present.
            val files = context.assets.list("models/stt")?.toList().orEmpty()
            val enc = files.firstOrNull { it.contains("encoder") && it.endsWith(".onnx") }
                ?: return@withContext Result.failure(IllegalStateException("Missing Whisper encoder in ${modelDir.absolutePath} or assets/models/stt"))
            val dec = files.firstOrNull { it.contains("decoder") && it.endsWith(".onnx") }
                ?: return@withContext Result.failure(IllegalStateException("Missing Whisper decoder in ${modelDir.absolutePath} or assets/models/stt"))
            val tok = files.firstOrNull { it.endsWith("tokens.txt") }
                ?: return@withContext Result.failure(IllegalStateException("Missing Whisper tokens.txt in ${modelDir.absolutePath} or assets/models/stt"))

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
