package com.helone.speech

import android.content.Context
import com.helone.data.DatasetStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    val avgParakeetMs: Long
)

/**
 * Benchmarks [WhisperAsrBackend] vs [ParakeetAsrBackend] across all WAVs in `helone_dataset/`
 * and exports a CSV report.
 */
class AsrBenchmarkRunner(private val context: Context) {

    suspend fun runAll(
        onProgress: (String) -> Unit
    ): BenchmarkSummary = withContext(Dispatchers.IO) {
        val storage = DatasetStorage(context)
        val wavs = storage.datasetRoot.walkTopDown()
            .filter { it.isFile && it.extension.equals("wav", ignoreCase = true) }
            .sortedBy { it.name }
            .toList()

        val whisper = WhisperAsrBackend(context)
        val parakeet = ParakeetAsrBackend(context)

        onProgress("Initializing Whisper & Parakeet...")
        val wOk = whisper.initialize().isSuccess
        val pOk = parakeet.initialize().isSuccess

        val rows = ArrayList<BenchmarkRow>(wavs.size)
        try {
            wavs.forEachIndexed { idx, wav ->
                onProgress("Benchmarking ${idx + 1}/${wavs.size}: ${wav.name}")
                val samples = readWav16BitMono(wav)

                val (wText, wMs, wMem) = if (wOk) measureBackend(whisper, samples) else Triple("UNAVAILABLE", 0L, 0L)
                val (pText, pMs, pMem) = if (pOk) measureBackend(parakeet, samples) else Triple("UNAVAILABLE", 0L, 0L)

                rows.add(BenchmarkRow(wav.name, wText, wMs, wMem, pText, pMs, pMem))
            }
        } finally {
            whisper.release()
            parakeet.release()
        }

        val exportDir = context.getExternalFilesDir(null) ?: context.filesDir
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val csvFile = File(exportDir, "asr_benchmark_$stamp.csv")
        csvFile.writeText(buildCsv(rows))

        val avgW = if (rows.isNotEmpty()) rows.map { it.whisperMs }.average().toLong() else 0L
        val avgP = if (rows.isNotEmpty()) rows.map { it.parakeetMs }.average().toLong() else 0L
        BenchmarkSummary(rows, csvFile, avgW, avgP)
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

    private fun buildCsv(rows: List<BenchmarkRow>): String {
        val sb = StringBuilder()
        sb.appendLine("file,whisper_text,whisper_ms,whisper_peak_mb,parakeet_text,parakeet_ms,parakeet_peak_mb")
        for (r in rows) {
            sb.appendLine(
                "${csvEscape(r.fileName)},${csvEscape(r.whisperText)},${r.whisperMs},${r.whisperPeakMb}," +
                    "${csvEscape(r.parakeetText)},${r.parakeetMs},${r.parakeetPeakMb}"
            )
        }
        return sb.toString()
    }

    private fun csvEscape(s: String): String = "\"${s.replace("\"", "\"\"")}\""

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
}
