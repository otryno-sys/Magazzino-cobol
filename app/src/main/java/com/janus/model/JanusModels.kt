package com.janus.model

/**
 * Shared domain models for JANUS 0.1.0 modular architecture.
 */
enum class MemoryType(val label: String) {
    IDENTITY("Identità Core"),
    WORKING("Lavoro"),
    EPISODIC("Episodica"),
    SEMANTIC("Semantica"),
    PROCEDURAL("Procedurale"),
    RESEARCH("Ricerca")
}

enum class CapabilityCategory(val label: String) {
    VISION("Visione"),
    LANGUAGE("Linguaggio"),
    SYMBOLS("Riconoscimento di simboli"),
    GEOMETRY("Geometria e spazio"),
    LOGIC("Logica"),
    MATH("Matematica"),
    PROGRAMMING("Programmazione"),
    PLANNING("Pianificazione"),
    RESEARCH("Ricerca"),
    LEARNING("Apprendimento")
}

enum class CapabilityStatus(val label: String) {
    NOT_ACQUIRED("NON ACQUISITA"),
    RESEARCHING("IN RICERCA"),
    EVALUATING("IN VALUTAZIONE"),
    ACQUIRING("IN ACQUISIZIONE"),
    INTEGRATED("INTEGRATA"),
    NEEDS_IMPROVEMENT("DA MIGLIORARE")
}

enum class AdapterType(val label: String) {
    LOCAL_STUB("Locale (Placeholder)"),
    OLLAMA("Ollama"),
    OPENAI_COMPAT("OpenAI Compatible API")
}

enum class EventLevel {
    INFO, WARN, ERROR, AUDIT
}

data class IdentityRecord(
    val version: Int,
    val name: String,
    val fullName: String,
    val principles: String,
    val autonomyPolicy: String,
    val approvedBy: String,
    val updatedAt: Long
)

data class MemoryEntry(
    val id: String,
    val type: MemoryType,
    val content: String,
    val provenance: String,
    val locked: Boolean,
    val createdAt: Long
)

data class CapabilityEntry(
    val id: String,
    val category: CapabilityCategory,
    val name: String,
    val description: String,
    val status: CapabilityStatus,
    val sourceModel: String,
    val benchmark: String,
    val dataset: String,
    val distillationStatus: String,
    val license: String,
    val version: String,
    val acquiredAt: String,
    val integrationState: String,
    val updatedAt: Long
)

data class ModelEntry(
    val id: String,
    val name: String,
    val vendor: String,
    val type: AdapterType,
    val isLocal: Boolean,
    val endpoint: String,
    val modelId: String,
    val connectionStatus: String,
    val license: String,
    val knownCapabilities: String,
    val hardwareInfo: String,
    val isDefault: Boolean
)

data class ResearchEntry(
    val id: String,
    val title: String,
    val hypothesis: String,
    val objective: String,
    val status: String,
    val experimentNotes: String,
    val result: String,
    val origin: String,
    val createdAt: Long
)

data class GovernancePermission(
    val key: String,
    val title: String,
    val description: String,
    val enabled: Boolean,
    val immutable: Boolean
)

data class ApprovalRequest(
    val id: String,
    val module: String,
    val title: String,
    val description: String,
    val changeType: String,
    val status: String, // PENDING, APPROVED, REJECTED
    val createdAt: Long,
    val payloadJson: String = "",
    val decidedAt: Long = 0L,
    val decidedBy: String = ""
)

data class EvolutionProposal(
    val id: String,
    val title: String,
    val rationale: String,
    val scope: String, // OPERATIONAL, STRUCTURAL
    val status: String, // PROPOSED, AWAITING_APPROVAL, APPROVED, APPLIED, REJECTED, ROLLED_BACK
    val createdAt: Long,
    val approvalId: String? = null,
    val decidedAt: Long = 0L,
    val decidedBy: String = ""
)

data class NetworkNode(
    val id: String,
    val name: String,
    val role: String,
    val endpoint: String,
    val status: String,
    val lastSeenAt: Long
)

data class EventRecord(
    val id: Long,
    val module: String,
    val level: EventLevel,
    val message: String,
    val durationMs: Long,
    val createdAt: Long
)

data class ChatMessage(
    val id: Long,
    val role: String, // USER, JANUS, SYSTEM
    val content: String,
    val providerInfo: String,
    val createdAt: Long
)
