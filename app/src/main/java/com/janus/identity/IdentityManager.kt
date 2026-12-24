package com.janus.identity

import com.janus.governance.GovernanceEngine
import com.janus.model.IdentityRecord
import com.janus.observability.ObservabilityEngine
import com.janus.storage.JanusDatabase
import org.json.JSONObject

/**
 * J-IDN — Identity Manager.
 * Core identity updates are structural changes: proposed payloads are stored in J-GOV
 * and can ONLY be applied after verifying an APPROVED record exists in J-GOV.
 */
class IdentityManager(
    private val db: JanusDatabase,
    private val gov: GovernanceEngine,
    private val obs: ObservabilityEngine
) {
    fun current(): IdentityRecord = db.getCurrentIdentity()

    fun requestIdentityChange(newPrinciples: String, newPolicy: String): String {
        val payload = JSONObject().apply {
            put("principles", newPrinciples.trim())
            put("autonomyPolicy", newPolicy.trim())
        }.toString()

        return gov.requestApproval(
            module = "J-IDN",
            title = "Modifica identità JANUS",
            description = "Richiesta aggiornamento principi/autonomia. La nuova versione verrà creata solo dopo approvazione umana.",
            changeType = "STRUCTURAL_IDENTITY",
            payloadJson = payload
        ).also {
            obs.audit("J-IDN", "Proposta di modifica identità registrata in J-GOV ($it)")
        }
    }

    /**
     * Strictly verifies that [approvalId] is APPROVED and of type STRUCTURAL_IDENTITY before applying.
     * Returns new identity version number (>0), or -1 if rejected/unauthorized.
     */
    fun applyApprovedIdentityUpdate(approvalId: String, approvedBy: String): Int {
        val req = gov.getApproval(approvalId)
        if (req == null || req.changeType != "STRUCTURAL_IDENTITY" || req.status != "APPROVED") {
            obs.warn("J-IDN", "Bloccata applicazione identità: approvazione [$approvalId] non valida o non APPROVED")
            return -1
        }
        val payload = runCatching { JSONObject(req.payloadJson) }.getOrNull() ?: return -1
        val newPrinciples = payload.optString("principles", "").trim()
        val newPolicy = payload.optString("autonomyPolicy", "").trim()
        if (newPrinciples.isEmpty()) return -1

        val current = db.getCurrentIdentity()
        val v = db.saveIdentityVersion(
            principles = newPrinciples,
            autonomyPolicy = newPolicy.ifEmpty { current.autonomyPolicy },
            approvedBy = approvedBy.ifBlank { req.decidedBy.ifBlank { "Utente" } }
        )
        obs.audit("J-IDN", "Nuova versione identità v$v applicata da approvazione [$approvalId] ($approvedBy)")
        return v
    }
}
