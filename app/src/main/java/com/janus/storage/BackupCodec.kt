package com.janus.storage

import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure-JVM validation and schema specification for JANUS full 11-table JSON backup/restore.
 * Credentials/API keys are strictly excluded from backups.
 */
object BackupCodec {
    const val SCHEMA_VERSION = 1

    val REQUIRED_SECTIONS = listOf(
        "identityVersions",
        "memories",
        "cognitiveGenome",
        "models",
        "researchItems",
        "governancePermissions",
        "governanceApprovals",
        "evolutionProposals",
        "networkNodes",
        "events",
        "conversations"
    )

    sealed class ValidationResult {
        data class Valid(val root: JSONObject) : ValidationResult()
        data class Invalid(val reason: String) : ValidationResult()
    }

    fun validate(rawJson: String): ValidationResult {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return ValidationResult.Invalid("Backup JSON vuoto.")
        val root = try {
            JSONObject(trimmed)
        } catch (e: Exception) {
            return ValidationResult.Invalid("JSON malformato: ${e.message}")
        }
        if (root.optString("system", "") != "JANUS") {
            return ValidationResult.Invalid("Campo 'system' mancante o diverso da 'JANUS'.")
        }
        val schema = root.optInt("schemaVersion", -1)
        if (schema != SCHEMA_VERSION) {
            return ValidationResult.Invalid("schemaVersion non supportato: $schema (atteso $SCHEMA_VERSION).")
        }
        for (section in REQUIRED_SECTIONS) {
            val arr = root.optJSONArray(section)
                ?: return ValidationResult.Invalid("Sezione obbligatoria mancante o non valida: '$section'.")
            for (i in 0 until arr.length()) {
                if (arr.optJSONObject(i) == null) {
                    return ValidationResult.Invalid("Elemento non valido alla posizione $i in '$section'.")
                }
            }
        }
        // Reject backups containing obvious credential fields to protect secret hygiene.
        val lower = trimmed.lowercase()
        if (lower.contains("\"apikey\"") || lower.contains("\"api_key\"")) {
            return ValidationResult.Invalid("Il backup contiene campi credenziali non ammessi ('apiKey').")
        }
        return ValidationResult.Valid(root)
    }

    fun requireNonBlank(obj: JSONObject, key: String, section: String): String {
        val v = obj.optString(key, "").trim()
        require(v.isNotEmpty()) { "Campo '$key' mancante in '$section'." }
        return v
    }

    fun countAllRecords(root: JSONObject): Int =
        REQUIRED_SECTIONS.sumOf { root.optJSONArray(it)?.length() ?: 0 }
}

data class RestoreReport(
    val ok: Boolean,
    val message: String,
    val restoredRecords: Int = 0
)
