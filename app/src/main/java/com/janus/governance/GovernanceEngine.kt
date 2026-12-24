package com.janus.governance

import com.janus.model.ApprovalRequest
import com.janus.model.GovernancePermission
import com.janus.observability.ObservabilityEngine
import com.janus.storage.JanusDatabase

/**
 * J-GOV — Independent Governance Engine.
 * Enforces permissions, immutable guardrails, and human approval for structural changes.
 * J-EVO and J-COR cannot modify J-GOV immutable rules or grant themselves privileges.
 */
class GovernanceEngine(
    private val db: JanusDatabase,
    private val obs: ObservabilityEngine
) {
    fun listPermissions(): List<GovernancePermission> = db.getPermissions()

    fun isAllowed(permissionKey: String): Boolean = db.isPermissionEnabled(permissionKey)

    fun setPermissionByHuman(permissionKey: String, enabled: Boolean): Boolean {
        val updated = db.setPermissionEnabled(permissionKey, enabled)
        if (updated) {
            obs.audit("J-GOV", "Permesso '$permissionKey' aggiornato dall'utente -> $enabled")
        } else {
            obs.warn("J-GOV", "Bloccato tentativo di modifica su regola immutabile '$permissionKey'")
        }
        return updated
    }

    fun requestApproval(
        module: String,
        title: String,
        description: String,
        changeType: String,
        payloadJson: String = ""
    ): String {
        val id = db.addApprovalRequest(module, title, description, changeType, payloadJson)
        obs.audit("J-GOV", "Richiesta approvazione [$id] da $module: $title ($changeType)")
        return id
    }

    fun getApproval(requestId: String): ApprovalRequest? = db.getApproval(requestId)

    fun listApprovals(): List<ApprovalRequest> = db.getApprovals()

    fun decideByHuman(requestId: String, approved: Boolean, decidedBy: String = "Utente"): Boolean {
        val ok = db.decideApproval(requestId, approved, decidedBy)
        if (ok) {
            val state = if (approved) "APPROVATA" else "RIFIUTATA"
            obs.audit("J-GOV", "Richiesta [$requestId] $state da $decidedBy (stato sincronizzato)")
        }
        return ok
    }

    companion object {
        const val PERM_LOCAL_OPS = "perm_local_ops"
        const val PERM_EXTERNAL_LLM = "perm_external_llm"
        const val PERM_AUTO_RESEARCH = "perm_auto_research"
        const val PERM_AUTO_OPERATIONAL_EVO = "perm_auto_operational_evo"
        const val PERM_BLOCK_SELF_PRIVILEGE = "perm_block_self_privilege"
        const val PERM_BLOCK_ARB_CMD = "perm_block_arb_cmd"
        const val PERM_HUMAN_STRUCTURAL = "perm_human_structural"
    }
}
