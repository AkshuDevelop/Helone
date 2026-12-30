package com.helone.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Identifiers for downloadable on-device model packs.
 */
enum class ModelPackId {
    KWS,
    TINYASR,
    WHISPER
}

/**
 * Installation and update status of a model pack.
 */
enum class ModelPackStatus {
    NOT_INSTALLED,
    INSTALLED,
    UPDATE_AVAILABLE
}

/**
 * Metadata and local storage state for a model pack.
 */
data class ModelPackInfo(
    val id: ModelPackId,
    val displayName: String,
    val approxSizeMb: Int,
    val version: String,
    val status: ModelPackStatus,
    val installedBytes: Long,
    val summary: String
)

/**
 * Manages local storage, metadata, and update checks for on-device model packs.
 *
 * Each pack is stored under `context.filesDir/models/<id>` (lowercase).
 */
class ModelPackManager(private val context: Context) {

    private data class PackSpec(
        val id: ModelPackId,
        val displayName: String,
        val approxSizeMb: Int,
        val defaultVersion: String,
        val summary: String
    )

    private val specs = listOf(
        PackSpec(
            id = ModelPackId.KWS,
            displayName = "Wake Word (KWS)",
            approxSizeMb = 5,
            defaultVersion = "1.0.0",
            summary = "Lightweight keyword spotting model for always-on wake word detection."
        ),
        PackSpec(
            id = ModelPackId.TINYASR,
            displayName = "TinyASR English",
            approxSizeMb = 32,
            defaultVersion = "1.0.0",
            summary = "Ultra-light INT4 Rust+NEON English speech recognition model."
        ),
        PackSpec(
            id = ModelPackId.WHISPER,
            displayName = "Whisper ASR",
            approxSizeMb = 150,
            defaultVersion = "1.0.0",
            summary = "Multilingual on-device speech-to-text model."
        )
    )

    private val modelsRootDir: File
        get() = File(context.filesDir, MODELS_DIR_NAME)

    /**
     * Returns the directory where files for [id] are stored: `filesDir/models/<id>`.
     */
    fun getModelDir(id: ModelPackId): File {
        return File(modelsRootDir, id.name.lowercase())
    }

    /**
     * Returns `true` if [id] has a non-empty local model directory.
     */
    fun isInstalled(id: ModelPackId): Boolean {
        val dir = getModelDir(id)
        if (!dir.exists() || !dir.isDirectory) return false
        val children = dir.listFiles() ?: return false
        return children.isNotEmpty()
    }

    /**
     * Lists all known model packs along with their current installation status and size on disk.
     */
    fun listPacks(): List<ModelPackInfo> {
        return specs.map { spec ->
            val dir = getModelDir(spec.id)
            val installed = isInstalled(spec.id)
            val installedBytes = if (installed) computeDirectorySize(dir) else 0L
            val installedVersion = if (installed) {
                readInstalledVersion(dir) ?: spec.defaultVersion
            } else {
                spec.defaultVersion
            }
            val status = if (installed) {
                ModelPackStatus.INSTALLED
            } else {
                ModelPackStatus.NOT_INSTALLED
            }
            ModelPackInfo(
                id = spec.id,
                displayName = spec.displayName,
                approxSizeMb = spec.approxSizeMb,
                version = installedVersion,
                status = status,
                installedBytes = installedBytes,
                summary = spec.summary
            )
        }
    }

    /**
     * Deletes the local directory for [id] and all its contents.
     *
     * @return `true` if the pack was present and successfully removed, `false` otherwise.
     */
    fun uninstallPack(id: ModelPackId): Boolean {
        val dir = getModelDir(id)
        if (!dir.exists()) return false
        return dir.deleteRecursively()
    }

    /**
     * Compares remote version strings in [remoteManifestJson] against installed pack metadata.
     *
     * Supports either:
     * - A JSON object keyed by pack ID (e.g. `{"KWS": "1.1.0", "PARAKEET": {"version": "2.0.0"}}`), or
     * - A JSON object with a `"packs"` array of `{"id": "KWS", "version": "1.1.0"}` objects.
     *
     * @return List of installed [ModelPackId]s whose remote version differs from the installed version.
     */
    fun checkForUpdates(remoteManifestJson: String): List<ModelPackId> {
        val remoteVersions = parseRemoteVersions(remoteManifestJson)
        if (remoteVersions.isEmpty()) return emptyList()

        return specs.mapNotNull { spec ->
            if (!isInstalled(spec.id)) return@mapNotNull null
            val remoteVersion = remoteVersions[spec.id] ?: return@mapNotNull null
            val installedVersion = readInstalledVersion(getModelDir(spec.id)) ?: spec.defaultVersion
            if (remoteVersion.isNotBlank() && remoteVersion != installedVersion) {
                spec.id
            } else {
                null
            }
        }
    }

    private fun readInstalledVersion(dir: File): String? {
        val metadataFile = File(dir, METADATA_FILE_NAME)
        if (!metadataFile.exists() || !metadataFile.isFile) return null
        return runCatching {
            val json = JSONObject(metadataFile.readText())
            json.optString("version").takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun computeDirectorySize(dir: File): Long {
        val files = dir.listFiles() ?: return 0L
        var total = 0L
        for (file in files) {
            total += if (file.isDirectory) computeDirectorySize(file) else file.length()
        }
        return total
    }

    private fun parseRemoteVersions(manifestJson: String): Map<ModelPackId, String> {
        return runCatching {
            val root = JSONObject(manifestJson)
            val result = mutableMapOf<ModelPackId, String>()

            val packsArray = root.optJSONArray("packs")
            if (packsArray != null) {
                parsePacksArray(packsArray, result)
            } else {
                for (id in ModelPackId.entries) {
                    val value = root.opt(id.name) ?: root.opt(id.name.lowercase()) ?: continue
                    when (value) {
                        is String -> if (value.isNotBlank()) result[id] = value
                        is JSONObject -> {
                            val version = value.optString("version")
                            if (version.isNotBlank()) result[id] = version
                        }
                    }
                }
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun parsePacksArray(
        packsArray: JSONArray,
        out: MutableMap<ModelPackId, String>
    ) {
        for (i in 0 until packsArray.length()) {
            val item = packsArray.optJSONObject(i) ?: continue
            val rawId = item.optString("id").trim()
            val id = ModelPackId.entries.firstOrNull { it.name.equals(rawId, ignoreCase = true) }
                ?: continue
            val version = item.optString("version").trim()
            if (version.isNotBlank()) {
                out[id] = version
            }
        }
    }

    private companion object {
        const val MODELS_DIR_NAME = "models"
        const val METADATA_FILE_NAME = "manifest.json"
    }
}
