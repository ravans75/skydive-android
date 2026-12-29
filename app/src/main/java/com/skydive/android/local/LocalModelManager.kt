package com.skydive.android.local

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class ModelDownloadState(
    val activeModelId: String? = null,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val statusText: String = "",
    val error: String? = null
) {
    val isDownloading: Boolean get() = activeModelId != null
    val progress: Float
        get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Downloads, resumes, imports, lists, and deletes `.litertlm` models inside `filesDir/models/`.
 * Never bundles giant weights inside the APK.
 */
class LocalModelManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val modelsDir: File = File(context.filesDir, "models").apply { mkdirs() }

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private var downloadJob: Job? = null

    private val _downloadState = MutableStateFlow(ModelDownloadState())
    val downloadState: StateFlow<ModelDownloadState> = _downloadState.asStateFlow()

    private val _downloadedIds = MutableStateFlow<Set<String>>(scanDownloadedIds())
    val downloadedIds: StateFlow<Set<String>> = _downloadedIds.asStateFlow()

    private val _importedCustomPath = MutableStateFlow<String?>(findImportedCustomFile()?.absolutePath)
    val importedCustomPath: StateFlow<String?> = _importedCustomPath.asStateFlow()

    fun modelFile(spec: LocalModelSpec): File = File(modelsDir, spec.fileName)

    fun partialFile(spec: LocalModelSpec): File = File(modelsDir, "${spec.fileName}.part")

    fun resolveModelPath(selectedModelId: String, customModelPath: String): String? {
        if (customModelPath.isNotBlank() && File(customModelPath).exists()) {
            return customModelPath
        }
        val spec = LocalModelCatalog.byId(selectedModelId) ?: return null
        val file = modelFile(spec)
        return if (file.exists() && file.length() > 1024L * 1024L) file.absolutePath else null
    }

    fun getAvailableBytes(): Long = runCatching {
        val stat = StatFs(modelsDir.absolutePath)
        stat.availableBytes
    }.getOrDefault(0L)

    fun getDownloadedSize(spec: LocalModelSpec): Long {
        val done = modelFile(spec)
        if (done.exists()) return done.length()
        val part = partialFile(spec)
        return if (part.exists()) part.length() else 0L
    }

    fun startDownload(spec: LocalModelSpec) {
        if (_downloadState.value.isDownloading) {
            cancelDownload()
        }

        val free = getAvailableBytes()
        val existingPart = partialFile(spec).let { if (it.exists()) it.length() else 0L }
        val remainingNeeded = (spec.expectedSizeBytes - existingPart).coerceAtLeast(0L) + 128L * 1024L * 1024L
        if (free in 1 until remainingNeeded) {
            _downloadState.value = ModelDownloadState(
                error = "Not enough storage: need ${formatBytes(remainingNeeded)}, have ${formatBytes(free)}."
            )
            return
        }

        downloadJob = scope.launch {
            val dest = modelFile(spec)
            val part = partialFile(spec)
            var existingBytes = if (part.exists()) part.length() else 0L

            _downloadState.value = ModelDownloadState(
                activeModelId = spec.id,
                bytesDownloaded = existingBytes,
                totalBytes = spec.expectedSizeBytes,
                statusText = if (existingBytes > 0L) "Resuming ${spec.name}..." else "Starting ${spec.name}..."
            )

            try {
                val reqBuilder = Request.Builder().url(spec.downloadUrl)
                if (existingBytes > 0L) {
                    reqBuilder.addHeader("Range", "bytes=$existingBytes-")
                }

                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (resp.code == 416) {
                        // Already complete
                        if (part.exists()) part.renameTo(dest)
                        refreshCatalog()
                        _downloadState.value = ModelDownloadState(statusText = "${spec.name} ready!")
                        return@launch
                    }
                    if (resp.code !in 200..299) {
                        error("Download failed (HTTP ${resp.code})")
                    }

                    val isResumed = resp.code == 206
                    if (!isResumed) {
                        existingBytes = 0L
                    }
                    val body = resp.body ?: error("Empty response body")
                    val contentLen = body.contentLength()
                    val totalBytes = if (contentLen > 0L) existingBytes + contentLen else spec.expectedSizeBytes

                    body.byteStream().use { input ->
                        FileOutputStream(part, isResumed).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            var downloaded = existingBytes
                            var lastReportMs = System.currentTimeMillis()
                            var bytesSinceReport = 0L

                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                if (downloadJob?.isActive != true) {
                                    throw CancellationException("Cancelled")
                                }
                                output.write(buffer, 0, read)
                                downloaded += read
                                bytesSinceReport += read

                                val now = System.currentTimeMillis()
                                val elapsed = now - lastReportMs
                                if (elapsed >= 300L) {
                                    val speed = (bytesSinceReport * 1000L) / elapsed
                                    _downloadState.value = ModelDownloadState(
                                        activeModelId = spec.id,
                                        bytesDownloaded = downloaded,
                                        totalBytes = totalBytes,
                                        speedBytesPerSec = speed,
                                        statusText = "${formatBytes(downloaded)} / ${formatBytes(totalBytes)} (${formatBytes(speed)}/s)"
                                    )
                                    lastReportMs = now
                                    bytesSinceReport = 0L
                                }
                            }
                            output.flush()
                        }
                    }
                }

                if (dest.exists()) dest.delete()
                if (!part.renameTo(dest)) {
                    error("Could not finalize downloaded model file.")
                }

                refreshCatalog()
                _downloadState.value = ModelDownloadState(statusText = "${spec.name} downloaded and ready!")
            } catch (_: CancellationException) {
                _downloadState.value = ModelDownloadState(statusText = "Paused — tap Download to resume.")
            } catch (t: Throwable) {
                _downloadState.value = ModelDownloadState(
                    error = "Download error: ${t.message ?: "check internet connection"}"
                )
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
    }

    fun deleteModel(spec: LocalModelSpec) {
        if (_downloadState.value.activeModelId == spec.id) {
            cancelDownload()
        }
        runCatching { modelFile(spec).delete() }
        runCatching { partialFile(spec).delete() }
        refreshCatalog()
    }

    suspend fun importLocalModel(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = resolveDisplayName(uri)?.takeIf { it.endsWith(".litertlm", ignoreCase = true) }
                ?: "custom_imported.litertlm"
            val target = File(modelsDir, fileName)
            val tmp = File(modelsDir, "$fileName.part")

            _downloadState.value = ModelDownloadState(
                activeModelId = "import",
                statusText = "Importing $fileName..."
            )

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tmp).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                    output.flush()
                }
            } ?: error("Cannot read selected file.")

            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) error("Could not save imported model.")

            refreshCatalog()
            _importedCustomPath.value = target.absolutePath
            _downloadState.value = ModelDownloadState(statusText = "Imported $fileName!")
            target.absolutePath
        }.onFailure { err ->
            _downloadState.value = ModelDownloadState(error = "Import failed: ${err.message}")
        }
    }

    fun refreshCatalog() {
        _downloadedIds.value = scanDownloadedIds()
        _importedCustomPath.value = findImportedCustomFile()?.absolutePath
    }

    private fun scanDownloadedIds(): Set<String> {
        return LocalModelCatalog.MODELS
            .filter { spec ->
                val f = modelFile(spec)
                f.exists() && f.length() > 1024L * 1024L
            }
            .map { it.id }
            .toSet()
    }

    private fun findImportedCustomFile(): File? {
        val knownNames = LocalModelCatalog.MODELS.map { it.fileName }.toSet()
        return modelsDir.listFiles()
            ?.firstOrNull { it.isFile && it.name.endsWith(".litertlm", ignoreCase = true) && it.name !in knownNames }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameCol = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameCol >= 0 && cursor.moveToFirst()) cursor.getString(nameCol) else null
            }
        }.getOrNull()
    }
}
