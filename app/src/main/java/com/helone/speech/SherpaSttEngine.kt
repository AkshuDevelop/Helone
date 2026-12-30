package com.helone.speech

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import androidx.core.content.ContextCompat
import com.helone.core.AudioPreprocessor
import com.helone.core.SpeechRecognizerEngine
import com.helone.core.SttResult
import com.helone.data.HeloneSettingsStore
import com.k2fsa.sherpa.onnx.EndpointConfig
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * On-device speech-to-text engine backed by Sherpa-ONNX.
 *
 * Automatically selects:
 * - [OfflineRecognizer] with Whisper (`base.en` int8) when `encoder*` + `decoder*` + `tokens.txt`
 *   are present without `joiner*` (best accuracy for Indian-accented English and noisy commands), or
 * - [OnlineRecognizer] with Streaming Zipformer EN when `joiner*.onnx` is present.
 */
class SherpaSttEngine(
    private val context: Context,
    private val preprocessor: AudioPreprocessor
) : SpeechRecognizerEngine {

    private val initMutex = Mutex()
    private val captureMutex = Mutex()
    private val nativeLock = Any()
    private val recordLock = Any()

    private val isCapturing = AtomicBoolean(false)
    private val wasCancelled = AtomicBoolean(false)
    private val inCaptureLoop = AtomicBoolean(false)

    @Volatile
    private var isReleased = false

    private var offlineRecognizer: OfflineRecognizer? = null
    private var onlineRecognizer: OnlineRecognizer? = null
    private var tinyAsrEngine: TinyAsrEngine? = null
    private var activeAudioRecord: AudioRecord? = null

    @Volatile
    override var isInitialized: Boolean = false
        private set

    override suspend fun initialize(): Result<Unit> = initMutex.withLock {
        if (isInitialized && (tinyAsrEngine != null || offlineRecognizer != null || onlineRecognizer != null) && !isReleased) {
            return@withLock Result.success(Unit)
        }

        withContext(Dispatchers.IO) {
            try {
                val activeModelId = runCatching {
                    HeloneSettingsStore.init(context)
                    HeloneSettingsStore.settings.value.activeAsrModelId
                }.getOrDefault(ModelRegistry.DEFAULT_MODEL_ID)

                // Default / TinyASR path: initialize TinyAsrEngine directly instead of Whisper.
                if (activeModelId.isBlank() || activeModelId == ModelRegistry.DEFAULT_MODEL_ID) {
                    val engine = TinyAsrEngine(context)
                    val res = engine.initialize()
                    if (res.isSuccess) {
                        synchronized(nativeLock) {
                            offlineRecognizer?.release()
                            onlineRecognizer?.release()
                            tinyAsrEngine?.release()
                            offlineRecognizer = null
                            onlineRecognizer = null
                            tinyAsrEngine = engine
                            isReleased = false
                            isInitialized = true
                        }
                        Log.i(TAG, "SherpaSttEngine initialized with TinyAsrEngine")
                        return@withContext Result.success(Unit)
                    }
                    Log.w(
                        TAG,
                        "TinyAsrEngine failed to initialize (${res.exceptionOrNull()?.message}); falling back to Sherpa-ONNX"
                    )
                } else {
                    val modelDir = ModelRegistry.getModelDir(context, activeModelId)
                    if (modelDir.exists() && modelDir.isDirectory) {
                        val fsResult = tryInitializeFromDir(modelDir, activeModelId)
                        if (fsResult.isSuccess) {
                            return@withContext fsResult
                        }
                        Log.w(
                            TAG,
                            "Skipping filesystem model '$activeModelId' at ${modelDir.absolutePath}: " +
                                "${fsResult.exceptionOrNull()?.message}; falling back to bundled assets"
                        )
                    }
                }

                val assetFiles = context.assets.list(ASSET_DIR)?.toList().orEmpty()
                if (assetFiles.isEmpty()) {
                    val msg = "No STT model assets found in assets/$ASSET_DIR"
                    Log.w(TAG, msg)
                    return@withContext Result.failure(IllegalStateException(msg))
                }

                val encoderFile = findModelFile(assetFiles, "encoder")
                val decoderFile = findModelFile(assetFiles, "decoder")
                val joinerFile = findModelFile(assetFiles, "joiner")
                val tokensFile = assetFiles.firstOrNull { it.endsWith("tokens.txt") }
                val hotwordsFile = assetFiles.firstOrNull { it == "hotwords.txt" }
                val bpeVocabFile = assetFiles.firstOrNull { it == "bpe.vocab" }

                val missing = buildList {
                    if (encoderFile == null) add("*encoder*.onnx")
                    if (decoderFile == null) add("*decoder*.onnx")
                    if (tokensFile == null) add("*tokens.txt")
                }
                if (missing.isNotEmpty()) {
                    val msg = "Missing STT model files in assets/$ASSET_DIR: ${missing.joinToString(", ")}"
                    Log.w(TAG, msg)
                    return@withContext Result.failure(IllegalStateException(msg))
                }

                if (joinerFile == null) {
                    val config = buildWhisperConfig(
                        encoder = "$ASSET_DIR/${encoderFile!!}",
                        decoder = "$ASSET_DIR/${decoderFile!!}",
                        tokens = "$ASSET_DIR/${tokensFile!!}"
                    )
                    val created = OfflineRecognizer(context.assets, config)
                    synchronized(nativeLock) {
                        offlineRecognizer?.release()
                        onlineRecognizer?.release()
                        onlineRecognizer = null
                        offlineRecognizer = created
                        isReleased = false
                        isInitialized = true
                    }
                    Log.i(TAG, "SherpaSttEngine initialized with Whisper OfflineRecognizer ($encoderFile)")
                } else {
                    val config = buildZipformerConfig(
                        encoder = "$ASSET_DIR/${encoderFile!!}",
                        decoder = "$ASSET_DIR/${decoderFile!!}",
                        joiner = "$ASSET_DIR/$joinerFile",
                        tokens = "$ASSET_DIR/${tokensFile!!}",
                        hotwordsFile = hotwordsFile?.let { "$ASSET_DIR/$it" },
                        bpeVocabFile = bpeVocabFile?.let { "$ASSET_DIR/$it" }
                    )
                    val created = OnlineRecognizer(context.assets, config)
                    synchronized(nativeLock) {
                        offlineRecognizer?.release()
                        onlineRecognizer?.release()
                        offlineRecognizer = null
                        onlineRecognizer = created
                        isReleased = false
                        isInitialized = true
                    }
                    Log.i(TAG, "SherpaSttEngine initialized with Zipformer OnlineRecognizer ($encoderFile)")
                }

                Result.success(Unit)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                isInitialized = false
                Log.e(TAG, "Failed to initialize SherpaSttEngine", t)
                Result.failure(
                    IllegalStateException(
                        "Failed to initialize Sherpa-ONNX STT: ${t.message}",
                        t
                    )
                )
            }
        }
    }

    /**
     * Loads a Sherpa-ONNX model from a filesystem directory (`filesDir/asr_models/<id>/`).
     * Syncs `hotwords.txt` automatically for transducer models before constructing the recognizer.
     * Guards against missing/empty files without crashing native `sherpa-onnx`.
     */
    private fun tryInitializeFromDir(modelDir: File, modelId: String = ""): Result<Unit> {
        if (!modelDir.exists() || !modelDir.isDirectory) {
            val msg = "Model directory does not exist: ${modelDir.absolutePath}"
            Log.w(TAG, msg)
            return Result.failure(IllegalStateException(msg))
        }

        val files = modelDir.listFiles()
            ?.filter { it.isFile && it.length() > 0L }
            ?.map { it.name }
            .orEmpty()
        if (files.isEmpty()) {
            val msg = "No non-empty model files found in ${modelDir.absolutePath}"
            Log.w(TAG, msg)
            return Result.failure(IllegalStateException(msg))
        }

        // NeMo Parakeet TDT-CTC 110M int8 path.
        if (modelId == "parakeet_tdt_ctc_110m") {
            val modelFile = findModelFile(files, "model")
            val tokensFile = files.firstOrNull { it.endsWith("tokens.txt") }
            if (modelFile == null || tokensFile == null) {
                return Result.failure(
                    IllegalStateException("Missing *model*.onnx or tokens.txt in ${modelDir.absolutePath}")
                )
            }
            return try {
                val config = OfflineRecognizerConfig().apply {
                    featConfig = FeatureConfig().apply {
                        sampleRate = SAMPLE_RATE
                        featureDim = FEATURE_DIM
                        dither = 0.0f
                    }
                    modelConfig = OfflineModelConfig().apply {
                        nemo = OfflineNemoEncDecCtcModelConfig().apply {
                            model = File(modelDir, modelFile).absolutePath
                        }
                        tokens = File(modelDir, tokensFile).absolutePath
                        numThreads = WHISPER_NUM_THREADS
                        debug = false
                        provider = "cpu"
                    }
                    decodingMethod = "greedy_search"
                }
                val created = OfflineRecognizer(assetManager = null, config = config)
                synchronized(nativeLock) {
                    offlineRecognizer?.release()
                    onlineRecognizer?.release()
                    tinyAsrEngine?.release()
                    onlineRecognizer = null
                    tinyAsrEngine = null
                    offlineRecognizer = created
                    isReleased = false
                    isInitialized = true
                }
                Log.i(TAG, "SherpaSttEngine initialized from dir with Parakeet CTC ($modelFile)")
                Result.success(Unit)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to initialize Parakeet CTC from ${modelDir.absolutePath}", t)
                Result.failure(t)
            }
        }

        val encoderFile = findModelFile(files, "encoder")
        val decoderFile = findModelFile(files, "decoder")
        val joinerFile = findModelFile(files, "joiner")
        val tokensFile = files.firstOrNull { it.endsWith("tokens.txt") }
        val bpeVocabFile = files.firstOrNull { it == "bpe.vocab" }

        val missing = buildList {
            if (encoderFile == null) add("*encoder*.onnx")
            if (decoderFile == null) add("*decoder*.onnx")
            if (tokensFile == null) add("*tokens.txt")
        }
        if (missing.isNotEmpty()) {
            val msg = "Missing STT model files in ${modelDir.absolutePath}: ${missing.joinToString(", ")}"
            Log.w(TAG, msg)
            return Result.failure(IllegalStateException(msg))
        }

        return try {
            if (joinerFile == null) {
                val config = buildWhisperConfig(
                    encoder = File(modelDir, encoderFile!!).absolutePath,
                    decoder = File(modelDir, decoderFile!!).absolutePath,
                    tokens = File(modelDir, tokensFile!!).absolutePath
                )
                val created = OfflineRecognizer(assetManager = null, config = config)
                synchronized(nativeLock) {
                    offlineRecognizer?.release()
                    onlineRecognizer?.release()
                    onlineRecognizer = null
                    offlineRecognizer = created
                    isReleased = false
                    isInitialized = true
                }
                Log.i(TAG, "SherpaSttEngine initialized from dir with OfflineRecognizer ($encoderFile)")
            } else {
                val syncedHotwordsFile = runCatching {
                    HotwordManager.syncHotwordsFile(
                        context = context,
                        modelDir = modelDir,
                        boost = HotwordManager.DEFAULT_BOOST
                    )
                }.onFailure { t ->
                    Log.w(TAG, "Failed to sync hotwords.txt in ${modelDir.absolutePath}: ${t.message}")
                }.getOrNull()

                val hotwordsPath = syncedHotwordsFile
                    ?.takeIf { it.isFile && it.length() > 0L }
                    ?.absolutePath
                    ?: files.firstOrNull { it == HotwordManager.HOTWORDS_FILE_NAME }
                        ?.let { File(modelDir, it).absolutePath }

                val config = buildZipformerConfig(
                    encoder = File(modelDir, encoderFile!!).absolutePath,
                    decoder = File(modelDir, decoderFile!!).absolutePath,
                    joiner = File(modelDir, joinerFile).absolutePath,
                    tokens = File(modelDir, tokensFile!!).absolutePath,
                    hotwordsFile = hotwordsPath,
                    bpeVocabFile = bpeVocabFile?.let { File(modelDir, it).absolutePath },
                    hotwordsScore = HotwordManager.DEFAULT_BOOST
                )
                val created = OnlineRecognizer(assetManager = null, config = config)
                synchronized(nativeLock) {
                    offlineRecognizer?.release()
                    onlineRecognizer?.release()
                    offlineRecognizer = null
                    onlineRecognizer = created
                    isReleased = false
                    isInitialized = true
                }
                Log.i(TAG, "SherpaSttEngine initialized from dir with transducer OnlineRecognizer ($encoderFile)")
            }
            Result.success(Unit)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to initialize Sherpa-ONNX model from ${modelDir.absolutePath}", t)
            Result.failure(t)
        }
    }

    override suspend fun captureAndRecognize(
        maxDurationMs: Long,
        silenceTimeoutMs: Long,
        onPartialResult: (String) -> Unit
    ): SttResult = captureMutex.withLock {
        withContext(Dispatchers.IO) {
            val activeTiny = synchronized(nativeLock) { tinyAsrEngine }
            val activeOffline = synchronized(nativeLock) { offlineRecognizer }
            val activeOnline = synchronized(nativeLock) { onlineRecognizer }
            if (!isInitialized || isReleased || (activeTiny == null && activeOffline == null && activeOnline == null)) {
                Log.w(TAG, "captureAndRecognize() aborted: SherpaSttEngine is not initialized")
                return@withContext SttResult(text = "", durationMs = 0L, timedOut = false)
            }
            if (!hasRecordAudioPermission()) {
                Log.e(TAG, "captureAndRecognize() aborted: RECORD_AUDIO permission not granted")
                return@withContext SttResult(text = "", durationMs = 0L, timedOut = false)
            }

            if (activeTiny != null) {
                captureWithTinyAsr(activeTiny, maxDurationMs, silenceTimeoutMs, onPartialResult)
            } else if (activeOffline != null) {
                captureWithWhisper(activeOffline, maxDurationMs, silenceTimeoutMs, onPartialResult)
            } else {
                captureWithZipformer(activeOnline!!, maxDurationMs, silenceTimeoutMs, onPartialResult)
            }
        }
    }

    private suspend fun captureWithTinyAsr(
        activeTiny: TinyAsrEngine,
        maxDurationMs: Long,
        silenceTimeoutMs: Long,
        onPartialResult: (String) -> Unit
    ): SttResult {
        wasCancelled.set(false)
        isCapturing.set(true)

        val job = currentCoroutineContext()[Job]
        val cancelHandle = job?.invokeOnCompletion { cause ->
            if (cause != null) {
                isCapturing.set(false)
                stopActiveAudioRecord()
            }
        }

        val startTimeNs = System.nanoTime()
        var timedOut = false
        var finalText = ""
        val capturedChunks = ArrayList<FloatArray>(128)
        var totalSamples = 0
        var hasDetectedSpeech = false
        inCaptureLoop.set(true)

        try {
            if (maxDurationMs <= 0L) {
                return SttResult(text = "", durationMs = 0L, timedOut = true)
            }
            val record = createAudioRecord()
                ?: return SttResult(text = "", durationMs = 0L, timedOut = false)

            val attached = synchronized(recordLock) {
                if (isCapturing.get() && !isReleased) {
                    activeAudioRecord = record
                    true
                } else {
                    false
                }
            }
            if (!attached) {
                try {
                    record.release()
                } catch (_: Throwable) {
                }
                return SttResult(text = "", durationMs = 0L, timedOut = false)
            }

            preprocessor.reset()
            try {
                record.startRecording()
            } catch (e: IllegalStateException) {
                Log.e(TAG, "AudioRecord.startRecording() failed in TinyASR STT", e)
                return SttResult(text = "", durationMs = 0L, timedOut = false)
            }

            onPartialResult("Listening...")
            val shortBuffer = ShortArray(FRAME_SAMPLES)
            var lastSpeechActivityMs = 0L

            while (isCapturing.get() && currentCoroutineContext().isActive) {
                val nowBeforeReadMs = elapsedMillisSince(startTimeNs)
                if (nowBeforeReadMs >= maxDurationMs) {
                    timedOut = true
                    break
                }
                val readCount = record.read(shortBuffer, 0, shortBuffer.size)
                if (readCount < 0) {
                    if (isCapturing.get() && !wasCancelled.get()) {
                        Log.w(TAG, "AudioRecord.read() error in TinyASR STT: $readCount")
                    }
                    break
                }
                if (readCount == 0) continue

                val floatFrame = pcmToNormalizedFloats(shortBuffer, readCount)
                val processedFrame = preprocessor.process(floatFrame, SAMPLE_RATE)
                capturedChunks.add(processedFrame)
                totalSamples += processedFrame.size

                val frameRms = computeRms(processedFrame)
                val nowMs = elapsedMillisSince(startTimeNs)
                if (frameRms >= SPEECH_RMS_THRESHOLD) {
                    if (!hasDetectedSpeech) {
                        hasDetectedSpeech = true
                        onPartialResult("Hearing speech...")
                    }
                    lastSpeechActivityMs = nowMs
                }
                if (nowMs >= maxDurationMs) {
                    timedOut = true
                    break
                }
                if (silenceTimeoutMs > 0L &&
                    hasDetectedSpeech &&
                    (nowMs - lastSpeechActivityMs) >= silenceTimeoutMs
                ) {
                    break
                }
            }

            currentCoroutineContext().ensureActive()
            releaseActiveAudioRecord()

            if (!wasCancelled.get() && !isReleased && totalSamples > 0 && hasDetectedSpeech) {
                onPartialResult("Transcribing...")
                val merged = FloatArray(totalSamples)
                var offset = 0
                for (chunk in capturedChunks) {
                    chunk.copyInto(merged, destinationOffset = offset)
                    offset += chunk.size
                }
                finalText = activeTiny.transcribe(merged, SAMPLE_RATE)
                if (finalText.isNotEmpty()) {
                    onPartialResult(finalText)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "Unexpected error during TinyASR STT capture", t)
        } finally {
            isCapturing.set(false)
            inCaptureLoop.set(false)
            cancelHandle?.dispose()
            releaseActiveAudioRecord()
        }

        val totalDurationMs = elapsedMillisSince(startTimeNs)
        return if (wasCancelled.get()) {
            SttResult(text = "", durationMs = totalDurationMs, timedOut = false)
        } else {
            SttResult(text = finalText, durationMs = totalDurationMs, timedOut = timedOut)
        }
    }

    private suspend fun captureWithWhisper(
        activeRecognizer: OfflineRecognizer,
        maxDurationMs: Long,
        silenceTimeoutMs: Long,
        onPartialResult: (String) -> Unit
    ): SttResult {
        wasCancelled.set(false)
        isCapturing.set(true)

        val job = currentCoroutineContext()[Job]
        val cancelHandle = job?.invokeOnCompletion { cause ->
            if (cause != null) {
                isCapturing.set(false)
                stopActiveAudioRecord()
            }
        }

        val startTimeNs = System.nanoTime()
        var timedOut = false
        var finalText = ""
        val capturedChunks = ArrayList<FloatArray>(128)
        var totalSamples = 0
        var hasDetectedSpeech = false
        inCaptureLoop.set(true)

        try {
            if (maxDurationMs <= 0L) {
                return SttResult(text = "", durationMs = 0L, timedOut = true)
            }

            val record = createAudioRecord()
                ?: return SttResult(text = "", durationMs = 0L, timedOut = false)

            val attached = synchronized(recordLock) {
                if (isCapturing.get() && !isReleased) {
                    activeAudioRecord = record
                    true
                } else {
                    false
                }
            }
            if (!attached) {
                try {
                    record.release()
                } catch (_: Throwable) {
                }
                return SttResult(text = "", durationMs = 0L, timedOut = false)
            }

            preprocessor.reset()
            try {
                record.startRecording()
            } catch (e: IllegalStateException) {
                Log.e(TAG, "AudioRecord.startRecording() failed in Whisper STT", e)
                return SttResult(text = "", durationMs = 0L, timedOut = false)
            }

            onPartialResult("Listening...")

            val shortBuffer = ShortArray(FRAME_SAMPLES)
            var lastSpeechActivityMs = 0L

            while (isCapturing.get() && currentCoroutineContext().isActive) {
                val nowBeforeReadMs = elapsedMillisSince(startTimeNs)
                if (nowBeforeReadMs >= maxDurationMs) {
                    timedOut = true
                    break
                }

                val readCount = record.read(shortBuffer, 0, shortBuffer.size)
                if (readCount < 0) {
                    if (isCapturing.get() && !wasCancelled.get()) {
                        Log.w(TAG, "AudioRecord.read() error in Whisper STT: $readCount")
                    }
                    break
                }
                if (readCount == 0) {
                    continue
                }

                val floatFrame = pcmToNormalizedFloats(shortBuffer, readCount)
                val processedFrame = preprocessor.process(floatFrame, SAMPLE_RATE)
                capturedChunks.add(processedFrame)
                totalSamples += processedFrame.size

                val frameRms = computeRms(processedFrame)
                val nowMs = elapsedMillisSince(startTimeNs)

                if (frameRms >= SPEECH_RMS_THRESHOLD) {
                    if (!hasDetectedSpeech) {
                        hasDetectedSpeech = true
                        onPartialResult("Hearing speech...")
                    }
                    lastSpeechActivityMs = nowMs
                }

                if (nowMs >= maxDurationMs) {
                    timedOut = true
                    break
                }
                if (silenceTimeoutMs > 0L &&
                    hasDetectedSpeech &&
                    (nowMs - lastSpeechActivityMs) >= silenceTimeoutMs
                ) {
                    break
                }
            }

            currentCoroutineContext().ensureActive()
            releaseActiveAudioRecord()

            if (!wasCancelled.get() && !isReleased && totalSamples > 0 && hasDetectedSpeech) {
                onPartialResult("Transcribing...")
                val merged = FloatArray(totalSamples)
                var offset = 0
                for (chunk in capturedChunks) {
                    chunk.copyInto(merged, destinationOffset = offset)
                    offset += chunk.size
                }
                val padded = AudioPaddingUtils.padWithSilence(
                    samples = merged,
                    sampleRateHz = SAMPLE_RATE,
                    padMs = AudioPaddingUtils.DEFAULT_PAD_MS
                )

                val rawText = synchronized(nativeLock) {
                    val rec = offlineRecognizer
                    if (rec == null || isReleased) {
                        ""
                    } else {
                        val stream = rec.createStream()
                        try {
                            stream.acceptWaveform(padded, SAMPLE_RATE)
                            rec.decode(stream)
                            rec.getResult(stream).text
                        } finally {
                            try {
                                stream.release()
                            } catch (_: Throwable) {
                            }
                        }
                    }
                }

                finalText = cleanWhisperTranscript(rawText)
                if (finalText.isNotEmpty()) {
                    onPartialResult(finalText)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "Unexpected error during Whisper STT capture", t)
        } finally {
            isCapturing.set(false)
            inCaptureLoop.set(false)
            cancelHandle?.dispose()
            releaseActiveAudioRecord()
        }

        val totalDurationMs = elapsedMillisSince(startTimeNs)
        return if (wasCancelled.get()) {
            SttResult(text = "", durationMs = totalDurationMs, timedOut = false)
        } else {
            SttResult(text = finalText, durationMs = totalDurationMs, timedOut = timedOut)
        }
    }

    private suspend fun captureWithZipformer(
        activeRecognizer: OnlineRecognizer,
        maxDurationMs: Long,
        silenceTimeoutMs: Long,
        onPartialResult: (String) -> Unit
    ): SttResult {
        wasCancelled.set(false)
        isCapturing.set(true)

        val job = currentCoroutineContext()[Job]
        val cancelHandle = job?.invokeOnCompletion { cause ->
            if (cause != null) {
                isCapturing.set(false)
                stopActiveAudioRecord()
            }
        }

        var stream: OnlineStream? = null
        val startTimeNs = System.nanoTime()
        var timedOut = false
        var lastPartialText = ""
        var finalText = ""
        inCaptureLoop.set(true)

        try {
            val createdStream = synchronized(nativeLock) {
                if (!isReleased && isCapturing.get()) activeRecognizer.createStream("") else null
            } ?: return SttResult(text = "", durationMs = 0L, timedOut = false)
            stream = createdStream

            if (maxDurationMs <= 0L) {
                return SttResult(text = "", durationMs = 0L, timedOut = true)
            }

            val record = createAudioRecord()
                ?: return SttResult(text = "", durationMs = 0L, timedOut = false)

            val attached = synchronized(recordLock) {
                if (isCapturing.get() && !isReleased) {
                    activeAudioRecord = record
                    true
                } else {
                    false
                }
            }
            if (!attached) {
                try {
                    record.release()
                } catch (_: Throwable) {
                }
                return SttResult(text = "", durationMs = 0L, timedOut = false)
            }

            preprocessor.reset()
            try {
                record.startRecording()
            } catch (e: IllegalStateException) {
                Log.e(TAG, "AudioRecord.startRecording() failed in Zipformer STT", e)
                return SttResult(text = "", durationMs = 0L, timedOut = false)
            }

            val shortBuffer = ShortArray(FRAME_SAMPLES)
            var hasDetectedSpeech = false
            var lastSpeechActivityMs = 0L

            while (isCapturing.get() && currentCoroutineContext().isActive) {
                val nowBeforeReadMs = elapsedMillisSince(startTimeNs)
                if (nowBeforeReadMs >= maxDurationMs) {
                    timedOut = true
                    break
                }

                val readCount = record.read(shortBuffer, 0, shortBuffer.size)
                if (readCount < 0) {
                    if (isCapturing.get() && !wasCancelled.get()) {
                        Log.w(TAG, "AudioRecord.read() error in STT: $readCount")
                    }
                    break
                }
                if (readCount == 0) {
                    continue
                }

                val floatFrame = pcmToNormalizedFloats(shortBuffer, readCount)
                val processedFrame = preprocessor.process(floatFrame, SAMPLE_RATE)
                val frameRms = computeRms(processedFrame)
                val nowMs = elapsedMillisSince(startTimeNs)

                var decodedText = ""
                var endpointDetected = false

                synchronized(nativeLock) {
                    val rec = onlineRecognizer
                    if (rec != null && !isReleased) {
                        createdStream.acceptWaveform(processedFrame, SAMPLE_RATE)
                        while (rec.isReady(createdStream)) {
                            rec.decode(createdStream)
                        }
                        decodedText = rec.getResult(createdStream).text.trim()
                        endpointDetected = rec.isEndpoint(createdStream)
                    }
                }

                if (decodedText.isNotEmpty() && decodedText != lastPartialText) {
                    lastPartialText = decodedText
                    hasDetectedSpeech = true
                    lastSpeechActivityMs = nowMs
                    onPartialResult(decodedText)
                } else if (frameRms >= SPEECH_RMS_THRESHOLD) {
                    hasDetectedSpeech = true
                    lastSpeechActivityMs = nowMs
                }

                if (endpointDetected) break
                if (nowMs >= maxDurationMs) {
                    timedOut = true
                    break
                }
                if (silenceTimeoutMs > 0L &&
                    hasDetectedSpeech &&
                    (nowMs - lastSpeechActivityMs) >= silenceTimeoutMs
                ) {
                    break
                }
            }

            currentCoroutineContext().ensureActive()

            if (!wasCancelled.get() && !isReleased) {
                finalText = drainOnlineRecognizer(createdStream)
                if (finalText.isNotEmpty() && finalText != lastPartialText) {
                    onPartialResult(finalText)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "Unexpected error during Zipformer STT capture", t)
        } finally {
            isCapturing.set(false)
            inCaptureLoop.set(false)
            cancelHandle?.dispose()
            releaseActiveAudioRecord()
            try {
                stream?.release()
            } catch (_: Throwable) {
            }
        }

        val totalDurationMs = elapsedMillisSince(startTimeNs)
        return if (wasCancelled.get()) {
            SttResult(text = "", durationMs = totalDurationMs, timedOut = false)
        } else {
            SttResult(
                text = finalText.ifEmpty { lastPartialText },
                durationMs = totalDurationMs,
                timedOut = timedOut
            )
        }
    }

    override fun cancelCapture() {
        wasCancelled.set(true)
        isCapturing.set(false)
        stopActiveAudioRecord()
    }

    override fun release() {
        isReleased = true
        isInitialized = false
        wasCancelled.set(true)
        isCapturing.set(false)
        stopActiveAudioRecord()
        if (!inCaptureLoop.get()) {
            releaseActiveAudioRecord()
        }

        synchronized(nativeLock) {
            try {
                tinyAsrEngine?.release()
            } catch (_: Throwable) {
            }
            try {
                offlineRecognizer?.release()
            } catch (_: Throwable) {
            }
            try {
                onlineRecognizer?.release()
            } catch (_: Throwable) {
            }
            tinyAsrEngine = null
            offlineRecognizer = null
            onlineRecognizer = null
        }
    }

    private fun drainOnlineRecognizer(stream: OnlineStream): String {
        synchronized(nativeLock) {
            val activeRecognizer = onlineRecognizer ?: return ""
            if (isReleased) return ""
            stream.inputFinished()
            while (activeRecognizer.isReady(stream)) {
                activeRecognizer.decode(stream)
            }
            return activeRecognizer.getResult(stream).text.trim()
        }
    }

    private fun buildWhisperConfig(
        encoder: String,
        decoder: String,
        tokens: String
    ): OfflineRecognizerConfig {
        val featureConfig = FeatureConfig().apply {
            sampleRate = SAMPLE_RATE
            featureDim = FEATURE_DIM
            dither = 0.0f
        }
        val whisperConfig = OfflineWhisperModelConfig().apply {
            this.encoder = encoder
            this.decoder = decoder
            language = "en"
            task = "transcribe"
            tailPaddings = 800
        }
        val modelConfig = OfflineModelConfig().apply {
            whisper = whisperConfig
            this.tokens = tokens
            numThreads = WHISPER_NUM_THREADS
            debug = false
            provider = "cpu"
        }
        return OfflineRecognizerConfig().apply {
            featConfig = featureConfig
            this.modelConfig = modelConfig
            decodingMethod = "greedy_search"
        }
    }

    private fun buildZipformerConfig(
        encoder: String,
        decoder: String,
        joiner: String,
        tokens: String,
        hotwordsFile: String?,
        bpeVocabFile: String?,
        hotwordsScore: Float = HOTWORDS_SCORE
    ): OnlineRecognizerConfig {
        val featureConfig = FeatureConfig().apply {
            sampleRate = SAMPLE_RATE
            featureDim = FEATURE_DIM
            dither = 0.0f
        }
        val transducerConfig = OnlineTransducerModelConfig().apply {
            this.encoder = encoder
            this.decoder = decoder
            this.joiner = joiner
        }
        val useHotwords = hotwordsFile != null && bpeVocabFile != null
        val modelConfig = OnlineModelConfig().apply {
            transducer = transducerConfig
            this.tokens = tokens
            numThreads = ZIPFORMER_NUM_THREADS
            debug = false
            provider = "cpu"
            if (useHotwords) {
                modelingUnit = "bpe"
                bpeVocab = bpeVocabFile
            }
        }
        return OnlineRecognizerConfig().apply {
            featConfig = featureConfig
            this.modelConfig = modelConfig
            endpointConfig = EndpointConfig()
            enableEndpoint = true
            decodingMethod = if (useHotwords) "modified_beam_search" else "greedy_search"
            maxActivePaths = MAX_ACTIVE_PATHS
            if (useHotwords) {
                this.hotwordsFile = hotwordsFile
                this.hotwordsScore = hotwordsScore
            }
        }
    }

    private fun cleanWhisperTranscript(raw: String): String {
        return raw
            .replace(WHISPER_TAG_REGEX, " ")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
    }

    private fun findModelFile(files: List<String>, keyword: String): String? {
        val matches = files.filter { it.contains(keyword) && it.endsWith(".onnx") }
        return matches.firstOrNull { it.contains("int8") } ?: matches.firstOrNull()
    }

    private fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(): AudioRecord? {
        val minBufBytes = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBufBytes <= 0) {
            Log.e(TAG, "AudioRecord.getMinBufferSize() returned invalid size: $minBufBytes")
            return null
        }
        val bufferSizeBytes = maxOf(minBufBytes, FRAME_SAMPLES * Short.SIZE_BYTES * 4)
        val audioManager = context.getSystemService(AudioManager::class.java)
        val isScoActive = audioManager?.communicationDevice?.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        val audioSource = if (isScoActive) {
            MediaRecorder.AudioSource.VOICE_COMMUNICATION
        } else {
            MediaRecorder.AudioSource.VOICE_RECOGNITION
        }
        val record = AudioRecord(
            audioSource,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferSizeBytes
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            Log.e(TAG, "AudioRecord failed to initialize (state=${record.state})")
            try {
                record.release()
            } catch (_: Throwable) {
            }
            return null
        }
        return record
    }

    private fun stopActiveAudioRecord() {
        synchronized(recordLock) {
            activeAudioRecord?.let { record ->
                try {
                    if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        record.stop()
                    }
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun releaseActiveAudioRecord() {
        synchronized(recordLock) {
            val record = activeAudioRecord ?: return
            activeAudioRecord = null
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
    }

    private fun pcmToNormalizedFloats(pcm: ShortArray, count: Int): FloatArray {
        val floats = FloatArray(count)
        for (i in 0 until count) {
            floats[i] = pcm[i] / PCM_16_DIVISOR
        }
        return floats
    }

    private fun computeRms(samples: FloatArray): Float {
        if (samples.isEmpty()) return 0f
        var sumSquares = 0.0
        for (sample in samples) {
            sumSquares += (sample * sample).toDouble()
        }
        return sqrt(sumSquares / samples.size).toFloat()
    }

    private fun elapsedMillisSince(startTimeNs: Long): Long {
        return ((System.nanoTime() - startTimeNs) / 1_000_000L).coerceAtLeast(0L)
    }

    private companion object {
        private const val TAG = "SherpaSttEngine"
        private const val ASSET_DIR = "models/stt"
        private const val SAMPLE_RATE = 16_000
        private const val FEATURE_DIM = 80
        private const val FRAME_SAMPLES = 800
        private const val PCM_16_DIVISOR = 32_768.0f
        private const val WHISPER_NUM_THREADS = 4
        private const val ZIPFORMER_NUM_THREADS = 2
        private const val MAX_ACTIVE_PATHS = 4
        private const val HOTWORDS_SCORE = 2.0f
        private const val SPEECH_RMS_THRESHOLD = 0.004f
        private val WHISPER_TAG_REGEX = Regex("\\[.*?]|\\(.*?\\)")
        private val WHITESPACE_REGEX = Regex("\\s+")
    }
}
