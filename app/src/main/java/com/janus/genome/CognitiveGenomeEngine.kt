package com.janus.genome

import com.janus.model.CapabilityCategory
import com.janus.model.CapabilityEntry
import com.janus.model.CapabilityStatus
import com.janus.observability.ObservabilityEngine
import com.janus.storage.JanusDatabase

/**
 * J-CGF — Cognitive Genome & Fusion Engine.
 * Manages the taxonomy of capabilities, source models, benchmarks, datasets,
 * distillation status, licenses, versioning, and integration state.
 */
class CognitiveGenomeEngine(
    private val db: JanusDatabase,
    private val obs: ObservabilityEngine
) {
    fun list(category: CapabilityCategory? = null): List<CapabilityEntry> = db.getCapabilities(category)

    fun save(entry: CapabilityEntry) {
        db.upsertCapability(entry)
        obs.audit("J-CGF", "Capacità aggiornata [${entry.id}] ${entry.name} -> ${entry.status.label} (v${entry.version})")
    }

    fun countByStatus(status: CapabilityStatus): Int = db.getCapabilities().count { it.status == status }

    fun totalCount(): Int = db.getCapabilities().size

    fun summary(): Map<CapabilityStatus, Int> {
        val all = db.getCapabilities()
        return CapabilityStatus.values().associateWith { st -> all.count { it.status == st } }
    }
}
