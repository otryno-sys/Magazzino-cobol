package com.janus

import com.janus.gateway.OllamaAdapter
import com.janus.gateway.OpenAiCompatibleAdapter
import com.janus.model.AdapterType
import com.janus.model.ModelEntry
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Real localhost HTTP mock server (pure java.net.ServerSocket, zero extra deps) verifying:
 * - 200 OK parsing for OpenAiCompatibleAdapter & OllamaAdapter
 * - HTTP error status + secret redaction
 * - malformed JSON handling without crash
 * - Ollama /api/tags model presence detection
 * - EndpointPolicy blocking remote cleartext HTTP before any network call
 */
class ModelGatewayHttpTest {

    private lateinit var serverSocket: ServerSocket
    private val running = AtomicBoolean(true)
    private val pool = Executors.newSingleThreadExecutor()
    private var port: Int = 0

    @Volatile
    private var responseCode: Int = 200

    @Volatile
    private var responseBody: String = ""

    @Before
    fun setUp() {
        serverSocket = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        port = serverSocket.localPort
        pool.execute {
            while (running.get()) {
                try {
                    val socket = serverSocket.accept()
                    socket.use { s ->
                        val reader = BufferedReader(InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8))
                        var contentLength = 0
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                            if (line.lowercase().startsWith("content-length:")) {
                                contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                            }
                        }
                        if (contentLength > 0) {
                            val buf = CharArray(contentLength)
                            reader.read(buf, 0, contentLength)
                        }
                        val bodyBytes = responseBody.toByteArray(StandardCharsets.UTF_8)
                        val statusText = when (responseCode) {
                            200 -> "OK"
                            401 -> "Unauthorized"
                            else -> "Error"
                        }
                        val header = "HTTP/1.1 $responseCode $statusText\r\n" +
                            "Content-Type: application/json\r\n" +
                            "Content-Length: ${bodyBytes.size}\r\n" +
                            "Connection: close\r\n\r\n"
                        val out = s.getOutputStream()
                        out.write(header.toByteArray(StandardCharsets.UTF_8))
                        out.write(bodyBytes)
                        out.flush()
                    }
                } catch (_: Exception) {
                    if (!running.get()) break
                }
            }
        }
    }

    @After
    fun tearDown() {
        running.set(false)
        runCatching { serverSocket.close() }
        pool.shutdownNow()
    }

    private fun testModel(type: AdapterType, endpoint: String, modelId: String) = ModelEntry(
        id = "m_test",
        name = "Mock Model",
        vendor = "Mock",
        type = type,
        isLocal = true,
        endpoint = endpoint,
        modelId = modelId,
        connectionStatus = "TEST",
        license = "MIT",
        knownCapabilities = "Test",
        hardwareInfo = "Localhost",
        isDefault = false
    )

    @Test
    fun openAiAdapter_parsesValidResponse() {
        responseCode = 200
        responseBody = """{"choices":[{"message":{"content":"Risposta mock OK"}}]}"""
        val res = OpenAiCompatibleAdapter().generate(
            testModel(AdapterType.OPENAI_COMPAT, "http://127.0.0.1:$port/v1", "test-model"),
            "sys", "ciao", "sk-testsecret999"
        )
        assertTrue(res.ok)
        assertEquals("Risposta mock OK", res.text)
    }

    @Test
    fun openAiAdapter_redactsSecretsOnHttpError() {
        responseCode = 401
        responseBody = """{"error":"Invalid key sk-leaksecret12345 and Bearer abcdefghij12345"}"""
        val res = OpenAiCompatibleAdapter().generate(
            testModel(AdapterType.OPENAI_COMPAT, "http://127.0.0.1:$port/v1", "test-model"),
            "sys", "ciao", "sk-leaksecret12345"
        )
        assertFalse(res.ok)
        assertFalse(res.text.contains("sk-leaksecret12345"))
        assertFalse(res.text.contains("abcdefghij12345"))
        assertTrue(res.text.contains("[REDACTED]"))
    }

    @Test
    fun openAiAdapter_handlesMalformedJsonGracefully() {
        responseCode = 200
        responseBody = """{broken json"""
        val res = OpenAiCompatibleAdapter().generate(
            testModel(AdapterType.OPENAI_COMPAT, "http://127.0.0.1:$port/v1", "test-model"),
            "sys", "ciao", ""
        )
        assertFalse(res.ok)
        assertTrue(res.text.contains("Connessione fallita"))
    }

    @Test
    fun openAiAdapter_blocksRemoteCleartextHttp() {
        val res = OpenAiCompatibleAdapter().generate(
            testModel(AdapterType.OPENAI_COMPAT, "http://remote.example.com/v1", "test-model"),
            "sys", "ciao", "sk-secret123456"
        )
        assertFalse(res.ok)
        assertEquals("J-MOD:POLICY_BLOCKED", res.providerLabel)
    }

    @Test
    fun ollamaAdapter_parsesValidResponseAndRedactsErrors() {
        responseCode = 200
        responseBody = """{"message":{"content":"Ciao da Ollama mock"}}"""
        val okRes = OllamaAdapter().generate(
            testModel(AdapterType.OLLAMA, "http://127.0.0.1:$port", "llama3.2:3b"),
            "sys", "ciao", ""
        )
        assertTrue(okRes.ok)
        assertEquals("Ciao da Ollama mock", okRes.text)

        responseCode = 500
        responseBody = """{"error":"Upstream failure token=ollamaSecret999"}"""
        val errRes = OllamaAdapter().generate(
            testModel(AdapterType.OLLAMA, "http://127.0.0.1:$port", "llama3.2:3b"),
            "sys", "ciao", ""
        )
        assertFalse(errRes.ok)
        assertFalse(errRes.text.contains("ollamaSecret999"))
        assertTrue(errRes.text.contains("[REDACTED]"))
    }

    @Test
    fun ollamaAdapter_testConnectionChecksModelPresenceAndBlocksRemoteHttp() {
        responseCode = 200
        responseBody = """{"models":[{"name":"llama3.2:3b"}]}"""
        val found = OllamaAdapter().testConnection(
            testModel(AdapterType.OLLAMA, "http://127.0.0.1:$port", "llama3.2:3b"), ""
        )
        assertTrue(found.ok)
        assertTrue(found.statusText.contains("CONNESSO"))

        val missing = OllamaAdapter().testConnection(
            testModel(AdapterType.OLLAMA, "http://127.0.0.1:$port", "nonexistent:7b"), ""
        )
        assertTrue(missing.ok)
        assertTrue(missing.statusText.contains("NON TROVATO"))

        val blocked = OllamaAdapter().testConnection(
            testModel(AdapterType.OLLAMA, "http://remote.ollama.example:11434", "llama3.2:3b"), ""
        )
        assertFalse(blocked.ok)
        assertTrue(blocked.statusText.contains("BLOCCATO"))
    }
}
