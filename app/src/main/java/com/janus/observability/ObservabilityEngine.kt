package com.janus.observability

import com.janus.model.EventLevel
import com.janus.model.EventRecord
import com.janus.security.CredentialVault
import com.janus.storage.JanusDatabase

/**
 * J-OBS — Observability Engine.
 * Persists structured audit logs with automatic credential redaction.
 */
class ObservabilityEngine(private val db: JanusDatabase) {

    fun log(module: String, level: EventLevel, message: String, durationMs: Long = 0L) {
        val safeMessage = CredentialVault.redactSecrets(message)
        db.insertEvent(module, level, safeMessage, durationMs)
    }

    fun info(module: String, message: String, durationMs: Long = 0L) = log(module, EventLevel.INFO, message, durationMs)
    fun warn(module: String, message: String) = log(module, EventLevel.WARN, message)
    fun error(module: String, message: String) = log(module, EventLevel.ERROR, message)
    fun audit(module: String, message: String) = log(module, EventLevel.AUDIT, message)

    fun recent(limit: Int = 80): List<EventRecord> = db.getEvents(limit)
}
