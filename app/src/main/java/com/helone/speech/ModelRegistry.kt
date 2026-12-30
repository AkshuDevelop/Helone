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
    val isTransducer: Boolean = false,
    val companionUrls: List<String> = emptyList()
)

/**
 * Registry of the 3 complementary on-device ASR models:
 * 1. TinyASR English (Default — ~32 MiB INT4 Rust+NEON)
 * 2. Zipformer Indian-EN (~68 MB int8 Sherpa-ONNX)
 * 3. Whisper Small EN (~240 MB int8 Sherpa-ONNX)
 */
object ModelRegistry {
    const val DEFAULT_MODEL_ID = "tinyasr_en"
    private const val MODELS_ROOT_DIR = "asr_models"

    private val BUNDLED_ASSET_DIRS: Map<String, String> = mapOf(
        "tinyasr_en" to "models/tinyasr",
        "whisper_small_en" to "models/stt"
    )

    val models: List<AsrModelSpec> = listOf(
        AsrModelSpec(
            id = "tinyasr_en",
            displayName = "TinyASR English",
            shortName = "TinyASR",
            approxSizeMb = 32,
            specialtyTag = "Default • INT4 Rust+NEON",
            guideTitle = "Ultra-light & fast for daily rides",
            guideSummary = "Zero-dependency Rust engine with ARM NEON/dotprod (~45 MB RAM) and built-in context-phrase biasing for BitChord, Mochy, Maps, contacts, and saved places.",
            downloadUrl = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/en-es-it-pt.tzf.gz",
            companionUrls = listOf(
                "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/silero_vad.onnx.gz"
            ),
            requiredFiles = listOf("*.tzf", "silero_vad.onnx"),
            isTransducer = false
        ),
        AsrModelSpec(
            id = "zipformer_indian_en",
            displayName = "Zipformer Indian-EN",
            shortName = "Zipformer IN",
            approxSizeMb = 68,
            specialtyTag = "Indian-accent • Hotwords",
            guideTitle = "Tuned for Indian English & hotwords",
            guideSummary = "Compact streaming Sherpa-ONNX transducer with native hotwords.txt boosting for Indian contact names, apps, and places.",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-streaming-zipformer-en-2023-06-26.tar.bz2",
            requiredFiles = listOf("*encoder*.onnx", "*decoder*.onnx", "*joiner*.onnx", "tokens.txt"),
            isTransducer = true
        ),
        AsrModelSpec(
            id = "whisper_small_en",
            displayName = "Whisper Small EN",
            shortName = "Whisper",
            approxSizeMb = 240,
            specialtyTag = "Heavy highway wind (80–100 km/h)",
            guideTitle = "Resilient in high wind & noise",
            guideSummary = "Strongest robustness under heavy highway wind and helmet buffeting, with higher CPU and memory cost.",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-small.en.tar.bz2",
            requiredFiles = listOf("*encoder*.onnx", "*decoder*.onnx", "tokens.txt"),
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
     * Returns the bundled asset path (e.g. `models/tinyasr`) for [modelId] if present, or null.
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
     * Copies bundled asset files for [modelId] into `filesDir/asr_models/<modelId>/` if
     * not already present on disk. Used by native path-based engines like TinyASR.
     */
    fun ensureExtractedFromAssets(context: Context, modelId: String): Boolean {
        val spec = getSpec(modelId) ?: return false
        val targetDir = getModelDir(context, modelId)
        if (hasRequiredFilesInDir(targetDir, spec)) return true
        val assetDir = BUNDLED_ASSET_DIRS[modelId] ?: return false
        val files = runCatching { context.assets.list(assetDir)?.toList().orEmpty() }.getOrDefault(emptyList())
        if (files.isEmpty()) return false
        return runCatching {
            if (!targetDir.exists()) targetDir.mkdirs()
            for (name in files) {
                val out = File(targetDir, name)
                if (out.exists() && out.length() > 0L) continue
                context.assets.open("$assetDir/$name").use { input ->
                    out.outputStream().use { output -> input.copyTo(output) }
                }
            }
            hasRequiredFilesInDir(targetDir, spec)
        }.getOrDefault(false)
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
