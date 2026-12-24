#include <jni.h>
#include <android/log.h>
#include <atomic>
#include <mutex>
#include <string>

#include "llama.h"

#define LOG_TAG "JANUS_LLAMA_JNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {
    std::mutex g_mutex;
    bool g_backend_initialized = false;
    llama_model* g_model = nullptr;
    llama_context* g_ctx = nullptr;
    std::atomic<bool> g_cancel_requested{false};

    void release_model_locked() {
        if (g_ctx != nullptr) {
            llama_free(g_ctx);
            g_ctx = nullptr;
        }
        if (g_model != nullptr) {
            llama_model_free(g_model);
            g_model = nullptr;
        }
    }

    jstring make_jstring(JNIEnv* env, const std::string& value) {
        return env->NewStringUTF(value.c_str());
    }
}

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_janus_neural_LlamaCppEngine_nativeGetRuntimeInfo(JNIEnv* env, jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_mutex);
    std::string info = "llama.cpp JNI (pinned 5f859592, arm64-v8a CPU baseline) | backend_init=";
    info += g_backend_initialized ? "true" : "false";
    info += " | model_loaded=";
    info += (g_model != nullptr) ? "true" : "false";
    return make_jstring(env, info);
}

JNIEXPORT jboolean JNICALL
Java_com_janus_neural_LlamaCppEngine_nativeInit(JNIEnv* /* env */, jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_backend_initialized) {
        llama_backend_init();
        g_backend_initialized = true;
        LOGI("llama_backend_init() completato");
    }
    g_cancel_requested.store(false);
    return JNI_TRUE;
}

JNIEXPORT jstring JNICALL
Java_com_janus_neural_LlamaCppEngine_nativeLoadModel(
    JNIEnv* env,
    jobject /* thiz */,
    jstring j_model_path,
    jint context_size,
    jint threads,
    jint batch_size,
    jboolean use_mmap
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_backend_initialized) {
        return make_jstring(env, "Backend llama.cpp non inizializzato");
    }
    if (j_model_path == nullptr) {
        return make_jstring(env, "Percorso modello nullo");
    }
    const char* path_c = env->GetStringUTFChars(j_model_path, nullptr);
    if (path_c == nullptr) {
        return make_jstring(env, "Impossibile leggere percorso modello");
    }
    std::string path(path_c);
    env->ReleaseStringUTFChars(j_model_path, path_c);

    if (path.empty()) {
        return make_jstring(env, "Percorso modello vuoto");
    }
    if (context_size < 128 || context_size > 16384) {
        return make_jstring(env, "contextSize fuori intervallo sicuro (128..16384)");
    }
    if (threads < 1 || threads > 12) {
        return make_jstring(env, "threads fuori intervallo sicuro (1..12)");
    }
    if (batch_size < 16 || batch_size > 512) {
        return make_jstring(env, "batchSize fuori intervallo sicuro (16..512)");
    }

    release_model_locked();

    llama_model_params mparams = llama_model_default_params();
    mparams.load_mode = (use_mmap == JNI_TRUE) ? LLAMA_LOAD_MODE_MMAP : LLAMA_LOAD_MODE_NONE;
    mparams.n_gpu_layers = 0; // CPU baseline in Phase 1.

    g_model = llama_model_load_from_file(path.c_str(), mparams);
    if (g_model == nullptr) {
        LOGW("llama_model_load_from_file fallito per %s", path.c_str());
        return make_jstring(env, "Impossibile caricare il file GGUF specificato");
    }

    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = static_cast<uint32_t>(context_size);
    cparams.n_batch = static_cast<uint32_t>(batch_size);
    cparams.n_threads = static_cast<int32_t>(threads);
    cparams.n_threads_batch = static_cast<int32_t>(threads);

    g_ctx = llama_init_from_model(g_model, cparams);
    if (g_ctx == nullptr) {
        release_model_locked();
        LOGE("llama_init_from_model fallito");
        return make_jstring(env, "Impossibile inizializzare il contesto llama.cpp");
    }

    LOGI("Modello GGUF caricato: %s (n_ctx=%d, threads=%d)", path.c_str(), context_size, threads);
    return make_jstring(env, "");
}

JNIEXPORT void JNICALL
Java_com_janus_neural_LlamaCppEngine_nativeUnloadModel(JNIEnv* /* env */, jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_mutex);
    release_model_locked();
    LOGI("Modello e contesto scaricati");
}

JNIEXPORT void JNICALL
Java_com_janus_neural_LlamaCppEngine_nativeCancel(JNIEnv* /* env */, jobject /* thiz */) {
    g_cancel_requested.store(true);
    LOGI("Richiesta cancellazione registrata");
}

JNIEXPORT void JNICALL
Java_com_janus_neural_LlamaCppEngine_nativeShutdown(JNIEnv* /* env */, jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_mutex);
    release_model_locked();
    if (g_backend_initialized) {
        llama_backend_free();
        g_backend_initialized = false;
        LOGI("llama_backend_free() completato");
    }
}

} // extern "C"
