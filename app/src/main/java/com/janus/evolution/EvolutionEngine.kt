package com.janus.evolution

import com.janus.governance.GovernanceEngine
import com.janus.model.EvolutionProposal
import com.janus.observability.ObservabilityEngine
import com.janus.storage.JanusDatabase

/**
 * J-EVO — Evolution Engine.
 * Operational changes are tracked and reversible; structural changes ALWAYS require J-GOV human approval.
 * J-EVO has zero write access to J-GOV rules or permissions.
 */
class EvolutionEngine(
    private val db: JanusDatabase,
    private val gov: GovernanceEngine,
    private val obs: ObservabilityEngine
) {
    fun listProposals(): List<EvolutionProposal> = db.getEvolutionProposals()

    fun propose(title: String, rationale: String, structural: Boolean): String {
        val scope = if (structural) "STRUCTURAL" else "OPERATIONAL"
        val status = if (structural) "AWAITING_APPROVAL" else "PROPOSED"
        val id = db.addEvolutionProposal(title.trim(), rationale.trim(), scope, status)
        obs.audit("J-EVO", "Nuova proposta [$id] ($scope): $title")
        if (structural) {
            gov.requestApproval("J-EVO", title, rationale, "STRUCTURAL_CHANGE")
        }
        return id
    }
}
