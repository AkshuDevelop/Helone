package com.helone.speech

import android.content.Context
import com.helone.data.DatasetStorage
import com.helone.data.HeloneSettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BenchmarkCsvRow(
    val clipId: String,
    val condition: String,
    val modelId: String,
    val denoiserEnabled: Boolean,
    val latencyMs: Long,
    val expected: String,
    val transcript: String,
    val exactMatch: Boolean
)

data class BenchmarkRow(
    val fileName: String,
    val whisperText: String,
    val whisperMs: Long,
    val whisperPeakMb: Long,
    val parakeetText: String,
    val parakeetMs: Long,
    val parakeetPeakMb: Long
)

data class BenchmarkSummary(
    val rows: List<BenchmarkRow>,
    val csvFile: File,
    val avgWhisperMs: Long,
    val avgParakeetMs: Long,
    val csvRows: List<BenchmarkCsvRow> = emptyList(),
    val avgLatencyByModelMs: Map<String, Long> = emptyMap()
)

/**
 * Benchmarks installed ASR models across all WAVs in `helone_dataset/`
 * and exports a CSV report with schema:
 * `clip_id,condition,model_id,denoiser_enabled,latency_ms,expected,transcript,exact_match`
 */
class AsrBenchmarkRunner(private val context: Context) {

    /**
     * Backward-compatible overload that benchmarks currently installed models.
     */
    suspend fun runAll(
        onProgress: (String) -> Unit
    ): BenchmarkSummary {
        HeloneSettingsStore.init(context)
        val installed = ModelRegistry.getInstalledModelIds(context).toList()
        val modelIds = installed.ifEmpty { listOf("tinyasr_en", "parakeet_tdt_ctc_110m", "whisper_base_en") }
        val denoiserEnabled = HeloneSettingsStore.settings.value.denoiserEnabled
        return runAll(
            modelIds = modelIds,
            condition = "default",
            denoiserEnabled = denoiserEnabled,
            expectedByClip = emptyMap(),
            onProgress = onProgress
        )
    }

    /**
     * Runs benchmarks for a dynamic list of [modelIds] and exports a CSV using the standard header.
     */
    suspend fun runAll(
        modelIds: List<String>,
        condition: String = "default",
        denoiserEnabled: Boolean = false,
        expectedByClip: Map<String, String> = emptyMap(),
        onProgress: (String) -> Unit
    ): BenchmarkSummary = withContext(Dispatchers.IO) {
        val storage = DatasetStorage(context)
        val wavs = storage.datasetRoot.walkTopDown()
            .filter { it.isFile && it.extension.equals("wav", ignoreCase = true) }
            .sortedBy { it.name }
            .toList()

        val activeModelIds = modelIds.distinct().ifEmpty { listOf("tinyasr_en", "parakeet_tdt_ctc_110m", "whisper_base_en") }
        val backends = LinkedHashMap<String, AsrBackend>()
        val initialized = LinkedHashMap<String, Boolean>()

        onProgress("Initializing ${activeModelIds.size} ASR model(s)...")
        for (modelId in activeModelIds) {
            val backend = createBackend(modelId)
            if (backend != null) {
                backends[modelId] = backend
                initialized[modelId] = backend.initialize().isSuccess
            } else {
                initialized[modelId] = false
            }
        }

        val csvRows = ArrayList<BenchmarkCsvRow>(wavs.size * activeModelIds.size)
        val legacyRows = ArrayList<BenchmarkRow>(wavs.size)

        try {
            wavs.forEachIndexed { idx, wav ->
                onProgress("Benchmarking ${idx + 1}/${wavs.size}: ${wav.name}")
                val samples = readWav16BitMono(wav)
                val expected = expectedByClip[wav.name] ?: expectedByClip[wav.nameWithoutExtension] ?: ""

                var whisperText = "UNAVAILABLE"
                var whisperMs = 0L
                var whisperMem = 0L
                var parakeetText = "UNAVAILABLE"
                var parakeetMs = 0L
                var parakeetMem = 0L

                for (modelId in activeModelIds) {
                    val backend = backends[modelId]
                    val ok = initialized[modelId] == true && backend != null
                    val (text, elapsedMs, memMb) = if (ok && backend != null) {
                        measureBackend(backend, samples)
                    } else {
                        Triple("UNAVAILABLE", 0L, 0L)
                    }

                    val exact = expected.isNotBlank() &&
                        normalizeForMatch(text) == normalizeForMatch(expected)

                    csvRows.add(
                        BenchmarkCsvRow(
                            clipId = wav.name,
                            condition = condition,
                            modelId = modelId,
                            denoiserEnabled = denoiserEnabled,
                            latencyMs = elapsedMs,
                            expected = expected,
                            transcript = text,
                            exactMatch = exact
                        )
                    )

                    if (modelId == "whisper_base_en") {
                        whisperText = text
                        whisperMs = elapsedMs
                        whisperMem = memMb
                    } else if (modelId == "tinyasr_en" || modelId == "parakeet_tdt_ctc_110m") {
                        parakeetText = text
                        parakeetMs = elapsedMs
                        parakeetMem = memMb
                    }
                }

                legacyRows.add(
                    BenchmarkRow(
                        fileName = wav.name,
                        whisperText = whisperText,
                        whisperMs = whisperMs,
                        whisperPeakMb = whisperMem,
                        parakeetText = parakeetText,
                        parakeetMs = parakeetMs,
                        parakeetPeakMb = parakeetMem
                    )
                )
            }
        } finally {
            backends.values.forEach { backend ->
                runCatching { backend.release() }
            }
        }

        val exportDir = context.getExternalFilesDir(null) ?: context.filesDir
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val csvFile = File(exportDir, "asr_benchmark_$stamp.csv")
        csvFile.writeText(buildCsv(csvRows))

        val avgByModel = activeModelIds.associateWith { id ->
            val modelRows = csvRows.filter { it.modelId == id }
            if (modelRows.isNotEmpty()) modelRows.map { it.latencyMs }.average().toLong() else 0L
        }
        val avgW = avgByModel["whisper_base_en"]
            ?: if (legacyRows.isNotEmpty()) legacyRows.map { it.whisperMs }.average().toLong() else 0L
        val avgP = avgByModel["parakeet_tdt_ctc_110m"] ?: avgByModel["tinyasr_en"]
            ?: if (legacyRows.isNotEmpty()) legacyRows.map { it.parakeetMs }.average().toLong() else 0L

        BenchmarkSummary(
            rows = legacyRows,
            csvFile = csvFile,
            avgWhisperMs = avgW,
            avgParakeetMs = avgP,
            csvRows = csvRows,
            avgLatencyByModelMs = avgByModel
        )
    }

    private fun createBackend(modelId: String): AsrBackend? {
        return when (modelId) {
            "tinyasr_en" -> TinyAsrEngine(context)
            "parakeet_tdt_ctc_110m" -> ParakeetCtcAsrBackend(context)
            "whisper_base_en" -> WhisperAsrBackend(context)
            else -> null
        }
    }

    private suspend fun measureBackend(
        backend: AsrBackend,
        samples: FloatArray
    ): Triple<String, Long, Long> {
        val rt = Runtime.getRuntime()
        val beforeMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
        val t0 = System.nanoTime()
        val text = backend.transcribe(samples, 16_000)
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
        val afterMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
        return Triple(text, elapsedMs, maxOf(beforeMb, afterMb))
    }

    private fun normalizeForMatch(text: String): String {
        return text.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun readWav16BitMono(file: File): FloatArray {
        val bytes = file.readBytes()
        if (bytes.size <= 44) return FloatArray(0)
        val shortCount = (bytes.size - 44) / 2
        val shorts = ShortArray(shortCount)
        ByteBuffer.wrap(bytes, 44, shortCount * 2)
            .order(ByteOrder.LITTLE_ENDIAN)
            .asShortBuffer()
            .get(shorts)
        return FloatArray(shortCount) { shorts[it] / 32768.0f }
    }

    companion object {
        const val CSV_HEADER =
            "clip_id,condition,model_id,denoiser_enabled,latency_ms,expected,transcript,exact_match"

        fun buildCsv(rows: List<BenchmarkCsvRow>): String {
            val sb = StringBuilder()
            sb.appendLine(CSV_HEADER)
            for (r in rows) {
                sb.appendLine(formatCsvRow(r))
            }
            return sb.toString()
        }

        fun formatCsvRow(r: BenchmarkCsvRow): String {
            return "${csvEscape(r.clipId)},${csvEscape(r.condition)},${csvEscape(r.modelId)}," +
                "${r.denoiserEnabled},${r.latencyMs},${csvEscape(r.expected)}," +
                "${csvEscape(r.transcript)},${r.exactMatch}"
        }

        private fun csvEscape(s: String): String = "\"${s.replace("\"", "\"\"")}\""
    }
}
