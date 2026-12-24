package com.janus.evolution

import com.janus.governance.GovernanceEngine
import com.janus.model.EvolutionProposal
import com.janus.observability.ObservabilityEngine
import com.janus.storage.JanusDatabase

/**
 * J-EVO — Evolution Engine.
 * Operational proposals check J-GOV permission; structural proposals create a linked
 * J-GOV approval request whose decision (APPROVED / REJECTED) stays synchronized atomically.
 * J-EVO has zero write access to J-GOV rules or permissions.
 */
class EvolutionEngine(
    private val db: JanusDatabase,
    private val gov: GovernanceEngine,
    private val obs: ObservabilityEngine
) {
    fun listProposals(): List<EvolutionProposal> = db.getEvolutionProposals()

    fun propose(title: String, rationale: String, structural: Boolean): String? {
        val cleanTitle = title.trim()
        val cleanRationale = rationale.trim()
        if (cleanTitle.isEmpty()) return null

        if (!structural && !gov.isAllowed(GovernanceEngine.PERM_AUTO_OPERATIONAL_EVO)) {
            obs.warn("J-EVO", "Proposta operativa '$cleanTitle' bloccata da permesso J-GOV")
            return null
        }

        val scope = if (structural) "STRUCTURAL" else "OPERATIONAL"
        val approvalId = if (structural) {
            gov.requestApproval("J-EVO", cleanTitle, cleanRationale, "STRUCTURAL_CHANGE")
        } else {
            null
        }
        val status = if (structural) "AWAITING_APPROVAL" else "PROPOSED"
        val id = db.addEvolutionProposal(cleanTitle, cleanRationale, scope, status, approvalId)
        obs.audit("J-EVO", "Nuova proposta [$id] ($scope, status=$status, apr=${approvalId ?: "none"}): $cleanTitle")
        return id
    }
}
