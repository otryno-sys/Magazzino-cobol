package com.janus.memory

import com.janus.model.MemoryEntry
import com.janus.model.MemoryType
import com.janus.observability.ObservabilityEngine
import com.janus.security.CredentialVault
import com.janus.storage.JanusDatabase

/**
 * J-MEM — Memory Engine.
 * Supports WORKING, EPISODIC, SEMANTIC, PROCEDURAL, RESEARCH, and locked IDENTITY memories
 * with provenance tracking and automatic secret redaction.
 */
class MemoryEngine(
    private val db: JanusDatabase,
    private val obs: ObservabilityEngine
) {
    fun store(type: MemoryType, content: String, provenance: String): String {
        val safeContent = CredentialVault.redactSecrets(content)
        val id = db.addMemory(type, safeContent, provenance, locked = type == MemoryType.IDENTITY)
        obs.info("J-MEM", "Memoria [${type.name}] registrata ($id) da $provenance")
        return id
    }

    fun list(type: MemoryType? = null, query: String = ""): List<MemoryEntry> = db.getMemories(type, query)

    fun delete(id: String): Boolean {
        val ok = db.deleteMemory(id)
        if (ok) {
            obs.audit("J-MEM", "Memoria operativa eliminata: $id")
        } else {
            obs.warn("J-MEM", "Impossibile eliminare $id (memoria identità protetta o inesistente)")
        }
        return ok
    }

    fun count(): Int = db.countMemories()

    fun exportBackupJson(): String = db.exportBackupJson()

    fun importBackupJson(rawJson: String, explicitReplaceConfirmed: Boolean): com.janus.storage.RestoreReport {
        val report = db.importBackupJson(rawJson, explicitReplaceConfirmed)
        if (report.ok) {
            obs.audit("J-MEM", report.message)
        } else {
            obs.warn("J-MEM", "Tentativo di ripristino fallito: ${report.message}")
        }
        return report
    }

    fun findRelevantContext(query: String, limit: Int = 4): List<MemoryEntry> {
        val words = query.lowercase().split(Regex("[^a-z0-9àèéìòù]+")).filter { it.length >= 3 }.toSet()
        if (words.isEmpty()) return emptyList()
        return db.getMemories()
            .map { entry ->
                val text = entry.content.lowercase()
                val hits = words.count { text.contains(it) }
                entry to hits
            }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }
}
