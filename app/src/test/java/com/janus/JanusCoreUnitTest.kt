package com.janus

import com.janus.gateway.LocalDiagnosticAdapter
import com.janus.model.*
import com.janus.security.CredentialVault
import org.junit.Assert.*
import org.junit.Test

class JanusCoreUnitTest {

    @Test
    fun secretRedaction_masksApiKeysAndBearerTokens() {
        val raw = "Authorization: Bearer super_secret_token_123456 key=sk-1234567890abcdef api_key=mysecretvalue99"
        val safe = CredentialVault.redactSecrets(raw)
        assertFalse(safe.contains("super_secret_token_123456"))
        assertFalse(safe.contains("sk-1234567890abcdef"))
        assertFalse(safe.contains("mysecretvalue99"))
        assertTrue(safe.contains("[REDACTED]"))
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
