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
 * Registry of the 3 complementary on-device ASR models (all <= 200 MB):
 * 1. TinyASR English (Default — bundled ~36 MB INT4 Rust+NEON)
 * 2. Parakeet TDT-CTC 110M (~131 MB int8 Sherpa-ONNX NeMo CTC)
 * 3. Whisper Base EN (~160 MB int8 Sherpa-ONNX)
 */
object ModelRegistry {
    const val DEFAULT_MODEL_ID = "tinyasr_en"
    private const val MODELS_ROOT_DIR = "asr_models"

    private val BUNDLED_ASSET_DIRS: Map<String, String> = mapOf(
        "tinyasr_en" to "models/tinyasr"
    )

    val models: List<AsrModelSpec> = listOf(
        AsrModelSpec(
            id = "tinyasr_en",
            displayName = "TinyASR English",
            shortName = "TinyASR",
            approxSizeMb = 36,
            specialtyTag = "Default • INT4 Rust+NEON",
            guideTitle = "Ultra-light & fast for daily rides",
            guideSummary = "Bundled zero-dependency Rust engine with ARM NEON/dotprod (~45 MB RAM) and built-in context-phrase biasing for BitChord, Mochy, Maps, contacts, and saved places.",
            downloadUrl = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/en-es-it-pt.tzf.gz",
            companionUrls = listOf(
                "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/silero_vad.onnx.gz"
            ),
            requiredFiles = listOf("*.tzf", "silero_vad.onnx"),
            isTransducer = false
        ),
        AsrModelSpec(
            id = "parakeet_tdt_ctc_110m",
            displayName = "Parakeet TDT-CTC 110M",
            shortName = "Parakeet",
            approxSizeMb = 131,
            specialtyTag = "Fast English • NeMo CTC",
            guideTitle = "High-accuracy fast offline English",
            guideSummary = "Compact NVIDIA NeMo Parakeet TDT-CTC 110M int8 model via Sherpa-ONNX for accurate voice commands and contact names.",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-nemo-parakeet_tdt_ctc_110m-en-36000-int8.tar.bz2",
            requiredFiles = listOf("*model*.onnx", "tokens.txt"),
            isTransducer = false
        ),
        AsrModelSpec(
            id = "whisper_base_en",
            displayName = "Whisper Base EN",
            shortName = "Whisper Base",
            approxSizeMb = 160,
            specialtyTag = "Noisy rides & wind",
            guideTitle = "Resilient in wind & background noise",
            guideSummary = "Balanced Whisper Base EN int8 model via Sherpa-ONNX offering strong noise robustness while staying under 200 MB.",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-base.en.tar.bz2",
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
