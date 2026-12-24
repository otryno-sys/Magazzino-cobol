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

/**
 * Transport security policy enforced in code in addition to network_security_config.xml:
 * remote endpoints MUST use HTTPS; cleartext HTTP is allowed strictly for local loopback hosts.
 */
object EndpointPolicy {
    private val LOCAL_HTTP_HOSTS = setOf("localhost", "127.0.0.1", "10.0.2.2", "::1")

    fun validate(rawUrl: String): String? {
        val clean = rawUrl.trim()
        if (clean.isEmpty()) return "Endpoint URL vuoto."
        val url = try {
            URL(clean)
        } catch (_: Exception) {
            return "Endpoint URL non valido."
        }
        val protocol = url.protocol.lowercase()
        val host = url.host.lowercase()
        if (host.isEmpty()) return "Host mancante nell'endpoint URL."
        return when (protocol) {
            "https" -> null
            "http" -> if (host in LOCAL_HTTP_HOSTS) null
            else "HTTP non cifrato consentito solo per host locali (localhost, 127.0.0.1, 10.0.2.2). Usa HTTPS per endpoint remoti."
            else -> "Protocollo '$protocol' non supportato (usa HTTPS, o HTTP solo in locale)."
        }
    }
}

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
        EndpointPolicy.validate(model.endpoint)?.let { policyErr ->
            return ModelResponse(false, "Endpoint rifiutato: $policyErr", "J-MOD:POLICY_BLOCKED", 0L)
        }
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(normalizeChatUrl(model.endpoint))
            conn = (url.openConnection() as HttpURLConnection).apply {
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
            val textResp = stream?.use { BufferedReader(InputStreamReader(it, StandardCharsets.UTF_8)).readText() } ?: ""
            val elapsed = System.currentTimeMillis() - start
            if (code !in 200..299) {
                return ModelResponse(
                    false,
                    "Errore provider HTTP $code: ${CredentialVault.redactSecrets(textResp.take(280))}",
                    "J-MOD:OPENAI_COMPAT_ERR",
                    elapsed
                )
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
        } finally {
            conn?.disconnect()
        }
    }

    override fun testConnection(model: ModelEntry, apiKey: String): ConnectionCheck {
        EndpointPolicy.validate(model.endpoint)?.let {
            return ConnectionCheck(false, "BLOCCATO: $it")
        }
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
        EndpointPolicy.validate(model.endpoint)?.let { policyErr ->
            return ModelResponse(false, "Endpoint rifiutato: $policyErr", "J-MOD:POLICY_BLOCKED", 0L)
        }
        var conn: HttpURLConnection? = null
        return try {
            val base = model.endpoint.trim().trimEnd('/')
            val url = URL("$base/api/chat")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8000
                readTimeout = 30000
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
                put("stream", false)
                put("messages", messages)
            }
            conn.outputStream.use { it.write(body.toString().toByteArray(StandardCharsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val textResp = stream?.use { BufferedReader(InputStreamReader(it, StandardCharsets.UTF_8)).readText() } ?: ""
            val elapsed = System.currentTimeMillis() - start
            if (code !in 200..299) {
                return ModelResponse(
                    false,
                    "Ollama HTTP $code: ${CredentialVault.redactSecrets(textResp.take(240))}",
                    "J-MOD:OLLAMA_ERR",
                    elapsed
                )
            }
            val content = JSONObject(textResp).getJSONObject("message").getString("content").trim()
            ModelResponse(true, content, "J-MOD:OLLAMA (${model.modelId})", elapsed)
        } catch (e: Exception) {
            ModelResponse(
                false,
                "Ollama non raggiungibile su ${model.endpoint}: ${CredentialVault.redactSecrets(e.message ?: "errore sconosciuto")}",
                "J-MOD:OLLAMA_ERR",
                System.currentTimeMillis() - start
            )
        } finally {
            conn?.disconnect()
        }
    }

    override fun testConnection(model: ModelEntry, apiKey: String): ConnectionCheck {
        EndpointPolicy.validate(model.endpoint)?.let {
            return ConnectionCheck(false, "BLOCCATO: $it")
        }
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("${model.endpoint.trim().trimEnd('/')}/api/tags")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
            }
            val code = conn.responseCode
            if (code in 200..299) {
                val body = conn.inputStream?.use { BufferedReader(InputStreamReader(it, StandardCharsets.UTF_8)).readText() } ?: ""
                val modelsArr = runCatching { JSONObject(body).optJSONArray("models") }.getOrNull()
                if (modelsArr != null && model.modelId.isNotBlank()) {
                    var found = false
                    for (i in 0 until modelsArr.length()) {
                        val name = modelsArr.getJSONObject(i).optString("name", "")
                        if (name == model.modelId || name.startsWith("${model.modelId}:")) {
                            found = true
                            break
                        }
                    }
                    if (!found) {
                        return ConnectionCheck(true, "ONLINE (MODELLO '${model.modelId}' NON TROVATO)")
                    }
                }
                ConnectionCheck(true, "CONNESSO (OLLAMA ONLINE)")
            } else {
                ConnectionCheck(false, "HTTP $code")
            }
        } catch (e: Exception) {
            ConnectionCheck(false, "NON RAGGIUNGIBILE: ${CredentialVault.redactSecrets(e.message ?: "")}".trim())
        } finally {
            conn?.disconnect()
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

    /**
     * Validates endpoint policy and saves model configuration; returns null on success or error message.
     */
    fun saveModel(entry: ModelEntry, apiKey: String?): String? {
        if (entry.type != AdapterType.LOCAL_STUB) {
            EndpointPolicy.validate(entry.endpoint)?.let { return it }
            if (entry.modelId.isBlank()) return "Model ID obbligatorio."
        }
        db.upsertModel(entry)
        if (apiKey != null && apiKey.isNotBlank()) {
            vault.saveSecret(secretKeyFor(entry.id), apiKey)
        }
        obs.audit("J-MOD", "Modello registrato [${entry.id}] ${entry.name} (${entry.type.label})")
        return null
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
