package com.janus

import com.janus.gateway.EndpointPolicy
import com.janus.gateway.LocalDiagnosticAdapter
import com.janus.model.*
import com.janus.security.CredentialVault
import com.janus.storage.BackupCodec
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class JanusCoreUnitTest {

    @Test
    fun secretRedaction_masksApiKeysBearerGhpAndHeaders() {
        val raw = "Authorization: Bearer super_secret_token_123456 key=sk-1234567890abcdef " +
            "api_key=mysecretvalue99 gh=ghp_AbCdEfGhIjKlMnOp x-api-key: topsecret123"
        val safe = CredentialVault.redactSecrets(raw)
        assertFalse(safe.contains("super_secret_token_123456"))
        assertFalse(safe.contains("sk-1234567890abcdef"))
        assertFalse(safe.contains("mysecretvalue99"))
        assertFalse(safe.contains("ghp_AbCdEfGhIjKlMnOp"))
        assertFalse(safe.contains("topsecret123"))
        assertTrue(safe.contains("[REDACTED]"))
    }

    @Test
    fun endpointPolicy_allowsLocalHttpAndRemoteHttps_blocksRemoteHttp() {
        assertNull(EndpointPolicy.validate("https://openrouter.ai/api/v1"))
        assertNull(EndpointPolicy.validate("https://api.openai.com/v1/chat/completions"))
        assertNull(EndpointPolicy.validate("http://127.0.0.1:11434"))
        assertNull(EndpointPolicy.validate("http://localhost:8080/v1"))
        assertNull(EndpointPolicy.validate("http://10.0.2.2:11434"))

        assertNotNull(EndpointPolicy.validate("http://api.openai.com/v1"))
        assertNotNull(EndpointPolicy.validate("http://example.com:8080"))
        assertNotNull(EndpointPolicy.validate("ftp://127.0.0.1:21"))
        assertNotNull(EndpointPolicy.validate(""))
    }

    @Test
    fun backupCodec_validatesComplete11TableBackup() {
        val root = JSONObject().apply {
            put("system", "JANUS")
            put("schemaVersion", BackupCodec.SCHEMA_VERSION)
            BackupCodec.REQUIRED_SECTIONS.forEach { put(it, JSONArray()) }
        }
        val res = BackupCodec.validate(root.toString())
        assertTrue(res is BackupCodec.ValidationResult.Valid)
    }

    @Test
    fun backupCodec_rejectsMalformedMissingSectionWrongSystemAndSecrets() {
        assertTrue(BackupCodec.validate("{not json").let { it is BackupCodec.ValidationResult.Invalid })
        assertTrue(BackupCodec.validate("").let { it is BackupCodec.ValidationResult.Invalid })

        val missingSection = JSONObject().apply {
            put("system", "JANUS")
            put("schemaVersion", BackupCodec.SCHEMA_VERSION)
            put("memories", JSONArray())
        }
        assertTrue(BackupCodec.validate(missingSection.toString()) is BackupCodec.ValidationResult.Invalid)

        val wrongSystem = JSONObject().apply {
            put("system", "OTHER")
            put("schemaVersion", BackupCodec.SCHEMA_VERSION)
            BackupCodec.REQUIRED_SECTIONS.forEach { put(it, JSONArray()) }
        }
        assertTrue(BackupCodec.validate(wrongSystem.toString()) is BackupCodec.ValidationResult.Invalid)

        val withApiKey = JSONObject().apply {
            put("system", "JANUS")
            put("schemaVersion", BackupCodec.SCHEMA_VERSION)
            BackupCodec.REQUIRED_SECTIONS.forEach { put(it, JSONArray()) }
            getJSONArray("models").put(JSONObject().put("id", "m1").put("apiKey", "sk-leak123456"))
        }
        assertTrue(BackupCodec.validate(withApiKey.toString()) is BackupCodec.ValidationResult.Invalid)
    }

    @Test
    fun cognitiveGenome_hasAll10RequiredCategoriesAnd6Statuses() {
        assertEquals(10, CapabilityCategory.values().size)
        assertEquals(6, CapabilityStatus.values().size)
        assertTrue(CapabilityStatus.values().contains(CapabilityStatus.NOT_ACQUIRED))
        assertTrue(CapabilityStatus.values().contains(CapabilityStatus.INTEGRATED))
    }

    @Test
    fun memoryTypes_includeLockedIdentityAndOperationalTypes() {
        val types = MemoryType.values().toSet()
        assertTrue(types.contains(MemoryType.IDENTITY))
        assertTrue(types.contains(MemoryType.WORKING))
        assertTrue(types.contains(MemoryType.EPISODIC))
        assertTrue(types.contains(MemoryType.SEMANTIC))
        assertTrue(types.contains(MemoryType.PROCEDURAL))
        assertTrue(types.contains(MemoryType.RESEARCH))
    }

    @Test
    fun localDiagnosticAdapter_isTransparentWithoutFakeAi() {
        val adapter = LocalDiagnosticAdapter()
        val model = ModelEntry(
            id = "mod_test",
            name = "JANUS Local Diagnostic Core",
            vendor = "JANUS",
            type = AdapterType.LOCAL_STUB,
            isLocal = true,
            endpoint = "local://janus-core",
            modelId = "none",
            connectionStatus = "DISPONIBILE",
            license = "Interna",
            knownCapabilities = "Diagnostica",
            hardwareInfo = "CPU",
            isDefault = true
        )
        val resp = adapter.generate(model, "sys", "Ciao", "")
        assertTrue(resp.ok)
        assertTrue(resp.text.contains("Nessun modello generativo"))
        assertEquals("J-MOD:LOCAL_DIAGNOSTIC", resp.providerLabel)
    }
}
