package com.janus.neural

import java.io.File
import java.io.FileInputStream
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

data class ModelOpResult(
    val ok: Boolean,
    val message: String,
    val filePath: String = "",
    val sha256: String = ""
)

/**
 * Abstract free-disk provider so storage checks are 100% unit-testable on JVM.
 */
fun interface StorageSpaceProvider {
    fun availableBytes(dir: File): Long
}

/**
 * Safe local GGUF model manager implementing:
 * - Private storage layout (<root>/<modelId>/<fileName>)
 * - Pre-check free space (size * 1.35 + 1.5 GiB OS safety margin)
 * - Explicit license acceptance gate
 * - HTTPS-only download policy enforcement
 * - Streaming SHA-256 verification before atomic promotion (.part -> .gguf)
 * - Safe deletion (calls NeuralCoreEngine.unloadModel() if model is currently loaded)
 */
class LocalModelManager(
    private val modelsRootDir: File,
    private val repository: ModelRepository,
    private val engine: NeuralCoreEngine,
    private val spaceProvider: StorageSpaceProvider = StorageSpaceProvider { dir ->
        if (!dir.exists()) dir.mkdirs()
        dir.usableSpace
    }
) {
    fun requiredFreeBytes(expectedSizeBytes: Long): Long {
        val withBuffer = (expectedSizeBytes.toDouble() * 1.35).toLong()
        return withBuffer + OS_SAFETY_MARGIN_BYTES
    }

    fun preflightDownloadCheck(modelId: String): ModelOpResult {
        val record = repository.get(modelId)
            ?: return ModelOpResult(false, "Modello '$modelId' non presente nel catalogo.")
        val spec = record.spec

        if (!record.isLicenseAccepted()) {
            return ModelOpResult(false, "Licenza non ancora accettata per '${spec.displayName}'.")
        }
        val urlErr = validateHttpsUrl(spec.downloadUrl)
        if (urlErr != null) {
            return ModelOpResult(false, urlErr)
        }
        if (spec.expectedSha256.isBlank() || spec.expectedSha256 == ModelRepository.HASH_PENDING) {
            return ModelOpResult(
                false,
                "Hash SHA-256 atteso mancante (PENDING_VERIFICATION). Impostare l'hash ufficiale prima del download."
            )
        }
        if (!spec.fileName.lowercase(Locale.US).endsWith(".gguf")) {
            return ModelOpResult(false, "Estensione non valida: atteso file .gguf.")
        }

        val needed = requiredFreeBytes(spec.expectedSizeBytes)
        val avail = spaceProvider.availableBytes(modelsRootDir)
        if (avail < needed) {
            return ModelOpResult(
                false,
                "Spazio insufficiente: disponibili ${avail / (1024 * 1024)} MB, richiesti ${needed / (1024 * 1024)} MB."
            )
        }
        return ModelOpResult(true, "Preflight superato per '${spec.displayName}'.")
    }

    fun modelFileFor(spec: LocalModelSpec): File =
        File(File(modelsRootDir, spec.id), spec.fileName)

    fun partFileFor(spec: LocalModelSpec): File =
        File(File(modelsRootDir, spec.id), "${spec.fileName}.part")

    /**
     * Resumable HTTPS download into a .part file (uses HTTP Range header when a partial file exists),
     * followed by mandatory SHA-256 verification and atomic promotion to the final .gguf path.
     * Supports cooperative cancellation without discarding valid downloaded bytes.
     */
    fun downloadModel(
        modelId: String,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false }
    ): ModelOpResult {
        val preflight = preflightDownloadCheck(modelId)
        if (!preflight.ok) return preflight

        val record = repository.get(modelId)
            ?: return ModelOpResult(false, "Modello '$modelId' non presente nel catalogo.")
        val spec = record.spec
        val part = partFileFor(spec)
        part.parentFile?.mkdirs()

        val existingBytes = if (part.exists()) part.length() else 0L
        repository.updateState(modelId, LocalModelState.DOWNLOADING)

        var conn: java.net.HttpURLConnection? = null
        try {
            val url = URL(spec.downloadUrl)
            conn = (url.openConnection() as java.net.HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15000
                readTimeout = 30000
                if (existingBytes > 0L) {
                    setRequestProperty("Range", "bytes=$existingBytes-")
                }
            }
            val code = conn.responseCode
            val resume = (code == java.net.HttpURLConnection.HTTP_PARTIAL && existingBytes > 0L)
            if (code != java.net.HttpURLConnection.HTTP_OK && !resume) {
                val msg = "Download fallito: HTTP $code"
                repository.updateState(modelId, LocalModelState.NOT_DOWNLOADED, lastError = msg)
                return ModelOpResult(false, msg)
            }

            val startOffset = if (resume) existingBytes else 0L
            val contentLen = conn.contentLengthLong
            val totalBytes = if (contentLen > 0L) startOffset + contentLen else spec.expectedSizeBytes
            var downloaded = startOffset

            java.io.RandomAccessFile(part, "rw").use { raf ->
                if (resume) raf.seek(startOffset) else raf.setLength(0L)
                conn.inputStream.use { input ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (isCancelled()) {
                            repository.updateState(modelId, LocalModelState.NOT_DOWNLOADED, lastError = "Download annullato (riprendibile)")
                            return ModelOpResult(false, "Download annullato: parziale salvato ($downloaded byte).", part.absolutePath)
                        }
                        val read = input.read(buf)
                        if (read <= 0) break
                        raf.write(buf, 0, read)
                        downloaded += read
                        onProgress(downloaded, totalBytes)
                    }
                }
            }
        } catch (e: Exception) {
            val msg = "Errore download: ${e.message ?: "errore di rete"}"
            repository.updateState(modelId, LocalModelState.NOT_DOWNLOADED, lastError = msg)
            return ModelOpResult(false, msg)
        } finally {
            conn?.disconnect()
        }

        return verifyAndInstallStagedFile(modelId, part)
    }

    /**
     * Verifies a staged .part file against the expected SHA-256 hash and promotes it atomically
     * to the final .gguf path ONLY if the hash matches. Deletes the corrupt .part file on mismatch.
     */
    fun verifyAndInstallStagedFile(modelId: String, stagedFile: File): ModelOpResult {
        val record = repository.get(modelId)
            ?: return ModelOpResult(false, "Modello '$modelId' non presente nel catalogo.")
        val spec = record.spec

        if (!record.isLicenseAccepted()) {
            return ModelOpResult(false, "Licenza non ancora accettata per '${spec.displayName}'.")
        }
        if (spec.expectedSha256.isBlank() || spec.expectedSha256 == ModelRepository.HASH_PENDING) {
            return ModelOpResult(false, "Hash SHA-256 ufficiale mancante: installazione bloccata.")
        }
        if (!stagedFile.exists() || !stagedFile.isFile) {
            return ModelOpResult(false, "File temporaneo non trovato: ${stagedFile.absolutePath}")
        }

        repository.updateState(modelId, LocalModelState.VERIFYING)
        val actualHash = computeSha256(stagedFile)
        val expectedHash = spec.expectedSha256.trim().lowercase(Locale.US)
        if (actualHash != expectedHash) {
            stagedFile.delete()
            val msg = "SHA-256 non corrispondente (atteso ${expectedHash.take(12)}..., ottenuto ${actualHash.take(12)}...). File eliminato."
            repository.updateState(modelId, LocalModelState.ERROR_CORRUPTED, lastError = msg)
            return ModelOpResult(false, msg, sha256 = actualHash)
        }

        val target = modelFileFor(spec)
        target.parentFile?.mkdirs()

        // Preserve previous version until rename succeeds for safe atomic update.
        val backup = if (target.exists()) File(target.parentFile, "${spec.fileName}.bak") else null
        if (backup != null) {
            if (backup.exists()) backup.delete()
            if (!target.renameTo(backup)) {
                return ModelOpResult(false, "Impossibile preparare il backup atomico del modello esistente.")
            }
        }

        return if (stagedFile.renameTo(target)) {
            backup?.delete()
            repository.updateState(
                modelId = modelId,
                newState = LocalModelState.READY_UNLOADED,
                localPath = target.absolutePath,
                verifiedSha256 = actualHash,
                lastError = ""
            )
            ModelOpResult(true, "Modello verificato (SHA-256 OK) e installato.", target.absolutePath, actualHash)
        } else {
            // Roll back previous version if atomic rename fails.
            if (backup != null && backup.exists()) {
                backup.renameTo(target)
            }
            val msg = "Errore durante la promozione atomica di ${target.name}."
            repository.updateState(modelId, LocalModelState.ERROR_CORRUPTED, lastError = msg)
            ModelOpResult(false, msg)
        }
    }

    /**
     * Safely unloads the model if active in NeuralCoreEngine before deleting the local file.
     */
    fun removeModel(modelId: String): ModelOpResult {
        val record = repository.get(modelId)
            ?: return ModelOpResult(false, "Modello '$modelId' non presente nel catalogo.")

        if (engine.isModelLoaded(modelId)) {
            engine.unloadModel()
        }

        val modelDir = File(modelsRootDir, record.spec.id)
        val file = modelFileFor(record.spec)
        val part = partFileFor(record.spec)
        if (file.exists()) file.delete()
        if (part.exists()) part.delete()
        if (modelDir.exists() && modelDir.listFiles().isNullOrEmpty()) {
            modelDir.delete()
        }

        repository.updateState(
            modelId = modelId,
            newState = LocalModelState.REMOVED,
            localPath = "",
            verifiedSha256 = "",
            lastError = ""
        )
        return ModelOpResult(true, "Modello '${record.spec.displayName}' scaricato e rimosso in sicurezza.")
    }

    companion object {
        const val OS_SAFETY_MARGIN_BYTES: Long = 1_500_000_000L // 1.5 GB margine di sicurezza OS

        fun validateHttpsUrl(rawUrl: String): String? {
            val clean = rawUrl.trim()
            if (clean.isEmpty()) return "URL download vuoto."
            val parsed = try {
                URL(clean)
            } catch (_: Exception) {
                return "URL download non valido."
            }
            if (!parsed.protocol.equals("https", ignoreCase = true)) {
                return "Protocollo '${parsed.protocol}' rifiutato: il download dei modelli richiede HTTPS."
            }
            if (parsed.host.isNullOrBlank()) return "Host mancante nell'URL di download."
            return null
        }

        fun computeSha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            FileInputStream(file).use { fis ->
                while (true) {
                    val read = fis.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
