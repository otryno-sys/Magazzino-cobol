package com.janus.core

import android.content.Context
import com.janus.evolution.EvolutionEngine
import com.janus.gateway.ModelGateway
import com.janus.gateway.ModelResponse
import com.janus.genome.CognitiveGenomeEngine
import com.janus.governance.GovernanceEngine
import com.janus.identity.IdentityManager
import com.janus.memory.MemoryEngine
import com.janus.model.CapabilityStatus
import com.janus.model.ChatMessage
import com.janus.model.MemoryType
import com.janus.network.NetworkManager
import com.janus.observability.ObservabilityEngine
import com.janus.research.ResearchEngine
import com.janus.security.CredentialVault
import com.janus.storage.JanusDatabase
import com.janus.thinking.ThinkingEngine

data class SystemSnapshot(
    val identityName: String,
    val version: String,
    val identityVersion: Int,
    val operationalStatus: String,
    val connectedModels: Int,
    val totalModels: Int,
    val capabilitiesTotal: Int,
    val capabilitiesIntegrated: Int,
    val activeResearch: Int,
    val memoryCount: Int,
    val pendingApprovals: Int
)

/**
 * J-COR — Cognitive Core.
 * Central orchestrator wiring all 11 modular subsystems of JANUS 0.1.0.
 */
class CognitiveCore(context: Context) {
    val db = JanusDatabase(context.applicationContext)
    val vault = CredentialVault(context.applicationContext)
    val observability = ObservabilityEngine(db)
    val governance = GovernanceEngine(db, observability)
    val identity = IdentityManager(db, governance, observability)
    val memory = MemoryEngine(db, observability)
    val genome = CognitiveGenomeEngine(db, observability)
    val gateway = ModelGateway(db, vault, governance, observability)
    val research = ResearchEngine(db, governance, observability)
    val evolution = EvolutionEngine(db, governance, observability)
    val network = NetworkManager(db)
    val thinking = ThinkingEngine(identity, memory, gateway)

    fun snapshot(): SystemSnapshot {
        val idn = identity.current()
        val models = gateway.listModels()
        val connected = models.count {
            it.connectionStatus.startsWith("CONNESSO")
        }
        val activeResearch = research.list().count { it.status == "IN CORSO" || it.status == "PROPOSTA" }
        val pending = governance.listApprovals().count { it.status == "PENDING" }
        val status = if (connected > 0) "OPERATIVO (IBRIDO)" else "OPERATIVO (LOCAL-FIRST / NO LLM)"
        return SystemSnapshot(
            identityName = idn.name,
            version = VERSION,
            identityVersion = idn.version,
            operationalStatus = status,
            connectedModels = connected,
            totalModels = models.size,
            capabilitiesTotal = genome.totalCount(),
            capabilitiesIntegrated = genome.countByStatus(CapabilityStatus.INTEGRATED),
            activeResearch = activeResearch,
            memoryCount = memory.count(),
            pendingApprovals = pending
        )
    }

    fun interact(userMessage: String): ModelResponse {
        val clean = CredentialVault.redactSecrets(userMessage.trim())
        db.addChatMessage("USER", clean, "USER")
        if (governance.isAllowed(GovernanceEngine.PERM_LOCAL_OPS)) {
            memory.store(MemoryType.EPISODIC, "Utente: $clean", "J-COR:interaction")
        }

        val response = thinking.process(clean)
        db.addChatMessage("JANUS", response.text, response.providerLabel)
        observability.info("J-COR", "Interazione completata via ${response.providerLabel}", response.latencyMs)
        return response
    }

    fun chatHistory(limit: Int = 60): List<ChatMessage> = db.getChatMessages(limit)

    fun clearChat() {
        db.clearChat()
        observability.audit("J-COR", "Cronologia conversazione svuotata dall'utente")
    }

    companion object {
        const val VERSION = "0.1.1"
    }
}
