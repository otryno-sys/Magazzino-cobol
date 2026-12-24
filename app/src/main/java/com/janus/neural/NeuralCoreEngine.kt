package com.janus.neural

import com.janus.gateway.ModelResponse

/**
 * Abstract hardware/runtime contract for JANUS Neural Core engines.
 * Allows plugging in local mobile llama.cpp, future LiteRT-LM NPU, or remote PC nodes
 * without modifying J-COR.
 */
enum class ComputeBackend {
    CPU,
    GPU_OPENCL,
    GPU_VULKAN,
    NPU_HEXAGON,
    REMOTE_NODE
}

data class NeuralCoreCapabilities(
    val backend: ComputeBackend,
    val maxContextTokens: Int,
    val supportsStreaming: Boolean,
    val supportsCancel: Boolean,
    val supportsKvCacheSnapshot: Boolean,
    val nativeLibraryLoaded: Boolean,
    val runtimeInfo: String
)

data class LoadConfig(
    val contextSize: Int = 2048,
    val threads: Int = 4,
    val batchSize: Int = 128,
    val useMmap: Boolean = true
) {
    fun validate(): String? = when {
        contextSize !in 128..16384 -> "contextSize fuori intervallo sicuro (128..16384): $contextSize"
        threads !in 1..12 -> "threads fuori intervallo sicuro (1..12): $threads"
        batchSize !in 16..512 -> "batchSize fuori intervallo sicuro (16..512): $batchSize"
        else -> null
    }
}

data class LoadResult(
    val ok: Boolean,
    val message: String,
    val modelId: String = ""
)

data class InferenceRequest(
    val modelId: String,
    val systemPrompt: String,
    val userPrompt: String,
    val maxTokens: Int = 256,
    val temperature: Float = 0.3f,
    val contextWindow: Int = 2048,
    val cancelSignal: () -> Boolean = { false }
) {
    fun validate(): String? = when {
        modelId.isBlank() -> "modelId vuoto."
        userPrompt.isBlank() -> "userPrompt vuoto."
        maxTokens !in 1..4096 -> "maxTokens fuori intervallo sicuro (1..4096): $maxTokens"
        temperature < 0f || temperature > 2.0f -> "temperature fuori intervallo (0.0..2.0): $temperature"
        contextWindow !in 128..16384 -> "contextWindow fuori intervallo sicuro (128..16384): $contextWindow"
        else -> null
    }
}

data class InferenceStats(
    val promptTokens: Int = 0,
    val generatedTokens: Int = 0,
    val ttftMs: Long = 0L,
    val tokensPerSec: Double = 0.0,
    val peakRamMb: Long = 0L,
    val backendUsed: ComputeBackend = ComputeBackend.CPU,
    val cancelled: Boolean = false
)

interface NeuralCoreEngine : AutoCloseable {
    val engineId: String
    fun capabilities(): NeuralCoreCapabilities
    fun isInitialized(): Boolean
    fun isModelLoaded(modelId: String? = null): Boolean
    fun initialize(): Boolean
    fun loadModel(modelId: String, modelPath: String, config: LoadConfig = LoadConfig()): LoadResult
    fun unloadModel()
    fun generateStream(
        request: InferenceRequest,
        onToken: (String) -> Unit
    ): Pair<ModelResponse, InferenceStats>
    fun cancelCurrent()
    override fun close()
}
