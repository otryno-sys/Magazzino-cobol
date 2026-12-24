package com.janus.research

import com.janus.governance.GovernanceEngine
import com.janus.model.ResearchEntry
import com.janus.observability.ObservabilityEngine
import com.janus.storage.JanusDatabase
import java.util.UUID

/**
 * J-RSH — Research Engine.
 * Tracks active researches, hypotheses, experiments, results, and autonomous proposals.
 */
class ResearchEngine(
    private val db: JanusDatabase,
    private val gov: GovernanceEngine,
    private val obs: ObservabilityEngine
) {
    fun list(): List<ResearchEntry> = db.getResearchItems()

    fun add(title: String, hypothesis: String, objective: String, origin: String = "USER"): String? {
        if (origin == "AUTO" && !gov.isAllowed(GovernanceEngine.PERM_AUTO_RESEARCH)) {
            obs.warn("J-RSH", "Proposta di ricerca autonoma bloccata da J-GOV")
            return null
        }
        val id = "rsh_${UUID.randomUUID().toString().take(8)}"
        db.upsertResearch(
            ResearchEntry(
                id = id,
                title = title.trim(),
                hypothesis = hypothesis.trim(),
                objective = objective.trim(),
                status = if (origin == "AUTO") "PROPOSTA" else "IN CORSO",
                experimentNotes = "In attesa di esecuzione.",
                result = "Nessun risultato registrato.",
                origin = origin,
                createdAt = System.currentTimeMillis()
            )
        )
        obs.info("J-RSH", "Nuova ricerca [$id] ($origin): $title")
        return id
    }

    fun updateResult(entry: ResearchEntry, status: String, notes: String, result: String) {
        db.upsertResearch(entry.copy(status = status, experimentNotes = notes, result = result))
        obs.audit("J-RSH", "Aggiornato esito ricerca [${entry.id}] -> $status")
    }
}
