package com.janus

import com.janus.neural.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class NeuralCoreContractTest {

    @Test
    fun loadConfig_validatesSafeBounds() {
        assertNull(LoadConfig().validate())
        assertNull(LoadConfig(contextSize = 4096, threads = 6, batchSize = 256).validate())

        assertNotNull(LoadConfig(contextSize = 32).validate())
        assertNotNull(LoadConfig(contextSize = 65536).validate())
        assertNotNull(LoadConfig(threads = 0).validate())
        assertNotNull(LoadConfig(threads = 32).validate())
        assertNotNull(LoadConfig(batchSize = 4).validate())
        assertNotNull(LoadConfig(batchSize = 2048).validate())
    }

    @Test
    fun inferenceRequest_validatesInputs() {
        assertNull(InferenceRequest("m1", "sys", "ciao").validate())
        assertNotNull(InferenceRequest("", "sys", "ciao").validate())
        assertNotNull(InferenceRequest("m1", "sys", "").validate())
        assertNotNull(InferenceRequest("m1", "sys", "ciao", maxTokens = 0).validate())
        assertNotNull(InferenceRequest("m1", "sys", "ciao", temperature = -0.1f).validate())
        assertNotNull(InferenceRequest("m1", "sys", "ciao", temperature = 3.0f).validate())
        assertNotNull(InferenceRequest("m1", "sys", "ciao", contextWindow = 64).validate())
    }

    @Test
    fun stubEngine_enforcesLifecycleAndCancellation() {
        val engine = StubNeuralCoreEngine()
        assertFalse(engine.isInitialized())
        assertFalse(engine.isModelLoaded())

        // Loading before init must fail cleanly
        assertFalse(engine.loadModel("m1", "/nonexistent.gguf").ok)

        // Generate before init must fail cleanly
        val (preResp, _) = engine.generateStream(InferenceRequest("m1", "s", "ciao")) {}
        assertFalse(preResp.ok)
        assertEquals("NEURAL:NOT_INITIALIZED", preResp.providerLabel)

        assertTrue(engine.initialize())
        assertTrue(engine.isInitialized())

        // Missing file rejected
        assertFalse(engine.loadModel("m1", "/nonexistent_janus_test.gguf").ok)

        // Valid temp file loads in stub mode
        val tmp = File.createTempFile("janus_stub_", ".gguf")
        try {
            val loaded = engine.loadModel("m1", tmp.absolutePath)
            assertTrue(loaded.ok)
            assertTrue(engine.isModelLoaded("m1"))
            assertFalse(engine.isModelLoaded("other"))

            // Invalid request rejected
            val (badReq, _) = engine.generateStream(InferenceRequest("m1", "s", "")) {}
            assertFalse(badReq.ok)
            assertEquals("NEURAL:INVALID_REQUEST", badReq.providerLabel)

            // Cancelled request stops before execution
            val (cancResp, cancStats) = engine.generateStream(
                InferenceRequest("m1", "s", "ciao", cancelSignal = { true })
            ) {}
            assertFalse(cancResp.ok)
            assertTrue(cancStats.cancelled)
            assertEquals("NEURAL:CANCELLED", cancResp.providerLabel)

            // Normal stub response honestly states no real neural inference
            val (stubResp, _) = engine.generateStream(InferenceRequest("m1", "s", "ciao")) {}
            assertFalse(stubResp.ok)
            assertEquals("NEURAL:STUB_NO_INFERENCE", stubResp.providerLabel)

            engine.unloadModel()
            assertFalse(engine.isModelLoaded())
        } finally {
            tmp.delete()
            engine.close()
        }
        assertFalse(engine.isInitialized())
    }

    @Test
    fun llamaCppEngine_failsGracefullyOnJvmWithoutNativeLib() {
        val engine = LlamaCppEngine()
        val caps = engine.capabilities()
        assertFalse(caps.nativeLibraryLoaded)
        assertFalse(engine.initialize())
        assertFalse(engine.loadModel("m1", "/tmp/does_not_exist.gguf").ok)
        val (resp, _) = engine.generateStream(InferenceRequest("m1", "s", "ciao")) {}
        assertFalse(resp.ok)
        assertEquals("LLAMACPP:LIB_MISSING", resp.providerLabel)
        // Must not throw on cancel/unload/close
        engine.cancelCurrent()
        engine.unloadModel()
        engine.close()
    }
}
