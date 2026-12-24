package com.janus.gateway

import com.janus.governance.GovernanceEngine
import com.janus.model.AdapterType
import com.janus.model.ModelEntry
import com.janus.observability.ObservabilityEngine
import com.janus.security.CredentialVault
import com.janus.storage.JanusDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/**
 * Common provider-agnostic interface for J-MOD model adapters.
 * Allows future replacement of teacher models with a proprietary unified JANUS neural model.
 */
interface ModelAdapter {
    fun generate(model: ModelEntry, systemPrompt: String, userPrompt: String, apiKey: String): ModelResponse
    fun testConnection(model: ModelEntry, apiKey: String): ConnectionCheck
}

data class ModelResponse(
    val ok: Boolean,
    val text: String,
    val providerLabel: String,
    val latencyMs: Long
)

data class ConnectionCheck(
    val ok: Boolean,
    val statusText: String
)

class LocalDiagnosticAdapter : ModelAdapter {
    override fun generate(model: ModelEntry, systemPrompt: String, userPrompt: String, apiKey: String): ModelResponse {
        return ModelResponse(
            ok = true,
            text = "Nessun modello generativo locale o remoto è attualmente attivo.\n\n" +
                "Stato trasparente: il modulo J-MOD usa il segnaposto diagnostico interno (`${model.name}`). " +
                "Non simulo risposte AI inesistenti.\n\n" +
                "Per attivare una conversazione AI reale:\n" +
                "• Vai nella schermata 'Modelli' e collega un endpoint Ollama oppure un'API compatibile con OpenAI.\n" +
                "• Le memorie, il Cognitive Genome, la ricerca e la governance restano comunque pienamente operativi offline.",
            providerLabel = "J-MOD:LOCAL_DIAGNOSTIC",
            latencyMs = 0L
        )
    }

    override fun testConnection(model: ModelEntry, apiKey: String): ConnectionCheck {
        return ConnectionCheck(true, "DISPONIBILE (NO LLM LOCALE)")
    }
}

class OpenAiCompatibleAdapter : ModelAdapter {
    override fun generate(model: ModelEntry, systemPrompt: String, userPrompt: String, apiKey: String): ModelResponse {
        val start = System.currentTimeMillis()
        return try {
            val url = URL(normalizeChatUrl(model.endpoint))
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10000
                readTimeout = 25000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                if (apiKey.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer $apiKey")
                }
            }
            val messages = JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
                put(JSONObject().put("role", "user").put("content", userPrompt))
            }
            val body = JSONObject().apply {
                put("model", model.modelId)
                put("temperature", 0.3)
                put("messages", messages)
            }
            conn.outputStream.use { it.write(body.toString().toByteArray(StandardCharsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val textResp = stream?.let { BufferedReader(InputStreamReader(it, StandardCharsets.UTF_8)).readText() } ?: ""
            val elapsed = System.currentTimeMillis() - start
            if (code !in 200..299) {
                return ModelResponse(false, "Errore provider HTTP $code: ${CredentialVault.redactSecrets(textResp.take(280))}", "J-MOD:OPENAI_COMPAT_ERR", elapsed)
            }
            val content = JSONObject(textResp)
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
                .trim()
            ModelResponse(true, content, "J-MOD:OPENAI_COMPAT (${model.modelId})", elapsed)
        } catch (e: Exception) {
            ModelResponse(
                false,
                "Connessione fallita verso '${model.endpoint}': ${CredentialVault.redactSecrets(e.message ?: "errore sconosciuto")}",
                "J-MOD:OPENAI_COMPAT_ERR",
                System.currentTimeMillis() - start
            )
        }
    }

    override fun testConnection(model: ModelEntry, apiKey: String): ConnectionCheck {
        val resp = generate(model, "Rispondi solo OK.", "ping", apiKey)
        return if (resp.ok) ConnectionCheck(true, "CONNESSO (${resp.latencyMs} ms)")
        else ConnectionCheck(false, "ERRORE CONNESSIONE")
    }

    private fun normalizeChatUrl(raw: String): String {
        val clean = raw.trim().trimEnd('/')
        return when {
            clean.endsWith("/chat/completions") -> clean
            clean.endsWith("/v1") -> "$clean/chat/completions"
            else -> "$clean/v1/chat/completions"
        }
    }
}

class OllamaAdapter : ModelAdapter {
    override fun generate(model: ModelEntry, systemPrompt: String, userPrompt: String, apiKey: String): ModelResponse {
        val start = System.currentTimeMillis()
        return try {
            val base = model.endpoint.trim().trimEnd('/')
            val url = URL("$base/api/chat")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8000
                readTimeout = 30000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            val messages = JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
                put(JSONObject().put("role", "user").put("content", userPrompt))
            }
            val body = JSONObject().apply {
                put("model", model.modelId)
                put("stream", false)
                put("messages", messages)
            }
            conn.outputStream.use { it.write(body.toString().toByteArray(StandardCharsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val textResp = stream?.let { BufferedReader(InputStreamReader(it, StandardCharsets.UTF_8)).readText() } ?: ""
            val elapsed = System.currentTimeMillis() - start
            if (code !in 200..299) {
                return ModelResponse(false, "Ollama HTTP $code: ${textResp.take(220)}", "J-MOD:OLLAMA_ERR", elapsed)
            }
            val content = JSONObject(textResp).getJSONObject("message").getString("content").trim()
            ModelResponse(true, content, "J-MOD:OLLAMA (${model.modelId})", elapsed)
        } catch (e: Exception) {
            ModelResponse(false, "Ollama non raggiungibile su ${model.endpoint}: ${e.message}", "J-MOD:OLLAMA_ERR", System.currentTimeMillis() - start)
        }
    }

    override fun testConnection(model: ModelEntry, apiKey: String): ConnectionCheck {
        return try {
            val url = URL("${model.endpoint.trim().trimEnd('/')}/api/tags")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
            }
            if (conn.responseCode in 200..299) ConnectionCheck(true, "CONNESSO (OLLAMA ONLINE)")
            else ConnectionCheck(false, "HTTP ${conn.responseCode}")
        } catch (_: Exception) {
            ConnectionCheck(false, "NON RAGGIUNGIBILE")
        }
    }
}

/**
 * J-MOD — Model Gateway.
 */
class ModelGateway(
    private val db: JanusDatabase,
    private val vault: CredentialVault,
    private val gov: GovernanceEngine,
    private val obs: ObservabilityEngine
) {
    private val adapters: Map<AdapterType, ModelAdapter> = mapOf(
        AdapterType.LOCAL_STUB to LocalDiagnosticAdapter(),
        AdapterType.OLLAMA to OllamaAdapter(),
        AdapterType.OPENAI_COMPAT to OpenAiCompatibleAdapter()
    )

    fun listModels(): List<ModelEntry> = db.getModels()

    fun defaultModel(): ModelEntry = db.getModels().firstOrNull { it.isDefault }
        ?: db.getModels().first()

    fun saveModel(entry: ModelEntry, apiKey: String?) {
        db.upsertModel(entry)
        if (apiKey != null && apiKey.isNotBlank()) {
            vault.saveSecret(secretKeyFor(entry.id), apiKey)
        }
        obs.audit("J-MOD", "Modello registrato [${entry.id}] ${entry.name} (${entry.type.label})")
    }

    fun deleteModel(id: String): Boolean {
        vault.deleteSecret(secretKeyFor(id))
        val ok = db.deleteModel(id)
        if (ok) obs.audit("J-MOD", "Modello rimosso: $id")
        return ok
    }

    fun hasApiKey(modelId: String): Boolean = vault.hasSecret(secretKeyFor(modelId))

    fun testModel(model: ModelEntry): ConnectionCheck {
        if (model.type != AdapterType.LOCAL_STUB && !gov.isAllowed(GovernanceEngine.PERM_EXTERNAL_LLM)) {
            return ConnectionCheck(false, "BLOCCATO DA J-GOV")
        }
        val adapter = adapters[model.type] ?: LocalDiagnosticAdapter()
        val key = vault.getSecret(secretKeyFor(model.id))
        val res = adapter.testConnection(model, key)
        db.updateModelStatus(model.id, res.statusText)
        obs.info("J-MOD", "Test connessione [${model.name}] -> ${res.statusText}")
        return res
    }

    fun generate(model: ModelEntry, systemPrompt: String, userPrompt: String): ModelResponse {
        if (model.type != AdapterType.LOCAL_STUB && !gov.isAllowed(GovernanceEngine.PERM_EXTERNAL_LLM)) {
            obs.warn("J-MOD", "Chiamata esterna bloccata da permesso J-GOV per ${model.name}")
            return ModelResponse(
                ok = false,
                text = "Chiamata verso '${model.name}' bloccata da J-GOV (permesso 'Chiamate modelli esterni' disattivato).",
                providerLabel = "J-GOV:BLOCKED",
                latencyMs = 0L
            )
        }
        val adapter = adapters[model.type] ?: LocalDiagnosticAdapter()
        val key = vault.getSecret(secretKeyFor(model.id))
        val resp = adapter.generate(model, systemPrompt, userPrompt, key)
        obs.info("J-MOD", "Risposta via ${resp.providerLabel} (ok=${resp.ok})", resp.latencyMs)
        return resp
    }

    private fun secretKeyFor(modelRecordId: String) = "model_apikey_$modelRecordId"
}
