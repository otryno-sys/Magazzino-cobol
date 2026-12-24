package com.janus.identity

import com.janus.governance.GovernanceEngine
import com.janus.model.IdentityRecord
import com.janus.observability.ObservabilityEngine
import com.janus.storage.JanusDatabase

/**
 * J-IDN — Identity Manager.
 * Core identity updates are structural changes and always require explicit human approval via J-GOV.
 */
class IdentityManager(
    private val db: JanusDatabase,
    private val gov: GovernanceEngine,
    private val obs: ObservabilityEngine
) {
    fun current(): IdentityRecord = db.getCurrentIdentity()

    fun requestIdentityChange(newPrinciples: String, newPolicy: String): String {
        return gov.requestApproval(
            module = "J-IDN",
            title = "Modifica identità JANUS",
            description = "Proposta aggiornamento principi/autonomia (nuova versione richiede approvazione umana).",
            changeType = "STRUCTURAL_IDENTITY"
        ).also {
            obs.audit("J-IDN", "Proposta di modifica identità registrata in J-GOV ($it)")
        }
    }

    fun applyApprovedIdentityUpdate(newPrinciples: String, newPolicy: String, approvedBy: String): Int {
        val v = db.saveIdentityVersion(newPrinciples, newPolicy, approvedBy)
        obs.audit("J-IDN", "Nuova versione identità v$v salvata (approvata da $approvedBy)")
        return v
    }
}
