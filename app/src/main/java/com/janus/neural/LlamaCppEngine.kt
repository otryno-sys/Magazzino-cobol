package com.janus.neural

import com.janus.gateway.ModelResponse
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Callback interface invoked from JNI on every complete UTF-8 text chunk generated.
 */
interface TokenStreamCallback {
    fun onToken(piece: String)
}

/**
 * Android JNI wrapper around libjanus_llama.so (pinned llama.cpp CPU baseline, arm64-v8a).
 * Phase 2B: real GGUF loading, streaming token generation, cooperative cancellation,
 * duplicate-load prevention, and safe resource release.
 */
class LlamaCppEngine : NeuralCoreEngine {

    override val engineId: String = "llamacpp_jni_arm64"

    private val lock = Any()
    private val initialized = AtomicBoolean(false)
    private val cancelFlag = AtomicBoolean(false)
    private var loadedModelId: String? = null
    private var loadedModelPath: String? = null
    private var loadedContextSize: Int = 0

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

        // Prevent duplicate loading of the exact same model and context size.
        if (loadedModelId == modelId && loadedModelPath == cleanPath && loadedContextSize == config.contextSize) {
            return LoadResult(true, "Modello già caricato (istanza riutilizzata).", modelId)
        }

        // Release any previous model before loading a new one (single-model RAM discipline).
        if (loadedModelId != null) {
            nativeUnloadModel()
            loadedModelId = null
            loadedModelPath = null
            loadedContextSize = 0
        }

        val err = nativeLoadModel(cleanPath, config.contextSize, config.threads, config.batchSize, config.useMmap)
        return if (err.isEmpty()) {
            loadedModelId = modelId
            loadedModelPath = cleanPath
            loadedContextSize = config.contextSize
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
            loadedContextSize = 0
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
                InferenceStats(backendUsed = ComputeBackend.CPU, cancelled = true)
        }

        val outputBuilder = StringBuilder()
        val cb = object : TokenStreamCallback {
            override fun onToken(piece: String) {
                if (cancelFlag.get() || request.cancelSignal()) {
                    nativeCancel()
                    return
                }
                outputBuilder.append(piece)
                onToken(piece)
            }
        }

        val metrics = runCatching {
            nativeGenerateStream(
                request.systemPrompt,
                request.userPrompt,
                request.maxTokens,
                request.temperature,
                cb
            )
        }.getOrNull() ?: return ModelResponse(
            false,
            "Errore interno durante nativeGenerateStream.",
            "LLAMACPP:NATIVE_ERROR",
            0L
        ) to InferenceStats(backendUsed = ComputeBackend.CPU)

        if (metrics.size < 5) {
            return ModelResponse(false, "Risposta metriche JNI incompleta.", "LLAMACPP:NATIVE_ERROR", 0L) to
                InferenceStats(backendUsed = ComputeBackend.CPU)
        }

        val status = metrics[0]
        val promptToks = metrics[1].toInt()
        val genToks = metrics[2].toInt()
        val ttftMs = metrics[3]
        val totalMs = metrics[4]
        val genDurationMs = (totalMs - ttftMs).coerceAtLeast(1L)
        val tps = if (genToks > 0) (genToks * 1000.0) / genDurationMs else 0.0
        val peakRamMb = (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (1024L * 1024L)

        val stats = InferenceStats(
            promptTokens = promptToks,
            generatedTokens = genToks,
            ttftMs = ttftMs,
            tokensPerSec = tps,
            peakRamMb = peakRamMb,
            backendUsed = ComputeBackend.CPU,
            cancelled = status == 1L
        )

        return when (status) {
            0L -> ModelResponse(
                ok = true,
                text = outputBuilder.toString().trim(),
                providerLabel = "LLAMACPP:LOCAL (${request.modelId})",
                latencyMs = totalMs
            ) to stats
            1L -> ModelResponse(
                ok = false,
                text = outputBuilder.toString().trim(),
                providerLabel = "LLAMACPP:CANCELLED",
                latencyMs = totalMs
            ) to stats
            else -> ModelResponse(
                ok = false,
                text = "Errore durante la generazione locale via llama.cpp.",
                providerLabel = "LLAMACPP:GENERATION_ERROR",
                latencyMs = totalMs
            ) to stats
        }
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
    private external fun nativeGenerateStream(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        temperature: Float,
        callback: TokenStreamCallback
    ): LongArray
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
