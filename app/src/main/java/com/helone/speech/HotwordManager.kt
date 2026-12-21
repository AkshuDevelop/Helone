package com.helone.speech

import android.content.Context
import com.helone.data.HeloneSettingsStore
import java.io.File
import java.util.Locale

/**
 * Generates and atomically updates Sherpa-ONNX `hotwords.txt` from built-in terms
 * and user-configured contact aliases and saved places.
 */
object HotwordManager {

    const val HOTWORDS_FILE_NAME: String = "hotwords.txt"
    const val DEFAULT_BOOST: Float = 2.5f

    private val BUILT_IN_HOTWORDS: List<String> = listOf(
        "Google Maps",
        "BitChord",
        "Mochy",
        "Mochi"
    )

    /**
     * Writes `modelDir/hotwords.txt` with one boosted phrase per line (e.g., `Google Maps :2.5`).
     * Deduplicates case-insensitively, skips blank and URL entries, and writes atomically via
     * a temporary file and rename.
     */
    fun syncHotwordsFile(
        context: Context,
        modelDir: File,
        boost: Float = DEFAULT_BOOST
    ): File {
        HeloneSettingsStore.init(context)
        val settings = HeloneSettingsStore.settings.value

        val uniquePhrases = linkedMapOf<String, String>()

        fun addCandidate(raw: String?) {
            val cleaned = raw?.trim()?.replace(WHITESPACE_REGEX, " ") ?: return
            if (cleaned.isEmpty() || isUrlLike(cleaned)) return
            val key = cleaned.lowercase(Locale.ROOT)
            if (!uniquePhrases.containsKey(key)) {
                uniquePhrases[key] = cleaned
            }
        }

        BUILT_IN_HOTWORDS.forEach(::addCandidate)
        settings.customContactAliases.forEach { (nickname, target) ->
            addCandidate(nickname)
            addCandidate(target)
        }
        settings.savedPlaces.keys.forEach(::addCandidate)

        if (!modelDir.exists()) {
            modelDir.mkdirs()
        }

        val targetFile = File(modelDir, HOTWORDS_FILE_NAME)
        val tempFile = File(modelDir, "$HOTWORDS_FILE_NAME.tmp")
        val content = buildString {
            uniquePhrases.values.forEach { phrase ->
                append(phrase)
                append(" :")
                append(boost)
                append('\n')
            }
        }

        tempFile.writeText(content, Charsets.UTF_8)
        if (!tempFile.renameTo(targetFile)) {
            targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                targetFile.writeText(content, Charsets.UTF_8)
                tempFile.delete()
            }
        }
        return targetFile
    }

    private fun isUrlLike(value: String): Boolean {
        val lower = value.lowercase(Locale.ROOT)
        return lower.contains("://") ||
            lower.startsWith("http:") ||
            lower.startsWith("https:") ||
            lower.startsWith("geo:") ||
            lower.startsWith("google.navigation:") ||
            lower.startsWith("www.")
    }

    private val WHITESPACE_REGEX = Regex("\\s+")
}
