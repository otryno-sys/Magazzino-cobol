package com.janus.neural

import com.janus.gateway.ModelResponse
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Pure-JVM deterministic implementation used for contract/lifecycle testing
 * without requiring a native .so library or GGUF model file.
 * Does NOT claim real neural inference.
 */
class StubNeuralCoreEngine : NeuralCoreEngine {

    override val engineId: String = "stub_neural_core"

    private val initialized = AtomicBoolean(false)
    private val cancelled = AtomicBoolean(false)
    private var loadedModelId: String? = null

    override fun capabilities(): NeuralCoreCapabilities = NeuralCoreCapabilities(
        backend = ComputeBackend.CPU,
        maxContextTokens = 4096,
        supportsStreaming = true,
        supportsCancel = true,
        supportsKvCacheSnapshot = false,
        nativeLibraryLoaded = false,
        runtimeInfo = "STUB (solo test contratto JVM, nessuna inferenza neurale)"
    )

    override fun isInitialized(): Boolean = initialized.get()

    override fun isModelLoaded(modelId: String?): Boolean {
        val current = loadedModelId ?: return false
        return modelId == null || current == modelId
    }

    override fun initialize(): Boolean {
        initialized.set(true)
        return true
    }

    override fun loadModel(modelId: String, modelPath: String, config: LoadConfig): LoadResult {
        if (!initialized.get()) {
            return LoadResult(false, "Motore non inizializzato.")
        }
        config.validate()?.let { return LoadResult(false, it) }
        if (modelId.isBlank()) return LoadResult(false, "modelId vuoto.")
        if (modelPath.isBlank()) return LoadResult(false, "modelPath vuoto.")
        if (!File(modelPath).exists()) {
            return LoadResult(false, "File modello non trovato: $modelPath")
        }
        loadedModelId = modelId
        return LoadResult(true, "Stub load registrato (nessun peso neurale reale caricato).", modelId)
    }

    override fun unloadModel() {
        loadedModelId = null
    }

    override fun generateStream(
        request: InferenceRequest,
        onToken: (String) -> Unit
    ): Pair<ModelResponse, InferenceStats> {
        if (!initialized.get()) {
            return ModelResponse(false, "Motore non inizializzato.", "NEURAL:NOT_INITIALIZED", 0L) to InferenceStats()
        }
        request.validate()?.let {
            return ModelResponse(false, "Richiesta non valida: $it", "NEURAL:INVALID_REQUEST", 0L) to InferenceStats()
        }
        if (!isModelLoaded(request.modelId)) {
            return ModelResponse(false, "Modello '${request.modelId}' non caricato.", "NEURAL:MODEL_NOT_LOADED", 0L) to InferenceStats()
        }
        cancelled.set(false)
        if (request.cancelSignal() || cancelled.get()) {
            return ModelResponse(false, "Inferenza interrotta prima dell'avvio.", "NEURAL:CANCELLED", 0L) to
                InferenceStats(cancelled = true)
        }
        return ModelResponse(
            ok = false,
            text = "StubNeuralCoreEngine non esegue inferenza neurale reale.",
            providerLabel = "NEURAL:STUB_NO_INFERENCE",
            latencyMs = 0L
        ) to InferenceStats()
    }

    override fun cancelCurrent() {
        cancelled.set(true)
    }

    override fun close() {
        unloadModel()
        initialized.set(false)
    }
}
