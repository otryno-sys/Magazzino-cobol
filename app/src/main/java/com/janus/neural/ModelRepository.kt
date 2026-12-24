package com.janus.neural

/**
 * Metadata and lifecycle state for a local GGUF model managed by JANUS.
 * No model is marked DOWNLOADED or VERIFIED until present on disk with a matching SHA-256.
 */
enum class LocalModelState {
    NOT_DOWNLOADED,
    DOWNLOADING,
    VERIFYING,
    READY_UNLOADED,
    LOADED,
    ERROR_CORRUPTED,
    REMOVED
}

data class LocalModelSpec(
    val id: String,
    val displayName: String,
    val parameterClass: String,
    val quantization: String,
    val fileName: String,
    val downloadUrl: String,
    val expectedSizeBytes: Long,
    val expectedSha256: String,
    val estimatedRamMb: Long,
    val defaultContextTokens: Int,
    val licenseName: String,
    val licenseUrl: String,
    val provenanceNote: String,
    val isSmokeTestCandidate: Boolean = false
)

data class LocalModelRecord(
    val spec: LocalModelSpec,
    val state: LocalModelState,
    val localPath: String = "",
    val verifiedSha256: String = "",
    val licenseAcceptedAt: Long = 0L,
    val lastError: String = ""
) {
    fun isLicenseAccepted(): Boolean = licenseAcceptedAt > 0L
}

/**
 * Catalog and metadata registry for local GGUF models.
 * Phase 2a does NOT download any model and does NOT invent SHA-256 hashes:
 * hashes marked "PENDING_VERIFICATION" MUST be replaced with official upstream SHA-256
 * before any automated download/activation is permitted.
 */
class ModelRepository {

    private val records = linkedMapOf<String, LocalModelRecord>()

    init {
        CANDIDATE_MODELS.forEach { spec ->
            records[spec.id] = LocalModelRecord(
                spec = spec,
                state = LocalModelState.NOT_DOWNLOADED
            )
        }
    }

    fun listAll(): List<LocalModelRecord> = records.values.toList()

    fun get(modelId: String): LocalModelRecord? = records[modelId]

    fun registerCustom(spec: LocalModelSpec): String? {
        if (spec.id.isBlank()) return "ID modello vuoto."
        if (spec.fileName.isBlank() || !spec.fileName.lowercase().endsWith(".gguf")) {
            return "fileName non valido: atteso file .gguf"
        }
        if (spec.expectedSizeBytes <= 0L) return "expectedSizeBytes deve essere > 0."
        records[spec.id] = LocalModelRecord(spec = spec, state = LocalModelState.NOT_DOWNLOADED)
        return null
    }

    fun acceptLicense(modelId: String, timestampMs: Long = System.currentTimeMillis()): Boolean {
        val current = records[modelId] ?: return false
        records[modelId] = current.copy(licenseAcceptedAt = timestampMs)
        return true
    }

    fun updateState(
        modelId: String,
        newState: LocalModelState,
        localPath: String = records[modelId]?.localPath ?: "",
        verifiedSha256: String = records[modelId]?.verifiedSha256 ?: "",
        lastError: String = ""
    ): Boolean {
        val current = records[modelId] ?: return false
        records[modelId] = current.copy(
            state = newState,
            localPath = localPath,
            verifiedSha256 = verifiedSha256,
            lastError = lastError
        )
        return true
    }

    companion object {
        const val HASH_PENDING = "PENDING_VERIFICATION"

        /**
         * Initial candidate catalog from JEP-000002 / feasibility study.
         * Explicitly NOT downloaded and NOT verified with upstream SHA-256 yet.
         */
        val CANDIDATE_MODELS: List<LocalModelSpec> = listOf(
            LocalModelSpec(
                id = "qwen2.5-1.5b-instruct-q4_k_m",
                displayName = "Qwen2.5-1.5B-Instruct (Q4_K_M)",
                parameterClass = "1.5B",
                quantization = "Q4_K_M",
                fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
                downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
                expectedSizeBytes = 1_117_320_736L, // verificato da API ufficiale Hugging Face
                expectedSha256 = "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e",
                estimatedRamMb = 1800L,
                defaultContextTokens = 2048,
                licenseName = "Apache-2.0 (verificato su card ufficiale Qwen/Qwen2.5-1.5B-Instruct-GGUF)",
                licenseUrl = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF",
                provenanceNote = "Metadati e SHA-256 verificati via Hugging Face API il 2026-12-24 (non ancora scaricato sul dispositivo).",
                isSmokeTestCandidate = true
            ),
            LocalModelSpec(
                id = "qwen2.5-3b-instruct-q4_k_m",
                displayName = "Qwen2.5-3B-Instruct (Q4_K_M)",
                parameterClass = "3.1B",
                quantization = "Q4_K_M",
                fileName = "qwen2.5-3b-instruct-q4_k_m.gguf",
                downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf",
                expectedSizeBytes = 2_100_000_000L, // stima prudenziale ~1.95 GiB
                expectedSha256 = HASH_PENDING,
                estimatedRamMb = 3100L,
                defaultContextTokens = 2048,
                licenseName = "Qwen Research / Apache 2.0 (verificare card ufficiale prima del download)",
                licenseUrl = "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF",
                provenanceNote = "Candidato comparativo successivo (non ancora scaricato).",
                isSmokeTestCandidate = false
            )
        )
    }
}
