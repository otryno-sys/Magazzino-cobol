package com.janus.neural

import com.janus.gateway.ModelResponse
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Android JNI wrapper around libjanus_llama.so (pinned llama.cpp CPU baseline, arm64-v8a).
 * Phase 1 scope: verifies native lifecycle, initialization/release, error handling, and
 * strict input validation. Does NOT bundle or download any GGUF model.
 */
class LlamaCppEngine : NeuralCoreEngine {

    override val engineId: String = "llamacpp_jni_arm64"

    private val lock = Any()
    private val initialized = AtomicBoolean(false)
    private val cancelFlag = AtomicBoolean(false)
    private var loadedModelId: String? = null
    private var loadedModelPath: String? = null

    override fun capabilities(): NeuralCoreCapabilities {
        val loaded = nativeLibLoaded
        val info = if (loaded) {
            runCatching { nativeGetRuntimeInfo() }.getOrDefault("errore lettura info JNI")
        } else {
            "libjanus_llama.so non caricata ($nativeLoadError)"
        }
        return NeuralCoreCapabilities(
            backend = ComputeBackend.CPU,
            maxContextTokens = 4096,
            supportsStreaming = true,
            supportsCancel = true,
            supportsKvCacheSnapshot = false,
            nativeLibraryLoaded = loaded,
            runtimeInfo = info
        )
    }

    override fun isInitialized(): Boolean = initialized.get()

    override fun isModelLoaded(modelId: String?): Boolean = synchronized(lock) {
        val current = loadedModelId ?: return false
        modelId == null || current == modelId
    }

    override fun initialize(): Boolean = synchronized(lock) {
        if (!nativeLibLoaded) return false
        if (initialized.get()) return true
        val ok = runCatching { nativeInit() }.getOrDefault(false)
        initialized.set(ok)
        ok
    }

    override fun loadModel(modelId: String, modelPath: String, config: LoadConfig): LoadResult = synchronized(lock) {
        if (!nativeLibLoaded) {
            return LoadResult(false, "Libreria nativa non disponibile: $nativeLoadError")
        }
        if (!initialized.get()) {
            return LoadResult(false, "LlamaCppEngine non inizializzato.")
        }
        config.validate()?.let { return LoadResult(false, it) }
        if (modelId.isBlank()) return LoadResult(false, "modelId vuoto.")
        val cleanPath = modelPath.trim()
        if (cleanPath.isEmpty()) return LoadResult(false, "modelPath vuoto.")
        val file = File(cleanPath)
        if (!file.exists() || !file.isFile) {
            return LoadResult(false, "File GGUF non trovato: $cleanPath")
        }
        if (!cleanPath.lowercase().endsWith(".gguf")) {
            return LoadResult(false, "Estensione non valida: atteso file .gguf")
        }

        // Release any previous model before loading a new one (single-model RAM discipline).
        if (loadedModelId != null) {
            nativeUnloadModel()
            loadedModelId = null
            loadedModelPath = null
        }

        val err = nativeLoadModel(cleanPath, config.contextSize, config.threads, config.batchSize, config.useMmap)
        return if (err.isEmpty()) {
            loadedModelId = modelId
            loadedModelPath = cleanPath
            LoadResult(true, "Modello caricato via llama.cpp JNI.", modelId)
        } else {
            LoadResult(false, "Errore caricamento nativo: $err")
        }
    }

    override fun unloadModel() {
        synchronized(lock) {
            if (nativeLibLoaded && loadedModelId != null) {
                nativeUnloadModel()
            }
            loadedModelId = null
            loadedModelPath = null
        }
    }

    override fun generateStream(
        request: InferenceRequest,
        onToken: (String) -> Unit
    ): Pair<ModelResponse, InferenceStats> {
        if (!nativeLibLoaded) {
            return ModelResponse(false, "Libreria nativa non disponibile.", "LLAMACPP:LIB_MISSING", 0L) to InferenceStats()
        }
        if (!initialized.get()) {
            return ModelResponse(false, "LlamaCppEngine non inizializzato.", "LLAMACPP:NOT_INITIALIZED", 0L) to InferenceStats()
        }
        request.validate()?.let {
            return ModelResponse(false, "Richiesta non valida: $it", "LLAMACPP:INVALID_REQUEST", 0L) to InferenceStats()
        }
        if (!isModelLoaded(request.modelId)) {
            return ModelResponse(false, "Modello '${request.modelId}' non caricato.", "LLAMACPP:MODEL_NOT_LOADED", 0L) to InferenceStats()
        }

        cancelFlag.set(false)
        if (request.cancelSignal()) {
            return ModelResponse(false, "Inferenza annullata prima dell'avvio.", "LLAMACPP:CANCELLED", 0L) to
                InferenceStats(cancelled = true)
        }

        // Phase 1 boundary: real token generation is only exercised in Phase 2 with a verified GGUF model.
        return ModelResponse(
            ok = false,
            text = "Inferenza neurale non abilitata in Fase 1 (nessun modello GGUF integrato o verificato).",
            providerLabel = "LLAMACPP:PHASE1_NO_MODEL",
            latencyMs = 0L
        ) to InferenceStats(backendUsed = ComputeBackend.CPU)
    }

    override fun cancelCurrent() {
        cancelFlag.set(true)
        if (nativeLibLoaded) {
            runCatching { nativeCancel() }
        }
    }

    override fun close() {
        synchronized(lock) {
            unloadModel()
            if (nativeLibLoaded && initialized.getAndSet(false)) {
                runCatching { nativeShutdown() }
            }
        }
    }

    // Native methods implemented in app/src/main/cpp/janus_llama_jni.cpp
    private external fun nativeGetRuntimeInfo(): String
    private external fun nativeInit(): Boolean
    private external fun nativeLoadModel(
        modelPath: String,
        contextSize: Int,
        threads: Int,
        batchSize: Int,
        useMmap: Boolean
    ): String
    private external fun nativeUnloadModel()
    private external fun nativeCancel()
    private external fun nativeShutdown()

    companion object {
        private val nativeLibLoaded: Boolean
        private val nativeLoadError: String

        init {
            var loaded = false
            var err = ""
            try {
                System.loadLibrary("janus_llama")
                loaded = true
            } catch (t: Throwable) {
                err = t.message ?: t::class.java.simpleName
            }
            nativeLibLoaded = loaded
            nativeLoadError = err
        }
    }
}
