package com.helone.data

import android.content.Context
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Manages local WAV + JSON sidecar storage for wake-phrase takes, passive ride clips,
 * and stage 1/2 trigger logs, plus ZIP export for PC analysis.
 */
class DatasetStorage(private val context: Context) {

    private val appContext = context.applicationContext

    val datasetRoot: File
        get() = File(appContext.getExternalFilesDir(null) ?: appContext.filesDir, "helone_dataset").apply {
            if (!exists()) mkdirs()
        }

    fun saveWakeTake(
        phrase: String,
        condition: String,
        samples: ShortArray,
        sampleRate: Int,
        inputDevice: String,
        estimatedNoiseRms: Float
    ): File {
        val slug = sanitizeSlug(phrase)
        val dir = File(datasetRoot, "wake_takes/$slug").apply { mkdirs() }
        val stamp = timestampString()
        val condSlug = sanitizeSlug(condition)
        val baseName = "${stamp}_${condSlug}"
        val wavFile = File(dir, "$baseName.wav")
        val jsonFile = File(dir, "$baseName.json")

        writeWav16BitMono(wavFile, samples, sampleRate)
        val meta = JSONObject().apply {
            put("timestamp", isoTimestamp())
            put("phrase", phrase)
            put("condition", condition)
            put("sampleRate", sampleRate)
            put("inputDevice", inputDevice)
            put("estimatedNoiseRms", estimatedNoiseRms.toDouble())
            put("durationMs", (samples.size * 1000L) / sampleRate)
        }
        jsonFile.writeText(meta.toString(2))
        return wavFile
    }

    fun savePassiveClip(
        samples: ShortArray,
        sampleRate: Int,
        inputDevice: String,
        estimatedNoiseRms: Float,
        capMb: Int
    ): File {
        val dayFolder = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val dir = File(datasetRoot, "passive_clips/$dayFolder").apply { mkdirs() }
        val baseName = "clip_${timestampString()}"
        val wavFile = File(dir, "$baseName.wav")
        val jsonFile = File(dir, "$baseName.json")

        writeWav16BitMono(wavFile, samples, sampleRate)
        val meta = JSONObject().apply {
            put("timestamp", isoTimestamp())
            put("condition", "passive_ride")
            put("sampleRate", sampleRate)
            put("inputDevice", inputDevice)
            put("estimatedNoiseRms", estimatedNoiseRms.toDouble())
            put("durationMs", (samples.size * 1000L) / sampleRate)
        }
        jsonFile.writeText(meta.toString(2))

        enforceStorageCap(File(datasetRoot, "passive_clips"), capMb.toLong() * 1024L * 1024L)
        return wavFile
    }

    fun saveTriggerLog(
        samples: ShortArray,
        sampleRate: Int,
        inputDevice: String,
        estimatedNoiseRms: Float,
        stage1Phrase: String,
        stage1Score: Float,
        stage2Verdict: String
    ): File {
        val dir = File(datasetRoot, "trigger_logs").apply { mkdirs() }
        val baseName = "trig_${timestampString()}"
        val wavFile = File(dir, "$baseName.wav")
        val jsonFile = File(dir, "$baseName.json")

        writeWav16BitMono(wavFile, samples, sampleRate)
        val meta = JSONObject().apply {
            put("timestamp", isoTimestamp())
            put("stage1Phrase", stage1Phrase)
            put("stage1Score", stage1Score.toDouble())
            put("stage2Verdict", stage2Verdict)
            put("sampleRate", sampleRate)
            put("inputDevice", inputDevice)
            put("estimatedNoiseRms", estimatedNoiseRms.toDouble())
            put("durationMs", (samples.size * 1000L) / sampleRate)
        }
        jsonFile.writeText(meta.toString(2))
        return wavFile
    }

    fun savePromptedTake(
        promptText: String,
        condition: String,
        samples: ShortArray,
        sampleRate: Int,
        inputDevice: String,
        estimatedNoiseRms: Float
    ): File {
        val dir = File(datasetRoot, "prompted_takes").apply { mkdirs() }
        val baseName = "prompt_${timestampString()}"
        val wavFile = File(dir, "$baseName.wav")
        writeWav16BitMono(wavFile, samples, sampleRate)

        val manifestFile = File(dir, "manifest.jsonl")
        val entry = JSONObject().apply {
            put("audio_path", wavFile.absolutePath)
            put("text", promptText)
            put("condition", condition)
            put("noise_rms", estimatedNoiseRms.toDouble())
            put("duration_ms", (samples.size * 1000L) / sampleRate)
            put("input_device", inputDevice)
        }
        manifestFile.appendText(entry.toString() + "\n")
        return wavFile
    }

    fun totalUsedBytes(): Long {
        return datasetRoot.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun exportZip(): File {
        val exportDir = appContext.getExternalFilesDir(null) ?: appContext.filesDir
        val zipFile = File(exportDir, "helone_dataset_${timestampString()}.zip")
        ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zos ->
            val rootPath = datasetRoot.toPath()
            datasetRoot.walkTopDown().filter { it.isFile }.forEach { file ->
                val relPath = rootPath.relativize(file.toPath()).toString()
                zos.putNextEntry(ZipEntry(relPath))
                FileInputStream(file).use { fis ->
                    fis.copyTo(zos)
                }
                zos.closeEntry()
            }
        }
        return zipFile
    }

    private fun enforceStorageCap(folder: File, maxBytes: Long) {
        if (!folder.exists()) return
        val files = folder.walkTopDown().filter { it.isFile }.sortedBy { it.lastModified() }.toMutableList()
        var total = files.sumOf { it.length() }
        var idx = 0
        while (total > maxBytes && idx < files.size) {
            val victim = files[idx++]
            val len = victim.length()
            if (victim.delete()) {
                total -= len
            }
        }
    }

    private fun writeWav16BitMono(outFile: File, samples: ShortArray, sampleRate: Int) {
        val dataBytes = samples.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataBytes)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM chunk size
            putShort(1) // PCM format
            putShort(1) // Mono
            putInt(sampleRate)
            putInt(sampleRate * 2) // Byte rate
            putShort(2) // Block align
            putShort(16) // Bits per sample
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataBytes)
        }.array()

        val pcmBytes = ByteArray(dataBytes)
        ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(samples)

        FileOutputStream(outFile).use { fos ->
            fos.write(header)
            fos.write(pcmBytes)
        }
    }

    private fun sanitizeSlug(raw: String): String {
        return raw.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifEmpty { "take" }
    }

    private fun timestampString(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())

    private fun isoTimestamp(): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US).format(Date())
}
