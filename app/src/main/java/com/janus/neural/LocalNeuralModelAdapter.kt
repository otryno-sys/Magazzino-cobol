package com.janus.neural

import com.janus.gateway.ConnectionCheck
import com.janus.gateway.ModelAdapter
import com.janus.gateway.ModelResponse
import com.janus.model.ModelEntry

/**
 * Provider-agnostic ModelAdapter wrapper exposing any NeuralCoreEngine
 * (local mobile llama.cpp, future NPU LiteRT-LM, or future remote PC node)
 * through the existing J-MOD interface without modifying J-COR or OllamaAdapter.
 */
class LocalNeuralModelAdapter(
    private val engine: NeuralCoreEngine,
    private val repository: ModelRepository
) : ModelAdapter {

    override fun generate(
        model: ModelEntry,
        systemPrompt: String,
        userPrompt: String,
        apiKey: String
    ): ModelResponse {
        val record = repository.get(model.modelId)
            ?: return ModelResponse(
                ok = false,
                text = "Modello locale '${model.modelId}' non registrato in ModelRepository.",
                providerLabel = "J-MOD:LOCAL_CORE_MISSING",
                latencyMs = 0L
            )
        if (record.state != LocalModelState.READY_UNLOADED && record.state != LocalModelState.LOADED) {
            return ModelResponse(
                ok = false,
                text = "Modello '${record.spec.displayName}' non pronto (stato: ${record.state}).",
                providerLabel = "J-MOD:LOCAL_CORE_NOT_READY",
                latencyMs = 0L
            )
        }
        val req = InferenceRequest(
            modelId = record.spec.id,
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            contextWindow = record.spec.defaultContextTokens
        )
        val (resp, _) = engine.generateStream(req) {}
        return resp
    }

    fun generateStream(
        model: ModelEntry,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 256,
        temperature: Float = 0.3f,
        cancelSignal: () -> Boolean = { false },
        onToken: (String) -> Unit
    ): Pair<ModelResponse, InferenceStats> {
        val record = repository.get(model.modelId)
            ?: return ModelResponse(
                ok = false,
                text = "Modello locale '${model.modelId}' non registrato in ModelRepository.",
                providerLabel = "J-MOD:LOCAL_CORE_MISSING",
                latencyMs = 0L
            ) to InferenceStats()
        if (record.state != LocalModelState.READY_UNLOADED && record.state != LocalModelState.LOADED) {
            return ModelResponse(
                ok = false,
                text = "Modello '${record.spec.displayName}' non pronto (stato: ${record.state}).",
                providerLabel = "J-MOD:LOCAL_CORE_NOT_READY",
                latencyMs = 0L
            ) to InferenceStats()
        }
        val req = InferenceRequest(
            modelId = record.spec.id,
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            maxTokens = maxTokens,
            temperature = temperature,
            contextWindow = record.spec.defaultContextTokens,
            cancelSignal = cancelSignal
        )
        return engine.generateStream(req, onToken)
    }

    override fun testConnection(model: ModelEntry, apiKey: String): ConnectionCheck {
        val caps = engine.capabilities()
        if (!caps.nativeLibraryLoaded) {
            return ConnectionCheck(false, "LIBRERIA NATIVA NON CARICATA")
        }
        val record = repository.get(model.modelId)
            ?: return ConnectionCheck(false, "MODELLO NON IN CATALOGO")
        return when (record.state) {
            LocalModelState.LOADED -> ConnectionCheck(true, "CARICATO (${caps.backend})")
            LocalModelState.READY_UNLOADED -> ConnectionCheck(true, "PRONTO SU DISCO (NON CARICATO)")
            else -> ConnectionCheck(false, "STATO: ${record.state}")
        }
    }
}
