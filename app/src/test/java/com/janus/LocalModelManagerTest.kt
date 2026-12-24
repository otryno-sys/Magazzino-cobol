package com.janus

import com.janus.model.AdapterType
import com.janus.model.ModelEntry
import com.janus.neural.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class LocalModelManagerTest {

    private lateinit var tempDir: File
    private lateinit var repository: ModelRepository
    private lateinit var stubEngine: StubNeuralCoreEngine

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("janus_models_test_").toFile()
        repository = ModelRepository()
        stubEngine = StubNeuralCoreEngine().apply { initialize() }
    }

    @After
    fun tearDown() {
        stubEngine.close()
        tempDir.deleteRecursively()
    }

    @Test
    fun candidateCatalog_startsNotDownloaded_withVerified1_5bAndPending3b() {
        val all = repository.listAll()
        assertTrue(all.size >= 2)
        all.forEach { record ->
            assertEquals(LocalModelState.NOT_DOWNLOADED, record.state)
            assertFalse(record.isLicenseAccepted())
        }
        val m15 = repository.get("qwen2.5-1.5b-instruct-q4_k_m")!!
        assertEquals(64, m15.spec.expectedSha256.length)
        assertEquals(1_117_320_736L, m15.spec.expectedSizeBytes)

        val m3 = repository.get("qwen2.5-3b-instruct-q4_k_m")!!
        assertEquals(ModelRepository.HASH_PENDING, m3.spec.expectedSha256)
    }

    @Test
    fun preflight_enforcesLicenseHttpsHashAndFreeSpace() {
        val manager = LocalModelManager(tempDir, repository, stubEngine) { 10_000_000_000L }

        // 1. Default candidate has unaccepted license
        assertFalse(manager.preflightDownloadCheck("qwen2.5-3b-instruct-q4_k_m").ok)

        // 2. Accept license on 3B -> still blocked by PENDING_VERIFICATION hash
        assertTrue(repository.acceptLicense("qwen2.5-3b-instruct-q4_k_m"))
        val pendingHashRes = manager.preflightDownloadCheck("qwen2.5-3b-instruct-q4_k_m")
        assertFalse(pendingHashRes.ok)
        assertTrue(pendingHashRes.message.contains("SHA-256"))

        // 3. HTTP download URL rejected
        val httpSpec = LocalModelSpec(
            id = "http_model",
            displayName = "HTTP Model",
            parameterClass = "1B",
            quantization = "Q4_K_M",
            fileName = "model.gguf",
            downloadUrl = "http://insecure.example.com/model.gguf",
            expectedSizeBytes = 1024L,
            expectedSha256 = "0".repeat(64),
            estimatedRamMb = 500L,
            defaultContextTokens = 2048,
            licenseName = "MIT",
            licenseUrl = "https://example.com/license",
            provenanceNote = "test"
        )
        assertNull(repository.registerCustom(httpSpec))
        repository.acceptLicense("http_model")
        val httpRes = manager.preflightDownloadCheck("http_model")
        assertFalse(httpRes.ok)
        assertTrue(httpRes.message.contains("HTTPS"))

        // 4. Insufficient disk space rejected
        val validSpec = httpSpec.copy(id = "valid_model", downloadUrl = "https://example.com/model.gguf")
        assertNull(repository.registerCustom(validSpec))
        repository.acceptLicense("valid_model")
        val lowSpaceMgr = LocalModelManager(tempDir, repository, stubEngine) { 500_000_000L }
        assertFalse(lowSpaceMgr.preflightDownloadCheck("valid_model").ok)

        // 5. All checks satisfied -> pass
        assertTrue(manager.preflightDownloadCheck("valid_model").ok)
    }

    @Test
    fun verifyAndInstall_promotesOnValidSha256_andDeletesOnMismatch() {
        val goodPart = File(tempDir, "good.gguf.part").apply { writeText("janus-fake-gguf-payload-v1") }
        val expectedHash = LocalModelManager.computeSha256(goodPart)

        val spec = LocalModelSpec(
            id = "test_model_sha",
            displayName = "Test Model",
            parameterClass = "0B",
            quantization = "TEST",
            fileName = "test.gguf",
            downloadUrl = "https://example.com/test.gguf",
            expectedSizeBytes = goodPart.length(),
            expectedSha256 = expectedHash,
            estimatedRamMb = 100L,
            defaultContextTokens = 2048,
            licenseName = "MIT",
            licenseUrl = "https://example.com/mit",
            provenanceNote = "unit-test"
        )
        assertNull(repository.registerCustom(spec))
        repository.acceptLicense(spec.id)

        val manager = LocalModelManager(tempDir, repository, stubEngine) { 10_000_000_000L }

        // Corrupt file must be rejected and deleted
        val badPart = File(tempDir, "bad.gguf.part").apply { writeText("corrupted-bytes") }
        val badRes = manager.verifyAndInstallStagedFile(spec.id, badPart)
        assertFalse(badRes.ok)
        assertFalse(badPart.exists())
        assertEquals(LocalModelState.ERROR_CORRUPTED, repository.get(spec.id)?.state)

        // Valid file promoted atomically
        val okRes = manager.verifyAndInstallStagedFile(spec.id, goodPart)
        assertTrue(okRes.ok)
        assertFalse(goodPart.exists())
        assertTrue(File(okRes.filePath).exists())
        assertEquals(LocalModelState.READY_UNLOADED, repository.get(spec.id)?.state)
        assertEquals(expectedHash, repository.get(spec.id)?.verifiedSha256)

        // Load in stub engine, then removeModel must unload first and delete file
        assertTrue(stubEngine.loadModel(spec.id, okRes.filePath).ok)
        assertTrue(stubEngine.isModelLoaded(spec.id))

        val rmRes = manager.removeModel(spec.id)
        assertTrue(rmRes.ok)
        assertFalse(stubEngine.isModelLoaded(spec.id))
        assertFalse(File(okRes.filePath).exists())
        assertEquals(LocalModelState.REMOVED, repository.get(spec.id)?.state)
    }

    @Test
    fun localNeuralModelAdapter_reportsHonestStateErrors() {
        val adapter = LocalNeuralModelAdapter(stubEngine, repository)
        val missingEntry = ModelEntry(
            id = "m_x", name = "X", vendor = "JANUS", type = AdapterType.LOCAL_STUB,
            isLocal = true, endpoint = "local://x", modelId = "unknown_model",
            connectionStatus = "NONE", license = "MIT", knownCapabilities = "", hardwareInfo = "", isDefault = false
        )
        val missingResp = adapter.generate(missingEntry, "sys", "ciao", "")
        assertFalse(missingResp.ok)
        assertEquals("J-MOD:LOCAL_CORE_MISSING", missingResp.providerLabel)

        val notReadyEntry = missingEntry.copy(modelId = "qwen2.5-1.5b-instruct-q4_k_m")
        val notReadyResp = adapter.generate(notReadyEntry, "sys", "ciao", "")
        assertFalse(notReadyResp.ok)
        assertEquals("J-MOD:LOCAL_CORE_NOT_READY", notReadyResp.providerLabel)

        val testCheck = adapter.testConnection(notReadyEntry, "")
        assertFalse(testCheck.ok)
    }
}
