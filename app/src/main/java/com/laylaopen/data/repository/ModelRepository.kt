package com.laylaopen.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.laylaopen.domain.model.ArchiveType
import com.laylaopen.domain.model.CatalogModel
import com.laylaopen.domain.model.ModelCatalog
import com.laylaopen.domain.model.ModelKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit

data class ModelInstallState(
    val model: CatalogModel,
    val installed: Boolean,
    val path: String?,
    val sizeBytes: Long
)

data class DownloadProgressState(
    val modelId: String? = null,
    val downloading: Boolean = false,
    val processed: Long = 0,
    val total: Long = 0,
    val phase: String = ""
)

data class ImportedModel(val path: String, val name: String, val sizeBytes: Long)

class ModelRepository(
    private val context: Context,
    private val settingsRepository: SettingsRepository
) {
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    val modelsRoot: File = File(context.filesDir, "models").apply { mkdirs() }

    private val _installStates = MutableStateFlow<List<ModelInstallState>>(emptyList())
    val installStates: StateFlow<List<ModelInstallState>> = _installStates.asStateFlow()

    private val _progress = MutableStateFlow(DownloadProgressState())
    val progress: StateFlow<DownloadProgressState> = _progress.asStateFlow()

    fun absolutePath(model: CatalogModel): File = File(modelsRoot, model.targetPath)

    /** User-imported model files (not part of the downloadable catalog). */
    fun importedModels(): List<ImportedModel> {
        val dir = File(modelsRoot, "imported")
        return (dir.listFiles()?.filter { it.isFile } ?: emptyList())
            .sortedByDescending { it.lastModified() }
            .map { ImportedModel(it.absolutePath, it.name, it.length()) }
    }

    /** Deletes an imported file, but only when it really lives inside the app's import folder. */
    suspend fun deleteImported(path: String) = withContext(Dispatchers.IO) {
        val root = File(modelsRoot, "imported").canonicalFile
        val file = File(path).canonicalFile
        if (!file.path.startsWith(root.path + File.separator)) return@withContext
        if (!file.delete()) return@withContext
        val absolute = file.absolutePath
        val current = settingsRepository.settings.first()
        when {
            current.llmModelPath == absolute -> settingsRepository.setLlmModelPath("")
            current.sdModelPath == absolute -> settingsRepository.setSdModelPath("")
            current.embeddingModelPath == absolute -> settingsRepository.setEmbedding("", "")
            current.sttDir == absolute || current.sttDir == file.parent -> settingsRepository.setSttDir("")
        }
    }

    private fun installedDirectory(model: CatalogModel): File? =
        model.installedDir?.let { File(modelsRoot, it) }

    private fun isInstalled(model: CatalogModel): Boolean {
        val dir = installedDirectory(model)
        if (dir != null) {
            return dir.isDirectory && dir.listFiles()?.any { it.isFile && it.name.endsWith(".onnx") } == true
        }
        if (!absolutePath(model).isFile) return false
        return model.extraFiles.all { File(modelsRoot, it.targetPath).isFile }
    }

    suspend fun refresh() = withContext(Dispatchers.IO) {
        _installStates.value = ModelCatalog.models.map { model ->
            val installed = isInstalled(model)
            val path = when {
                !installed -> null
                installedDirectory(model) != null -> installedDirectory(model)!!.absolutePath
                else -> absolutePath(model).absolutePath
            }
            ModelInstallState(model, installed, path, approximateInstalledSize(model))
        }
    }

    private fun approximateInstalledSize(model: CatalogModel): Long {
        val dir = modelsRoot
        var total = 0L
        runCatching {
            val primary = absolutePath(model)
            if (primary.isFile) total += primary.length()
            model.extraFiles.forEach { extra ->
                val f = File(dir, extra.targetPath)
                if (f.isFile) total += f.length()
            }
            installedDirectory(model)?.let { d ->
                if (d.isDirectory) d.walkTopDown().filter { it.isFile }.forEach { total += it.length() }
            }
        }
        return total
    }

    /**
     * Downloads (or resumes downloading) [model] into the app's private models directory and
     * extracts archives when needed. Progress is published through [progress].
     */
    suspend fun download(model: CatalogModel) = withContext(Dispatchers.IO) {
        if (_progress.value.downloading) return@withContext
        try {
            _progress.value = DownloadProgressState(model.id, true, 0, model.approxSizeBytes, "Preparing")
            val target = absolutePath(model)
            target.parentFile?.mkdirs()
            val part = File(target.parentFile, target.name + ".part")
            val expectedTotal = downloadFile(model.url, part, model.approxSizeBytes) { done, total ->
                _progress.value = DownloadProgressState(
                    modelId = model.id,
                    downloading = true,
                    processed = done,
                    total = total,
                    phase = if (total > 0) "Downloading" else "Downloading"
                )
            }

            // Handle archive models (tar.bz2) before publishing complete.
            if (model.archive == ArchiveType.TAR_BZ2 && model.extractDir != null) {
                _progress.value = DownloadProgressState(model.id, true, expectedTotal, expectedTotal, "Extracting")
                val destRoot = File(modelsRoot, model.extractDir)
                destRoot.mkdirs()
                extractTarBz2(part, destRoot) { done, total ->
                    _progress.value = DownloadProgressState(model.id, true, done, total.coerceAtLeast(done), "Extracting")
                }
                part.delete()
            } else {
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
            }

            // Auxiliary files (embedding vocab etc.).
            model.extraFiles.forEachIndexed { index, extra ->
                val dest = File(modelsRoot, extra.targetPath)
                dest.parentFile?.mkdirs()
                val tmp = File(dest.parentFile, dest.name + ".part")
                downloadFile(extra.url, tmp, 0) { done, total ->
                    _progress.value = DownloadProgressState(
                        model.id, true, done, total, "Downloading ${extra.targetPath.substringAfterLast('/')} (${index + 1}/${model.extraFiles.size})"
                    )
                }
                if (dest.exists()) dest.delete()
                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, overwrite = true)
                    tmp.delete()
                }
            }

            applyToSettings(model)
            _progress.value = DownloadProgressState()
            refresh()
        } catch (t: Throwable) {
            _progress.value = DownloadProgressState()
            if (t is kotlinx.coroutines.CancellationException) throw t
            throw t
        }
    }

    private suspend fun applyToSettings(model: CatalogModel) {
        when (model.kind) {
            ModelKind.LLM -> settingsRepository.setLlmModelPath(absolutePath(model).absolutePath)
            ModelKind.SD -> settingsRepository.setSdModelPath(absolutePath(model).absolutePath)
            ModelKind.EMBEDDING -> {
                val vocab = model.extraFiles.firstOrNull { it.targetPath.endsWith("vocab.txt") }
                if (vocab != null) {
                    settingsRepository.setEmbedding(
                        absolutePath(model).absolutePath,
                        File(modelsRoot, vocab.targetPath).absolutePath
                    )
                }
            }
            ModelKind.STT -> {
                installedDirectory(model)?.let { settingsRepository.setSttDir(it.absolutePath) }
            }
        }
    }

    /**
     * Streams [url] into [dest], resuming from an existing `.part` file when possible.
     * Returns the final file size.
     */
    private suspend fun downloadFile(
        url: String,
        dest: File,
        expectedSize: Long,
        onProgress: (Long, Long) -> Unit
    ): Long {
        val existing = if (dest.isFile) dest.length() else 0L
        val builder = Request.Builder().url(url).header("User-Agent", "LaylaOpen/1.0 (Android; clean-room client)")
        if (existing > 0L) builder.header("Range", "bytes=$existing-")
        val call = http.newCall(builder.build())
        // Make a cancelled coroutine interrupt a blocked connection/read immediately instead of
        // waiting for OkHttp's 30–60s timeouts.
        currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause != null) call.cancel()
        }
        call.execute().use { response ->
            if (!response.isSuccessful) {
                if (response.code == 416) {
                    // Already fully downloaded (or the partial file is stale).
                    if (expectedSize > 0 && existing >= expectedSize) {
                        onProgress(existing, existing)
                        return existing
                    }
                    dest.delete()
                    throw IllegalStateException("Download resume failed; please retry")
                }
                throw IllegalStateException("Download failed (HTTP ${response.code}) for $url")
            }
            val body = response.body ?: throw IllegalStateException("Empty response body")
            val append = response.code == 206 && existing > 0L
            val contentLength = body.contentLength()
            val total = if (append) existing + contentLength.coerceAtLeast(0) else contentLength.coerceAtLeast(0)
            val out = FileOutputStream(dest, append)
            try {
                val input = body.byteStream()
                val buffer = ByteArray(128 * 1024)
                var written = if (append) existing else 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    written += read
                    onProgress(written, if (total > 0) total else expectedSize)
                }
                out.flush()
                val finalSize = dest.length()
                if (expectedSize > 0 && finalSize < expectedSize) {
                    // Do not publish a truncated model as "installed". Keep the partial file so a
                    // retry can resume it, but report the problem to the user.
                    throw IllegalStateException(
                        "Download incomplete ($finalSize of $expectedSize bytes). Retry to resume."
                    )
                }
                return finalSize
            } finally {
                runCatching { out.close() }
            }
        }
    }

    private suspend fun extractTarBz2(
        archive: File,
        destRoot: File,
        onProgress: (Long, Long) -> Unit
    ) {
        val rootPath = destRoot.canonicalFile
        val total = archive.length().coerceAtLeast(1)
        var processed = 0L
        archive.inputStream().use { fileIn ->
            BufferedInputStream(fileIn).use { buffered ->
                BZip2CompressorInputStream(buffered, true).use { bzip ->
                    TarArchiveInputStream(bzip).use { tar ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val entry = tar.nextEntry ?: break
                            val name = entry.name.trimStart('/', '\\')
                            if (name.isEmpty()) continue
                            val outFile = File(destRoot, name)
                            val canonical = outFile.canonicalFile
                            if (!canonical.path.startsWith(rootPath.path + File.separator) && canonical != rootPath) {
                                continue // Reject path traversal.
                            }
                            if (entry.isDirectory) {
                                canonical.mkdirs()
                            } else {
                                canonical.parentFile?.mkdirs()
                                FileOutputStream(canonical).use { out ->
                                    val buffer = ByteArray(128 * 1024)
                                    while (true) {
                                        val read = tar.read(buffer)
                                        if (read < 0) break
                                        out.write(buffer, 0, read)
                                        processed += read
                                        onProgress(processed.coerceAtMost(total), total)
                                    }
                                }
                            }
                            onProgress(processed.coerceAtMost(total), total)
                        }
                    }
                }
            }
        }
    }

    /** Deletes a downloaded model and its auxiliary files. */
    suspend fun delete(model: CatalogModel) = withContext(Dispatchers.IO) {
        if (_progress.value.downloading) return@withContext
        val primary = absolutePath(model)
        runCatching { primary.delete() }
        runCatching { File(primary.parentFile, primary.name + ".part").delete() }
        model.extraFiles.forEach { extra ->
            val f = File(modelsRoot, extra.targetPath)
            runCatching { f.delete() }
            runCatching { File(f.parentFile, f.name + ".part").delete() }
        }
        installedDirectory(model)?.let { dir ->
            if (dir.isDirectory) runCatching { dir.deleteRecursively() }
        }
        clearSettingsIfPointingTo(model)
        refresh()
    }

    private suspend fun clearSettingsIfPointingTo(model: CatalogModel) {
        // Only clear paths that no longer exist so other models stay selected.
        when (model.kind) {
            ModelKind.LLM -> {
                val current = absolutePath(model).absolutePath
                if (!File(current).exists()) settingsRepository.setLlmModelPath("")
            }
            ModelKind.SD -> {
                val current = absolutePath(model).absolutePath
                if (!File(current).exists()) settingsRepository.setSdModelPath("")
            }
            ModelKind.EMBEDDING -> {
                val current = File(modelsRoot, model.targetPath)
                if (!current.exists()) settingsRepository.setEmbedding("", "")
            }
            ModelKind.STT -> {
                val current = installedDirectory(model)
                if (current == null || !current.exists()) settingsRepository.setSttDir("")
            }
        }
    }

    /** Copies a user-picked file into `models/imported/` and selects it for [kind]. */
    suspend fun importLocal(uri: Uri, kind: ModelKind, onProgress: (Long, Long) -> Unit): String =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val displayName = queryDisplayName(uri) ?: "imported-${System.currentTimeMillis()}"
            val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(120)
            val dir = File(modelsRoot, "imported").apply { mkdirs() }
            val dest = uniqueFile(dir, safeName)
            val input: InputStream = resolver.openInputStream(uri)
                ?: throw IllegalStateException("Unable to open selected file")
            try {
                input.use { ins ->
                    FileOutputStream(dest).use { out ->
                        val buffer = ByteArray(128 * 1024)
                        var written = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = ins.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            written += read
                            onProgress(written, 0)
                        }
                    }
                }
            } catch (t: Throwable) {
                runCatching { dest.delete() }
                throw t
            }
            when (kind) {
                ModelKind.LLM -> settingsRepository.setLlmModelPath(dest.absolutePath)
                ModelKind.SD -> settingsRepository.setSdModelPath(dest.absolutePath)
                ModelKind.EMBEDDING -> {
                    // An imported embedding model needs a matching vocab.txt next to it.
                    val vocab = File(dest.parentFile, dest.nameWithoutExtension + ".vocab.txt")
                    if (vocab.isFile) settingsRepository.setEmbedding(dest.absolutePath, vocab.absolutePath)
                    else settingsRepository.setEmbedding(dest.absolutePath, "")
                }
                ModelKind.STT -> settingsRepository.setSttDir(dest.parentFile?.absolutePath ?: dest.absolutePath)
            }
            dest.absolutePath
        }

    private fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = candidate.nameWithoutExtension
        val ext = candidate.extension
        var i = 1
        while (candidate.exists()) {
            val next = if (ext.isNotEmpty()) "$base-$i.$ext" else "$base-$i"
            candidate = File(dir, next)
            i++
        }
        return candidate
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }
}
