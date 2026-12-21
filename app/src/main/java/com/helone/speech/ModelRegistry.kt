package com.helone.speech

import android.content.Context
import java.io.File

/**
 * Specification for a downloadable or bundled on-device ASR model.
 */
data class AsrModelSpec(
    val id: String,
    val displayName: String,
    val shortName: String,
    val approxSizeMb: Int,
    val specialtyTag: String,
    val guideTitle: String,
    val guideSummary: String,
    val downloadUrl: String,
    val requiredFiles: List<String>,
    val isTransducer: Boolean = false
)

/**
 * Registry of supported on-device Sherpa-ONNX ASR models, their storage layout,
 * bundled-asset detection, and fallback selection.
 */
object ModelRegistry {
    const val DEFAULT_MODEL_ID = "moonshine_v2_small"
    private const val MODELS_ROOT_DIR = "asr_models"

    private val BUNDLED_ASSET_DIRS: Map<String, String> = mapOf(
        "whisper_small_en" to "models/stt",
        "parakeet_tdt" to "models/parakeet"
    )

    val models: List<AsrModelSpec> = listOf(
        AsrModelSpec(
            id = "moonshine_v2_small",
            displayName = "Moonshine v2 Small",
            shortName = "Moonshine",
            approxSizeMb = 130,
            specialtyTag = "Default • Best everyday",
            guideTitle = "Fast & balanced for daily rides",
            guideSummary = "Low latency and strong accuracy for everyday voice commands in city traffic.",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-moonshine-tiny-en-int8.tar.bz2",
            requiredFiles = listOf("*encode*.onnx", "*decode*.onnx", "tokens.txt"),
            isTransducer = false
        ),
        AsrModelSpec(
            id = "zipformer_indian_en",
            displayName = "Zipformer Indian-EN",
            shortName = "Zipformer IN",
            approxSizeMb = 68,
            specialtyTag = "Lightweight • Native hotwords",
            guideTitle = "Tuned for Indian English & hotwords",
            guideSummary = "Compact streaming transducer with native hotwords.txt boosting for contacts and places.",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-streaming-zipformer-en-2023-06-26.tar.bz2",
            requiredFiles = listOf("*encoder*.onnx", "*decoder*.onnx", "*joiner*.onnx", "tokens.txt"),
            isTransducer = true
        ),
        AsrModelSpec(
            id = "whisper_small_en",
            displayName = "Whisper Small EN",
            shortName = "Whisper",
            approxSizeMb = 240,
            specialtyTag = "Best heavy highway wind",
            guideTitle = "Resilient in high wind & noise",
            guideSummary = "Strongest robustness under heavy highway wind and helmet buffeting, with higher CPU cost.",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-small.en.tar.bz2",
            requiredFiles = listOf("*encoder*.onnx", "*decoder*.onnx", "tokens.txt"),
            isTransducer = false
        ),
        AsrModelSpec(
            id = "sensevoice_small",
            displayName = "SenseVoice-Small",
            shortName = "SenseVoice",
            approxSizeMb = 230,
            specialtyTag = "Fast mixed / Hinglish names",
            guideTitle = "Great for mixed-language names",
            guideSummary = "Fast non-autoregressive model that handles multilingual and Hinglish contact or place names.",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17.tar.bz2",
            requiredFiles = listOf("model*.onnx", "tokens.txt"),
            isTransducer = false
        ),
        AsrModelSpec(
            id = "parakeet_tdt",
            displayName = "Parakeet TDT 0.6B",
            shortName = "Parakeet",
            approxSizeMb = 640,
            specialtyTag = "Quiet / benchmark reference",
            guideTitle = "High-accuracy reference model",
            guideSummary = "Best for quiet parked commands and benchmarking accuracy against smaller riding models.",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8.tar.bz2",
            requiredFiles = listOf("*.onnx", "tokens.txt"),
            isTransducer = false
        )
    )

    private val specsById: Map<String, AsrModelSpec> = models.associateBy { it.id }

    fun getSpec(modelId: String): AsrModelSpec? = specsById[modelId]

    fun getModelsRoot(context: Context): File = File(context.filesDir, MODELS_ROOT_DIR)

    fun getModelDir(context: Context, modelId: String): File = File(getModelsRoot(context), modelId)

    /**
     * Returns true if [modelId] has a bundled fallback asset directory present in the APK.
     */
    fun isBundled(context: Context, modelId: String): Boolean {
        val assetDir = BUNDLED_ASSET_DIRS[modelId] ?: return false
        val files = runCatching { context.assets.list(assetDir)?.toList().orEmpty() }.getOrDefault(emptyList())
        if (files.isEmpty()) return false
        val spec = getSpec(modelId) ?: return false
        return matchesRequiredPatterns(files, spec.requiredFiles)
    }

    /**
     * Returns the bundled asset path (e.g. `models/stt`) for [modelId] if present, or null.
     */
    fun getBundledAssetDir(context: Context, modelId: String): String? {
        return if (isBundled(context, modelId)) BUNDLED_ASSET_DIRS[modelId] else null
    }

    /**
     * Returns true if [modelId] is installed on disk in `filesDir/asr_models/<id>/`
     * with all required non-empty files, OR is bundled inside APK assets.
     */
    fun isModelInstalled(context: Context, modelId: String): Boolean {
        val spec = getSpec(modelId) ?: return false
        val dir = getModelDir(context, modelId)
        if (hasRequiredFilesInDir(dir, spec)) return true
        return isBundled(context, modelId)
    }

    fun getInstalledModelIds(context: Context): Set<String> {
        return models.mapNotNull { spec ->
            if (isModelInstalled(context, spec.id)) spec.id else null
        }.toSet()
    }

    /**
     * Verifies that [dir] exists and contains non-empty files satisfying every entry
     * in [spec.requiredFiles] (supporting exact filenames or `*` wildcard patterns).
     */
    fun hasRequiredFilesInDir(dir: File, spec: AsrModelSpec): Boolean {
        if (!dir.exists() || !dir.isDirectory) return false
        val nonEmptyFiles = dir.listFiles()
            ?.filter { it.isFile && it.length() > 0L }
            ?.map { it.name }
            .orEmpty()
        if (nonEmptyFiles.isEmpty()) return false
        return matchesRequiredPatterns(nonEmptyFiles, spec.requiredFiles)
    }

    /**
     * Pure helper that checks every required file pattern against [availableFileNames].
     */
    fun matchesRequiredPatterns(availableFileNames: List<String>, requiredPatterns: List<String>): Boolean {
        if (requiredPatterns.isEmpty()) return availableFileNames.isNotEmpty()
        return requiredPatterns.all { pattern ->
            val regex = patternToRegex(pattern)
            availableFileNames.any { fileName -> regex.matches(fileName) }
        }
    }

    /**
     * Picks a fallback installed model ID after deleting or disabling [excludedId].
     * Prefers [DEFAULT_MODEL_ID] if installed, otherwise follows registry order.
     */
    fun pickFallbackModelId(installedIds: List<String>, excludedId: String): String? {
        val candidates = installedIds
            .filter { it.isNotBlank() && it != excludedId }
            .distinct()
        if (candidates.isEmpty()) return null
        if (DEFAULT_MODEL_ID in candidates) return DEFAULT_MODEL_ID
        val registryOrder = models.map { it.id }
        return registryOrder.firstOrNull { it in candidates } ?: candidates.first()
    }

    private fun patternToRegex(pattern: String): Regex {
        val escaped = pattern
            .split("*")
            .joinToString(".*") { Regex.escape(it) }
        return Regex("^$escaped$", RegexOption.IGNORE_CASE)
    }
}
