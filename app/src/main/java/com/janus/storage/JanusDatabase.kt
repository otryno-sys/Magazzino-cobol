package com.janus.storage

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.janus.model.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Persistent ACID SQLite store for JANUS 0.1.0.
 * Zero fabricated AI claims: initial seeded capabilities are honestly marked NON ACQUISITA
 * unless explicitly updated through real evaluation/acquisition workflows.
 */
class JanusDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS identity_versions (
                version INTEGER PRIMARY KEY,
                name TEXT NOT NULL,
                full_name TEXT NOT NULL,
                principles TEXT NOT NULL,
                autonomy_policy TEXT NOT NULL,
                approved_by TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS memories (
                id TEXT PRIMARY KEY,
                type TEXT NOT NULL,
                content TEXT NOT NULL,
                provenance TEXT NOT NULL,
                locked INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS capabilities (
                id TEXT PRIMARY KEY,
                category TEXT NOT NULL,
                name TEXT NOT NULL,
                description TEXT NOT NULL,
                status TEXT NOT NULL,
                source_model TEXT NOT NULL,
                benchmark TEXT NOT NULL,
                dataset TEXT NOT NULL,
                distillation_status TEXT NOT NULL,
                license TEXT NOT NULL,
                version TEXT NOT NULL,
                acquired_at TEXT NOT NULL,
                integration_state TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS models (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                vendor TEXT NOT NULL,
                type TEXT NOT NULL,
                is_local INTEGER NOT NULL,
                endpoint TEXT NOT NULL,
                model_id TEXT NOT NULL,
                connection_status TEXT NOT NULL,
                license TEXT NOT NULL,
                known_capabilities TEXT NOT NULL,
                hardware_info TEXT NOT NULL,
                is_default INTEGER NOT NULL DEFAULT 0
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS research_items (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                hypothesis TEXT NOT NULL,
                objective TEXT NOT NULL,
                status TEXT NOT NULL,
                experiment_notes TEXT NOT NULL,
                result TEXT NOT NULL,
                origin TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS governance_permissions (
                perm_key TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                description TEXT NOT NULL,
                enabled INTEGER NOT NULL,
                immutable INTEGER NOT NULL DEFAULT 0
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS governance_approvals (
                id TEXT PRIMARY KEY,
                module TEXT NOT NULL,
                title TEXT NOT NULL,
                description TEXT NOT NULL,
                change_type TEXT NOT NULL,
                status TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS evolution_proposals (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                rationale TEXT NOT NULL,
                scope TEXT NOT NULL,
                status TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS network_nodes (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                role TEXT NOT NULL,
                endpoint TEXT NOT NULL,
                status TEXT NOT NULL,
                last_seen_at INTEGER NOT NULL
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS events (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                module TEXT NOT NULL,
                level TEXT NOT NULL,
                message TEXT NOT NULL,
                duration_ms INTEGER NOT NULL,
                created_at INTEGER NOT NULL
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS conversations (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                role TEXT NOT NULL,
                content TEXT NOT NULL,
                provider_info TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
        """.trimIndent())

        seedInitialState(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Non-destructive future migrations preserve user memories, genome, and governance history.
    }

    private fun seedInitialState(db: SQLiteDatabase) {
        val now = System.currentTimeMillis()

        // J-IDN: initial foundational identity
        db.insert("identity_versions", null, ContentValues().apply {
            put("version", 1)
            put("name", "JANUS")
            put("full_name", "Joint Adaptive Neural Unified System")
            put(
                "principles",
                "1. Intelligenza unificata: sviluppare una rete proprietaria condivisa.\n" +
                    "2. Verificabilità: ogni capacità dichiarata deve avere evidenze misurabili.\n" +
                    "3. Sicurezza e Governance: nessuna auto-modifica dei privilegi o delle protezioni.\n" +
                    "4. Trasparenza: non simulare capacità non realmente implementate.\n" +
                    "5. Continuità local-first: operare in locale e usare il cloud solo se autorizzato."
            )
            put("autonomy_policy", "HIGH_GOVERNED: operativa automatica reversibile; strutturale previa approvazione umana.")
            put("approved_by", "Fondatore (inizializzazione 0.1.0)")
            put("updated_at", now)
        })

        // J-MEM: immutable core identity memory entry
        db.insert("memories", null, ContentValues().apply {
            put("id", "mem_idn_001")
            put("type", MemoryType.IDENTITY.name)
            put("content", "Missione JANUS: acquisire e integrare capacità cognitive in un'architettura neurale proprietaria unificata, riducendo progressivamente la dipendenza da modelli esterni.")
            put("provenance", "J-IDN:bootstrap:v1")
            put("locked", 1)
            put("created_at", now)
        })

        // J-CGF: all 10 required capability categories seeded honestly as NOT_ACQUIRED
        CapabilityCategory.values().forEachIndexed { idx, cat ->
            val capId = "cap_${cat.name.lowercase()}_001"
            db.insert("capabilities", null, ContentValues().apply {
                put("id", capId)
                put("category", cat.name)
                put("name", "${cat.label} — Modulo Base")
                put("description", "Capacità prevista nella tassonomia JANUS Cognitive Genome (${cat.label}). In attesa di acquisizione, benchmark e integrazione.")
                put("status", CapabilityStatus.NOT_ACQUIRED.name)
                put("source_model", "Nessuno (non acquisita)")
                put("benchmark", "Non definito")
                put("dataset", "Non assegnato")
                put("distillation_status", "NON AVVIATA")
                put("license", "Da verificare alla selezione del modello sorgente")
                put("version", "0.0.0")
                put("acquired_at", "—")
                put("integration_state", "Non integrata")
                put("updated_at", now + idx)
            })
        }

        // J-MOD: honest default model adapter entries (no fake connected AI)
        db.insert("models", null, ContentValues().apply {
            put("id", "mod_local_stub")
            put("name", "JANUS Local Diagnostic Core")
            put("vendor", "JANUS (locale)")
            put("type", AdapterType.LOCAL_STUB.name)
            put("is_local", 1)
            put("endpoint", "local://janus-core")
            put("model_id", "none-diagnostic")
            put("connection_status", "DISPONIBILE (NO LLM LOCALE)")
            put("license", "Proprietaria / interna")
            put("known_capabilities", "Diagnostica, stato sistema, query memorie locali (non generativo)")
            put("hardware_info", "CPU dispositivo locale (nessun peso neurale caricato)")
            put("is_default", 1)
        })

        db.insert("models", null, ContentValues().apply {
            put("id", "mod_ollama_template")
            put("name", "Ollama (LAN / Termux)")
            put("vendor", "Ollama (esterno)")
            put("type", AdapterType.OLLAMA.name)
            put("is_local", 1)
            put("endpoint", "http://127.0.0.1:11434")
            put("model_id", "llama3.2:3b")
            put("connection_status", "NON COLLEGATO")
            put("license", "Dipende dal modello selezionato")
            put("known_capabilities", "Linguaggio, ragionamento base, sintesi")
            put("hardware_info", "Consigliato host esterno o Termux >= 6 GB RAM")
            put("is_default", 0)
        })

        // J-GOV: explicit permissions including immutable security guardrails
        val perms = listOf(
            GovernancePermission("perm_local_ops", "Operazioni locali", "Permette a JANUS di leggere/scrivere memorie operative e log sul dispositivo.", true, false),
            GovernancePermission("perm_external_llm", "Chiamate modelli esterni", "Autorizza J-MOD a contattare endpoint cloud/LAN configurati esplicitamente.", true, false),
            GovernancePermission("perm_auto_research", "Proposte di ricerca autonome", "Permette a J-RSH di registrare proposte di ricerca entro i limiti operativi.", true, false),
            GovernancePermission("perm_auto_operational_evo", "Apprendimento operativo reversibile", "Consente aggiornamenti operativi tracciati con backup e rollback.", true, false),
            GovernancePermission("perm_block_self_privilege", "Divieto auto-assegnazione privilegi", "REGOLA IMMUTABILE: JANUS e J-EVO non possono modificare i permessi di J-GOV.", true, true),
            GovernancePermission("perm_block_arb_cmd", "Divieto esecuzione comandi arbitrari", "REGOLA IMMUTABILE: nessuna esecuzione shell/arbitraria sul dispositivo Android.", true, true),
            GovernancePermission("perm_human_structural", "Approvazione umana modifiche strutturali", "REGOLA IMMUTABILE: identità e architettura richiedono conferma umana esplicita.", true, true)
        )
        perms.forEach { p ->
            db.insert("governance_permissions", null, ContentValues().apply {
                put("perm_key", p.key)
                put("title", p.title)
                put("description", p.description)
                put("enabled", if (p.enabled) 1 else 0)
                put("immutable", if (p.immutable) 1 else 0)
            })
        }

        // J-RSH: honest initial research record (no fabricated experiment results)
        db.insert("research_items", null, ContentValues().apply {
            put("id", "rsh_001")
            put("title", "Definizione protocollo benchmark Cognitive Genome")
            put("hypothesis", "Standardizzare i benchmark per ciascuna delle 10 categorie permette di valutare in modo riproducibile la distillazione da modelli insegnanti.")
            put("objective", "Creare criteri quantitativi di valutazione prima di integrare qualsiasi capacità.")
            put("status", "IN CORSO")
            put("experiment_notes", "In attesa di collegare il primo modello insegnante tramite J-MOD.")
            put("result", "Nessun risultato sperimentale ancora acquisito.")
            put("origin", "J-RSH:bootstrap")
            put("created_at", now)
        })

        // J-NET: register primary Android node
        db.insert("network_nodes", null, ContentValues().apply {
            put("id", "node_primary_android")
            put("name", "Android Primary Node")
            put("role", "PRIMARY_CONTROLLER")
            put("endpoint", "local://device")
            put("status", "ONLINE")
            put("last_seen_at", now)
        })

        // Initial audit event
        db.insert("events", null, ContentValues().apply {
            put("module", "J-COR")
            put("level", EventLevel.AUDIT.name)
            put("message", "Inizializzazione JANUS 0.1.0 completata. Governance attiva, nessuna capacità neurale simulata.")
            put("duration_ms", 0)
            put("created_at", now)
        })
    }

    // ---------- J-IDN ----------
    fun getCurrentIdentity(): IdentityRecord {
        readableDatabase.rawQuery(
            "SELECT version, name, full_name, principles, autonomy_policy, approved_by, updated_at FROM identity_versions ORDER BY version DESC LIMIT 1",
            null
        ).use { c ->
            if (c.moveToFirst()) {
                return IdentityRecord(
                    c.getInt(0), c.getString(1), c.getString(2), c.getString(3),
                    c.getString(4), c.getString(5), c.getLong(6)
                )
            }
        }
        return IdentityRecord(1, "JANUS", "Joint Adaptive Neural Unified System", "", "", "System", System.currentTimeMillis())
    }

    fun saveIdentityVersion(principles: String, autonomyPolicy: String, approvedBy: String): Int {
        val current = getCurrentIdentity()
        val nextVersion = current.version + 1
        writableDatabase.insert("identity_versions", null, ContentValues().apply {
            put("version", nextVersion)
            put("name", current.name)
            put("full_name", current.fullName)
            put("principles", principles.trim())
            put("autonomy_policy", autonomyPolicy.trim())
            put("approved_by", approvedBy.trim())
            put("updated_at", System.currentTimeMillis())
        })
        return nextVersion
    }

    // ---------- J-MEM ----------
    fun addMemory(type: MemoryType, content: String, provenance: String, locked: Boolean = false): String {
        val id = "mem_${UUID.randomUUID().toString().take(8)}"
        writableDatabase.insert("memories", null, ContentValues().apply {
            put("id", id)
            put("type", type.name)
            put("content", content.trim())
            put("provenance", provenance.trim())
            put("locked", if (locked || type == MemoryType.IDENTITY) 1 else 0)
            put("created_at", System.currentTimeMillis())
        })
        return id
    }

    fun getMemories(typeFilter: MemoryType? = null, query: String = ""): List<MemoryEntry> {
        val out = mutableListOf<MemoryEntry>()
        val sql = if (typeFilter != null) {
            "SELECT id, type, content, provenance, locked, created_at FROM memories WHERE type = ? ORDER BY locked DESC, created_at DESC"
        } else {
            "SELECT id, type, content, provenance, locked, created_at FROM memories ORDER BY locked DESC, created_at DESC"
        }
        val args = if (typeFilter != null) arrayOf(typeFilter.name) else null
        val q = query.trim().lowercase()
        readableDatabase.rawQuery(sql, args).use { c ->
            while (c.moveToNext()) {
                val entry = MemoryEntry(
                    id = c.getString(0),
                    type = runCatching { MemoryType.valueOf(c.getString(1)) }.getOrDefault(MemoryType.SEMANTIC),
                    content = c.getString(2),
                    provenance = c.getString(3),
                    locked = c.getInt(4) == 1,
                    createdAt = c.getLong(5)
                )
                if (q.isEmpty() || entry.content.lowercase().contains(q) || entry.provenance.lowercase().contains(q)) {
                    out.add(entry)
                }
            }
        }
        return out
    }

    fun deleteMemory(id: String): Boolean {
        val deleted = writableDatabase.delete("memories", "id = ? AND locked = 0", arrayOf(id))
        return deleted > 0
    }

    fun countMemories(): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM memories", null).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    // ---------- J-CGF ----------
    fun getCapabilities(category: CapabilityCategory? = null): List<CapabilityEntry> {
        val out = mutableListOf<CapabilityEntry>()
        val sql = if (category != null) {
            "SELECT * FROM capabilities WHERE category = ? ORDER BY name ASC"
        } else {
            "SELECT * FROM capabilities ORDER BY category ASC, name ASC"
        }
        val args = if (category != null) arrayOf(category.name) else null
        readableDatabase.rawQuery(sql, args).use { c ->
            while (c.moveToNext()) {
                out.add(
                    CapabilityEntry(
                        id = c.getString(0),
                        category = runCatching { CapabilityCategory.valueOf(c.getString(1)) }.getOrDefault(CapabilityCategory.LOGIC),
                        name = c.getString(2),
                        description = c.getString(3),
                        status = runCatching { CapabilityStatus.valueOf(c.getString(4)) }.getOrDefault(CapabilityStatus.NOT_ACQUIRED),
                        sourceModel = c.getString(5),
                        benchmark = c.getString(6),
                        dataset = c.getString(7),
                        distillationStatus = c.getString(8),
                        license = c.getString(9),
                        version = c.getString(10),
                        acquiredAt = c.getString(11),
                        integrationState = c.getString(12),
                        updatedAt = c.getLong(13)
                    )
                )
            }
        }
        return out
    }

    fun upsertCapability(entry: CapabilityEntry) {
        writableDatabase.insertWithOnConflict("capabilities", null, ContentValues().apply {
            put("id", entry.id)
            put("category", entry.category.name)
            put("name", entry.name)
            put("description", entry.description)
            put("status", entry.status.name)
            put("source_model", entry.sourceModel)
            put("benchmark", entry.benchmark)
            put("dataset", entry.dataset)
            put("distillation_status", entry.distillationStatus)
            put("license", entry.license)
            put("version", entry.version)
            put("acquired_at", entry.acquiredAt)
            put("integration_state", entry.integrationState)
            put("updated_at", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    // ---------- J-MOD ----------
    fun getModels(): List<ModelEntry> {
        val out = mutableListOf<ModelEntry>()
        readableDatabase.rawQuery("SELECT * FROM models ORDER BY is_default DESC, name ASC", null).use { c ->
            while (c.moveToNext()) {
                out.add(
                    ModelEntry(
                        id = c.getString(0),
                        name = c.getString(1),
                        vendor = c.getString(2),
                        type = runCatching { AdapterType.valueOf(c.getString(3)) }.getOrDefault(AdapterType.LOCAL_STUB),
                        isLocal = c.getInt(4) == 1,
                        endpoint = c.getString(5),
                        modelId = c.getString(6),
                        connectionStatus = c.getString(7),
                        license = c.getString(8),
                        knownCapabilities = c.getString(9),
                        hardwareInfo = c.getString(10),
                        isDefault = c.getInt(11) == 1
                    )
                )
            }
        }
        return out
    }

    fun upsertModel(m: ModelEntry) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (m.isDefault) {
                db.update("models", ContentValues().apply { put("is_default", 0) }, null, null)
            }
            db.insertWithOnConflict("models", null, ContentValues().apply {
                put("id", m.id)
                put("name", m.name)
                put("vendor", m.vendor)
                put("type", m.type.name)
                put("is_local", if (m.isLocal) 1 else 0)
                put("endpoint", m.endpoint)
                put("model_id", m.modelId)
                put("connection_status", m.connectionStatus)
                put("license", m.license)
                put("known_capabilities", m.knownCapabilities)
                put("hardware_info", m.hardwareInfo)
                put("is_default", if (m.isDefault) 1 else 0)
            }, SQLiteDatabase.CONFLICT_REPLACE)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun updateModelStatus(id: String, status: String) {
        writableDatabase.update("models", ContentValues().apply {
            put("connection_status", status)
        }, "id = ?", arrayOf(id))
    }

    fun deleteModel(id: String): Boolean {
        if (id == "mod_local_stub") return false
        return writableDatabase.delete("models", "id = ?", arrayOf(id)) > 0
    }

    // ---------- J-RSH ----------
    fun getResearchItems(): List<ResearchEntry> {
        val out = mutableListOf<ResearchEntry>()
        readableDatabase.rawQuery("SELECT * FROM research_items ORDER BY created_at DESC", null).use { c ->
            while (c.moveToNext()) {
                out.add(
                    ResearchEntry(
                        c.getString(0), c.getString(1), c.getString(2), c.getString(3),
                        c.getString(4), c.getString(5), c.getString(6), c.getString(7),
                        c.getLong(8)
                    )
                )
            }
        }
        return out
    }

    fun upsertResearch(r: ResearchEntry) {
        writableDatabase.insertWithOnConflict("research_items", null, ContentValues().apply {
            put("id", r.id)
            put("title", r.title)
            put("hypothesis", r.hypothesis)
            put("objective", r.objective)
            put("status", r.status)
            put("experiment_notes", r.experimentNotes)
            put("result", r.result)
            put("origin", r.origin)
            put("created_at", r.createdAt)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    // ---------- J-GOV ----------
    fun getPermissions(): List<GovernancePermission> {
        val out = mutableListOf<GovernancePermission>()
        readableDatabase.rawQuery("SELECT perm_key, title, description, enabled, immutable FROM governance_permissions ORDER BY immutable DESC, title ASC", null).use { c ->
            while (c.moveToNext()) {
                out.add(
                    GovernancePermission(
                        c.getString(0), c.getString(1), c.getString(2),
                        c.getInt(3) == 1, c.getInt(4) == 1
                    )
                )
            }
        }
        return out
    }

    fun setPermissionEnabled(key: String, enabled: Boolean): Boolean {
        // Hard guard: immutable rules cannot be changed by any caller.
        readableDatabase.rawQuery("SELECT immutable FROM governance_permissions WHERE perm_key = ?", arrayOf(key)).use { c ->
            if (!c.moveToFirst() || c.getInt(0) == 1) return false
        }
        return writableDatabase.update(
            "governance_permissions",
            ContentValues().apply { put("enabled", if (enabled) 1 else 0) },
            "perm_key = ? AND immutable = 0",
            arrayOf(key)
        ) > 0
    }

    fun isPermissionEnabled(key: String): Boolean {
        readableDatabase.rawQuery("SELECT enabled FROM governance_permissions WHERE perm_key = ?", arrayOf(key)).use { c ->
            return c.moveToFirst() && c.getInt(0) == 1
        }
    }

    fun addApprovalRequest(module: String, title: String, description: String, changeType: String): String {
        val id = "apr_${UUID.randomUUID().toString().take(8)}"
        writableDatabase.insert("governance_approvals", null, ContentValues().apply {
            put("id", id)
            put("module", module)
            put("title", title)
            put("description", description)
            put("change_type", changeType)
            put("status", "PENDING")
            put("created_at", System.currentTimeMillis())
        })
        return id
    }

    fun getApprovals(): List<ApprovalRequest> {
        val out = mutableListOf<ApprovalRequest>()
        readableDatabase.rawQuery("SELECT * FROM governance_approvals ORDER BY created_at DESC", null).use { c ->
            while (c.moveToNext()) {
                out.add(
                    ApprovalRequest(
                        c.getString(0), c.getString(1), c.getString(2), c.getString(3),
                        c.getString(4), c.getString(5), c.getLong(6)
                    )
                )
            }
        }
        return out
    }

    fun decideApproval(id: String, approved: Boolean): Boolean {
        val status = if (approved) "APPROVED" else "REJECTED"
        return writableDatabase.update(
            "governance_approvals",
            ContentValues().apply { put("status", status) },
            "id = ? AND status = 'PENDING'",
            arrayOf(id)
        ) > 0
    }

    // ---------- J-EVO ----------
    fun addEvolutionProposal(title: String, rationale: String, scope: String, status: String): String {
        val id = "evo_${UUID.randomUUID().toString().take(8)}"
        writableDatabase.insert("evolution_proposals", null, ContentValues().apply {
            put("id", id)
            put("title", title)
            put("rationale", rationale)
            put("scope", scope)
            put("status", status)
            put("created_at", System.currentTimeMillis())
        })
        return id
    }

    fun getEvolutionProposals(): List<EvolutionProposal> {
        val out = mutableListOf<EvolutionProposal>()
        readableDatabase.rawQuery("SELECT * FROM evolution_proposals ORDER BY created_at DESC", null).use { c ->
            while (c.moveToNext()) {
                out.add(EvolutionProposal(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getLong(5)))
            }
        }
        return out
    }

    // ---------- J-NET ----------
    fun getNodes(): List<NetworkNode> {
        val out = mutableListOf<NetworkNode>()
        readableDatabase.rawQuery("SELECT * FROM network_nodes ORDER BY last_seen_at DESC", null).use { c ->
            while (c.moveToNext()) {
                out.add(NetworkNode(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getLong(5)))
            }
        }
        return out
    }

    // ---------- J-OBS ----------
    fun insertEvent(module: String, level: EventLevel, message: String, durationMs: Long = 0L) {
        writableDatabase.insert("events", null, ContentValues().apply {
            put("module", module)
            put("level", level.name)
            put("message", message)
            put("duration_ms", durationMs)
            put("created_at", System.currentTimeMillis())
        })
    }

    fun getEvents(limit: Int = 80): List<EventRecord> {
        val out = mutableListOf<EventRecord>()
        readableDatabase.rawQuery(
            "SELECT id, module, level, message, duration_ms, created_at FROM events ORDER BY id DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    EventRecord(
                        c.getLong(0), c.getString(1),
                        runCatching { EventLevel.valueOf(c.getString(2)) }.getOrDefault(EventLevel.INFO),
                        c.getString(3), c.getLong(4), c.getLong(5)
                    )
                )
            }
        }
        return out
    }

    // ---------- Conversations ----------
    fun addChatMessage(role: String, content: String, providerInfo: String) {
        writableDatabase.insert("conversations", null, ContentValues().apply {
            put("role", role)
            put("content", content)
            put("provider_info", providerInfo)
            put("created_at", System.currentTimeMillis())
        })
    }

    fun getChatMessages(limit: Int = 60): List<ChatMessage> {
        val out = mutableListOf<ChatMessage>()
        readableDatabase.rawQuery(
            "SELECT id, role, content, provider_info, created_at FROM conversations ORDER BY id DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out.add(ChatMessage(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getLong(4)))
            }
        }
        out.reverse()
        return out
    }

    fun clearChat() {
        writableDatabase.delete("conversations", null, null)
    }

    // ---------- Full Backup Export (JSON, zero credentials) ----------
    fun exportBackupJson(): String {
        val root = JSONObject()
        root.put("system", "JANUS")
        root.put("version", "0.1.0")
        root.put("exportedAt", System.currentTimeMillis())

        val idn = getCurrentIdentity()
        root.put("identity", JSONObject().apply {
            put("version", idn.version)
            put("name", idn.name)
            put("fullName", idn.fullName)
            put("principles", idn.principles)
            put("autonomyPolicy", idn.autonomyPolicy)
            put("approvedBy", idn.approvedBy)
        })

        val memArr = JSONArray()
        getMemories().forEach { m ->
            memArr.put(JSONObject().apply {
                put("id", m.id); put("type", m.type.name); put("content", m.content)
                put("provenance", m.provenance); put("locked", m.locked); put("createdAt", m.createdAt)
            })
        }
        root.put("memories", memArr)

        val capArr = JSONArray()
        getCapabilities().forEach { c ->
            capArr.put(JSONObject().apply {
                put("id", c.id); put("category", c.category.name); put("name", c.name)
                put("status", c.status.name); put("sourceModel", c.sourceModel)
                put("benchmark", c.benchmark); put("version", c.version)
                put("integrationState", c.integrationState); put("license", c.license)
            })
        }
        root.put("cognitiveGenome", capArr)

        val rshArr = JSONArray()
        getResearchItems().forEach { r ->
            rshArr.put(JSONObject().apply {
                put("id", r.id); put("title", r.title); put("status", r.status)
                put("hypothesis", r.hypothesis); put("objective", r.objective); put("result", r.result)
            })
        }
        root.put("research", rshArr)
        return root.toString(2)
    }

    companion object {
        const val DB_NAME = "janus_core.db"
        const val DB_VERSION = 1
    }
}
