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
import com.helone.core.WakeWordEngine
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Continuous low-footprint on-device wake-word engine backed by Sherpa-ONNX [KeywordSpotter].
 *
 * Captures 16 kHz mono 16-bit PCM audio via [MediaRecorder.AudioSource.VOICE_COMMUNICATION]
 * for Bluetooth SCO / AEC compatibility, routes frames through [AudioPreprocessor], and emits
 * detected wake phrases on [wakeEvents].
 */
class SherpaKwsEngine(
    private val context: Context,
    private val preprocessor: AudioPreprocessor,
    private val wakePhrases: List<String> = listOf("HEY HELONE", "HEY RIDER")
) : WakeWordEngine {

    private val initMutex = Mutex()
    private val lifecycleMutex = Mutex()
    private val nativeLock = Any()
    private val recordLock = Any()

    private val isRunning = AtomicBoolean(false)
    private val inCaptureLoop = AtomicBoolean(false)

    private var spotter: KeywordSpotter? = null
    private var engineScope: CoroutineScope? = null
    private var captureJob: Job? = null
    private var activeAudioRecord: AudioRecord? = null

    private val _wakeEvents = MutableSharedFlow<String>(
        replay = 0,
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    @Volatile
    override var isInitialized: Boolean = false
        private set

    override suspend fun initialize(): Result<Unit> = initMutex.withLock {
        if (isInitialized && spotter != null) {
            return@withLock Result.success(Unit)
        }

        withContext(Dispatchers.IO) {
            try {
                val assetFiles = context.assets.list(ASSET_DIR)?.toList().orEmpty()
                if (assetFiles.isEmpty()) {
                    return@withContext Result.failure(
                        IllegalStateException("No KWS model assets found in assets/$ASSET_DIR")
                    )
                }

                val encoderFile = findModelFile(assetFiles, "encoder")
                val decoderFile = findModelFile(assetFiles, "decoder")
                val joinerFile = findModelFile(assetFiles, "joiner")
                val tokensFile = assetFiles.firstOrNull { it == "tokens.txt" }
                val keywordsFile = assetFiles.firstOrNull { it == "keywords.txt" }

                val missing = buildList {
                    if (encoderFile == null) add("encoder*.onnx")
                    if (decoderFile == null) add("decoder*.onnx")
                    if (joinerFile == null) add("joiner*.onnx")
                    if (tokensFile == null) add("tokens.txt")
                    if (keywordsFile == null) add("keywords.txt")
                }
                if (missing.isNotEmpty()) {
                    return@withContext Result.failure(
                        IllegalStateException(
                            "Missing KWS model files in assets/$ASSET_DIR: ${missing.joinToString(", ")}"
                        )
                    )
                }

                val config = buildSpotterConfig(
                    encoder = "$ASSET_DIR/${encoderFile!!}",
                    decoder = "$ASSET_DIR/${decoderFile!!}",
                    joiner = "$ASSET_DIR/${joinerFile!!}",
                    tokens = "$ASSET_DIR/${tokensFile!!}",
                    keywords = "$ASSET_DIR/${keywordsFile!!}"
                )

                val createdSpotter = KeywordSpotter(context.assets, config)
                synchronized(nativeLock) {
                    spotter?.release()
                    spotter = createdSpotter
                    isInitialized = true
                }
                Log.i(TAG, "SherpaKwsEngine initialized for wake phrases: $wakePhrases")
                Result.success(Unit)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                isInitialized = false
                Log.e(TAG, "Failed to initialize SherpaKwsEngine", t)
                Result.failure(
                    IllegalStateException(
                        "Failed to initialize Sherpa-ONNX KeywordSpotter: ${t.message}",
                        t
                    )
                )
            }
        }
    }

    override fun wakeEvents(): Flow<String> = _wakeEvents.asSharedFlow()

    override suspend fun start() {
        lifecycleMutex.withLock {
            if (!isInitialized || spotter == null) {
                Log.w(TAG, "start() ignored: SherpaKwsEngine is not initialized")
                return
            }
            if (captureJob?.isActive == true && isRunning.get()) {
                return
            }
            if (!hasRecordAudioPermission()) {
                Log.e(TAG, "start() aborted: RECORD_AUDIO permission not granted")
                return
            }

            isRunning.set(true)
            val scope = engineScope ?: CoroutineScope(SupervisorJob() + Dispatchers.IO).also {
                engineScope = it
            }
            captureJob = scope.launch(Dispatchers.IO) {
                runCaptureLoop()
            }
        }
    }

    override suspend fun stop() {
        isRunning.set(false)
        stopActiveAudioRecord()

        val jobToJoin = lifecycleMutex.withLock {
            val job = captureJob
            captureJob = null
            job
        }
        jobToJoin?.cancelAndJoin()
        releaseActiveAudioRecord()
    }

    override fun release() {
        isRunning.set(false)
        isInitialized = false
        stopActiveAudioRecord()

        captureJob?.cancel()
        captureJob = null

        engineScope?.cancel()
        engineScope = null

        if (!inCaptureLoop.get()) {
            releaseActiveAudioRecord()
        }

        synchronized(nativeLock) {
            try {
                spotter?.release()
            } catch (_: Throwable) {
            }
            spotter = null
        }
    }

    private suspend fun runCaptureLoop() {
        var stream: OnlineStream? = null
        val shortBuffer = ShortArray(FRAME_SAMPLES)
        inCaptureLoop.set(true)

        try {
            val createdStream = synchronized(nativeLock) {
                val activeSpotter = spotter
                if (activeSpotter != null && isRunning.get()) {
                    activeSpotter.createStream("")
                } else {
                    null
                }
            } ?: return
            stream = createdStream

            if (!isRunning.get() || !currentCoroutineContext().isActive) {
                return
            }

            val record = createAudioRecord() ?: return
            val attached = synchronized(recordLock) {
                if (isRunning.get()) {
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
                return
            }

            preprocessor.reset()
            try {
                record.startRecording()
            } catch (e: IllegalStateException) {
                Log.e(TAG, "AudioRecord.startRecording() failed in KWS", e)
                return
            }

            while (isRunning.get() && currentCoroutineContext().isActive) {
                val readCount = record.read(shortBuffer, 0, shortBuffer.size)
                if (readCount < 0) {
                    if (isRunning.get()) {
                        Log.w(TAG, "AudioRecord.read() error in KWS: $readCount")
                    }
                    break
                }
                if (readCount == 0) {
                    continue
                }

                val floatFrame = pcmToFloatArray(shortBuffer, readCount)
                val processedFrame = preprocessor.process(floatFrame, SAMPLE_RATE)

                val detectedKeyword = synchronized(nativeLock) {
                    val activeSpotter = spotter
                    if (activeSpotter == null || !isRunning.get()) {
                        null
                    } else {
                        createdStream.acceptWaveform(processedFrame, SAMPLE_RATE)
                        while (activeSpotter.isReady(createdStream)) {
                            activeSpotter.decode(createdStream)
                        }
                        val rawKeyword = activeSpotter.getResult(createdStream).keyword
                        val normalized = normalizeKeyword(rawKeyword)
                        if (normalized.isNotEmpty()) {
                            activeSpotter.reset(createdStream)
                            normalized
                        } else {
                            null
                        }
                    }
                }

                if (detectedKeyword != null) {
                    Log.i(TAG, "Wake keyword detected: $detectedKeyword")
                    _wakeEvents.tryEmit(detectedKeyword)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            if (isRunning.get()) {
                Log.e(TAG, "Unexpected error in KWS capture loop", t)
            }
        } finally {
            inCaptureLoop.set(false)
            releaseActiveAudioRecord()
            try {
                stream?.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun normalizeKeyword(rawKeyword: String): String {
        val cleaned = rawKeyword.replace('_', ' ').trim()
        if (cleaned.isEmpty()) return ""
        return wakePhrases.firstOrNull { it.equals(cleaned, ignoreCase = true) } ?: cleaned
    }

    private fun buildSpotterConfig(
        encoder: String,
        decoder: String,
        joiner: String,
        tokens: String,
        keywords: String
    ): KeywordSpotterConfig {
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
        val onlineModelConfig = OnlineModelConfig().apply {
            transducer = transducerConfig
            this.tokens = tokens
            numThreads = KWS_NUM_THREADS
            debug = false
            provider = "cpu"
            modelType = "zipformer2"
        }
        return KeywordSpotterConfig().apply {
            featConfig = featureConfig
            modelConfig = onlineModelConfig
            maxActivePaths = MAX_ACTIVE_PATHS
            keywordsFile = keywords
            keywordsScore = KEYWORDS_SCORE
            keywordsThreshold = KEYWORDS_THRESHOLD
            numTrailingBlanks = NUM_TRAILING_BLANKS
        }
    }

    private fun findModelFile(files: List<String>, prefix: String): String? {
        val matches = files.filter { it.startsWith(prefix) && it.endsWith(".onnx") }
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

    private fun pcmToFloatArray(pcm: ShortArray, count: Int): FloatArray {
        val floats = FloatArray(count)
        for (i in 0 until count) {
            floats[i] = pcm[i] / PCM_16_DIVISOR
        }
        return floats
    }

    private companion object {
        private const val TAG = "SherpaKwsEngine"
        private const val ASSET_DIR = "models/kws"
        private const val SAMPLE_RATE = 16_000
        private const val FEATURE_DIM = 80
        private const val FRAME_SAMPLES = 1_600
        private const val PCM_16_DIVISOR = 32_768.0f
        private const val KWS_NUM_THREADS = 2
        private const val MAX_ACTIVE_PATHS = 8
        private const val KEYWORDS_SCORE = 3.0f
        private const val KEYWORDS_THRESHOLD = 0.005f
        private const val NUM_TRAILING_BLANKS = 1
    }
}
