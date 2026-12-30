package com.helone.speech

import android.content.Context
import android.util.Log
import com.helone.data.HeloneSettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream
import kotlin.coroutines.coroutineContext

/**
 * Download lifecycle state for a single ASR model.
 */
sealed class ModelDownloadState {
    data object Idle : ModelDownloadState()
    data class Downloading(
        val progress: Float,
        val bytesRead: Long,
        val totalBytes: Long
    ) : ModelDownloadState()
    data object Extracting : ModelDownloadState()
    data class Failed(val message: String) : ModelDownloadState()
}

/**
 * Manages atomic background download, extraction, validation, deletion, and storage accounting
 * for downloadable on-device ASR models in `filesDir/asr_models/<modelId>/`.
 */
class ModelDownloadManager(
    context: Context,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val appContext = context.applicationContext

    private val _downloadStates = MutableStateFlow<Map<String, ModelDownloadState>>(emptyMap())
    val downloadStates: StateFlow<Map<String, ModelDownloadState>> = _downloadStates.asStateFlow()

    private val _installedModelIds = MutableStateFlow<Set<String>>(emptySet())
    val installedModelIds: StateFlow<Set<String>> = _installedModelIds.asStateFlow()

    private val _totalUsedBytes = MutableStateFlow(0L)
    val totalUsedBytes: StateFlow<Long> = _totalUsedBytes.asStateFlow()

    private val activeJobs = ConcurrentHashMap<String, Job>()

    init {
        refreshInstalledState()
    }

    /**
     * Starts an atomic download for [modelId] into `asr_models/.tmp_<modelId>/`.
     * Moves into `asr_models/<modelId>/` only after required files pass validation.
     */
    fun startDownload(modelId: String) {
        val spec = ModelRegistry.getSpec(modelId) ?: run {
            setState(modelId, ModelDownloadState.Failed("Unknown model: $modelId"))
            return
        }

        if (activeJobs[modelId]?.isActive == true) {
            return
        }

        val job = scope.launch(Dispatchers.IO) {
            val modelsRoot = ModelRegistry.getModelsRoot(appContext)
            if (!modelsRoot.exists()) {
                modelsRoot.mkdirs()
            }
            val tmpDir = File(modelsRoot, ".tmp_$modelId")
            val extractDir = File(tmpDir, "extracted")
            val finalDir = ModelRegistry.getModelDir(appContext, modelId)

            try {
                cleanDir(tmpDir)
                tmpDir.mkdirs()
                extractDir.mkdirs()

                val lowerUrl = spec.downloadUrl.lowercase()
                if (lowerUrl.endsWith(".gz") && !lowerUrl.endsWith(".tar.gz")) {
                    val allUrls = listOf(spec.downloadUrl) + spec.companionUrls
                    for (url in allUrls) {
                        coroutineContext.ensureActive()
                        val rawName = url.substringAfterLast('/').substringBefore('?')
                        val outName = rawName.removeSuffix(".gz")
                        val gzFile = File(tmpDir, rawName)
                        downloadFile(modelId, url, gzFile)
                        coroutineContext.ensureActive()
                        setState(modelId, ModelDownloadState.Extracting)
                        extractGzip(gzFile, File(extractDir, outName))
                        gzFile.delete()
                    }
                } else {
                    val archiveName = when {
                        lowerUrl.endsWith(".zip") -> "model.zip"
                        lowerUrl.endsWith(".tar.bz2") -> "model.tar.bz2"
                        else -> "model.archive"
                    }
                    val archiveFile = File(tmpDir, archiveName)

                    downloadFile(modelId, spec.downloadUrl, archiveFile)

                    coroutineContext.ensureActive()
                    setState(modelId, ModelDownloadState.Extracting)

                    when {
                        lowerUrl.endsWith(".zip") -> extractZip(archiveFile, extractDir)
                        lowerUrl.endsWith(".tar.bz2") -> extractTarBz2(archiveFile, extractDir)
                        else -> throw IllegalStateException("Unsupported archive format: $archiveName")
                    }
                }

                coroutineContext.ensureActive()
                val payloadDir = resolvePayloadDir(extractDir, spec)
                if (!ModelRegistry.hasRequiredFilesInDir(payloadDir, spec)) {
                    throw IllegalStateException(
                        "Downloaded archive is missing required files (${spec.requiredFiles.joinToString(", ")})"
                    )
                }

                // Atomic-ish swap: stage beside finalDir, delete old, rename into place.
                val backupDir = File(modelsRoot, ".bak_$modelId")
                cleanDir(backupDir)
                if (finalDir.exists()) {
                    if (!finalDir.renameTo(backupDir)) {
                        cleanDir(finalDir)
                    }
                }

                val moved = payloadDir.renameTo(finalDir)
                if (!moved) {
                    copyDirectory(payloadDir, finalDir)
                }

                if (!ModelRegistry.hasRequiredFilesInDir(finalDir, spec)) {
                    cleanDir(finalDir)
                    if (backupDir.exists()) {
                        backupDir.renameTo(finalDir)
                    }
                    throw IllegalStateException("Model verification failed after install")
                }

                cleanDir(backupDir)
                cleanDir(tmpDir)
                setState(modelId, ModelDownloadState.Idle)
                refreshInstalledState()
                Log.i(TAG, "Installed ASR model '$modelId' into ${finalDir.absolutePath}")
            } catch (ce: CancellationException) {
                cleanDir(tmpDir)
                setState(modelId, ModelDownloadState.Idle)
                throw ce
            } catch (t: Throwable) {
                cleanDir(tmpDir)
                val msg = t.message?.takeIf { it.isNotBlank() } ?: "Download failed"
                Log.e(TAG, "Failed to install ASR model '$modelId': $msg", t)
                setState(modelId, ModelDownloadState.Failed(msg))
            } finally {
                activeJobs.remove(modelId)
            }
        }

        activeJobs[modelId] = job
    }

    fun cancelDownload(modelId: String) {
        activeJobs.remove(modelId)?.cancel()
        val tmpDir = File(ModelRegistry.getModelsRoot(appContext), ".tmp_$modelId")
        cleanDir(tmpDir)
        setState(modelId, ModelDownloadState.Idle)
    }

    /**
     * Deletes the downloaded directory for [modelId], refreshes installed state & byte accounting,
     * and if [modelId] was active in [HeloneSettingsStore], switches to a fallback model ID (or `""`).
     *
     * @return The new active model ID if the active model was switched, or `null` otherwise.
     */
    fun deleteModel(modelId: String): String? {
        cancelDownload(modelId)
        val modelDir = ModelRegistry.getModelDir(appContext, modelId)
        cleanDir(modelDir)
        setState(modelId, ModelDownloadState.Idle)
        refreshInstalledState()

        HeloneSettingsStore.init(appContext)
        val currentActive = HeloneSettingsStore.settings.value.activeAsrModelId
        if (currentActive != modelId) {
            return null
        }

        val installedList = _installedModelIds.value.toList()
        val fallbackId = ModelRegistry.pickFallbackModelId(installedList, excludedId = modelId) ?: ""
        HeloneSettingsStore.update(appContext) { it.copy(activeAsrModelId = fallbackId) }
        return fallbackId
    }

    /**
     * Recalculates [installedModelIds] and [totalUsedBytes] safely.
     */
    fun refreshInstalledState() {
        val installed = runCatching { ModelRegistry.getInstalledModelIds(appContext) }
            .getOrDefault(emptySet())
        val usedBytes = runCatching { computeDownloadedBytes(ModelRegistry.getModelsRoot(appContext)) }
            .getOrDefault(0L)
        _installedModelIds.value = installed
        _totalUsedBytes.value = usedBytes
    }

    private suspend fun downloadFile(modelId: String, urlString: String, target: File) {
        var connection: HttpURLConnection? = null
        try {
            var currentUrl = urlString
            var redirects = 0
            while (true) {
                coroutineContext.ensureActive()
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    instanceFollowRedirects = true
                    requestMethod = "GET"
                }
                val code = conn.responseCode
                if (code in 300..399 && redirects < MAX_REDIRECTS) {
                    val location = conn.getHeaderField("Location")
                        ?: throw IllegalStateException("Redirect missing Location header (HTTP $code)")
                    conn.disconnect()
                    currentUrl = location
                    redirects++
                    continue
                }
                if (code !in 200..299) {
                    conn.disconnect()
                    throw IllegalStateException("HTTP $code downloading model")
                }
                connection = conn
                break
            }

            val totalBytes = connection!!.contentLengthLong.coerceAtLeast(0L)
            var bytesRead = 0L
            setState(modelId, ModelDownloadState.Downloading(0f, 0L, totalBytes))

            BufferedInputStream(connection.inputStream, BUFFER_SIZE).use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    var lastReportTime = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        bytesRead += count
                        val now = System.currentTimeMillis()
                        if (now - lastReportTime >= PROGRESS_INTERVAL_MS || (totalBytes > 0L && bytesRead >= totalBytes)) {
                            lastReportTime = now
                            val progress = if (totalBytes > 0L) {
                                (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                            setState(modelId, ModelDownloadState.Downloading(progress, bytesRead, totalBytes))
                        }
                    }
                }
            }
        } finally {
            connection?.disconnect()
        }
    }

    private fun extractGzip(gzFile: File, targetFile: File) {
        GZIPInputStream(BufferedInputStream(FileInputStream(gzFile))).use { gis ->
            FileOutputStream(targetFile).use { fos ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = gis.read(buf)
                    if (n <= 0) break
                    fos.write(buf, 0, n)
                }
            }
        }
    }

    private fun extractZip(zipFile: File, destDir: File) {
        val canonicalDest = destDir.canonicalFile
        ZipInputStream(BufferedInputStream(FileInputStream(zipFile), BUFFER_SIZE)).use { zis ->
            var entry = zis.nextEntry
            val buffer = ByteArray(BUFFER_SIZE)
            while (entry != null) {
                val outFile = File(canonicalDest, entry.name).canonicalFile
                if (!outFile.path.startsWith(canonicalDest.path + File.separator) && outFile != canonicalDest) {
                    throw SecurityException("Blocked unsafe zip entry: ${entry.name}")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos ->
                        while (true) {
                            val count = zis.read(buffer)
                            if (count < 0) break
                            fos.write(buffer, 0, count)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    private fun extractTarBz2(archiveFile: File, destDir: File) {
        val exitCode = try {
            val process = ProcessBuilder("tar", "-xjf", archiveFile.absolutePath, "-C", destDir.absolutePath)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            val code = process.waitFor()
            if (code != 0) {
                throw IllegalStateException("tar.bz2 extraction failed (exit $code): ${output.take(240)}")
            }
            code
        } catch (ise: IllegalStateException) {
            throw ise
        } catch (t: Throwable) {
            throw IllegalStateException(
                "This device cannot extract .tar.bz2 archives natively (${t.message ?: "tar unavailable"}).",
                t
            )
        }
        if (exitCode != 0) {
            throw IllegalStateException("tar.bz2 extraction failed (exit $exitCode)")
        }
    }

    private fun resolvePayloadDir(extractDir: File, spec: AsrModelSpec): File {
        if (ModelRegistry.hasRequiredFilesInDir(extractDir, spec)) {
            return extractDir
        }
        val childDirs = extractDir.listFiles()?.filter { it.isDirectory }.orEmpty()
        if (childDirs.size == 1 && ModelRegistry.hasRequiredFilesInDir(childDirs.first(), spec)) {
            return childDirs.first()
        }
        return childDirs.firstOrNull { ModelRegistry.hasRequiredFilesInDir(it, spec) } ?: extractDir
    }

    private fun copyDirectory(source: File, target: File) {
        target.mkdirs()
        source.listFiles()?.forEach { child ->
            val dest = File(target, child.name)
            if (child.isDirectory) {
                copyDirectory(child, dest)
            } else {
                child.copyTo(dest, overwrite = true)
            }
        }
    }

    private fun computeDownloadedBytes(modelsRoot: File): Long {
        if (!modelsRoot.exists() || !modelsRoot.isDirectory) return 0L
        var total = 0L
        modelsRoot.listFiles()?.forEach { child ->
            if (!child.name.startsWith(".tmp_") && !child.name.startsWith(".bak_")) {
                total += child.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            }
        }
        return total
    }

    private fun cleanDir(dir: File) {
        if (dir.exists()) {
            runCatching { dir.deleteRecursively() }
        }
    }

    private fun setState(modelId: String, state: ModelDownloadState) {
        _downloadStates.update { current ->
            current + (modelId to state)
        }
    }

    private companion object {
        private const val TAG = "ModelDownloadManager"
        private const val BUFFER_SIZE = 32 * 1024
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 30_000
        private const val MAX_REDIRECTS = 5
        private const val PROGRESS_INTERVAL_MS = 120L
    }
}
