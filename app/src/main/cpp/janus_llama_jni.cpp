#include <jni.h>
#include <android/log.h>
#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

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
    std::string g_loaded_path;
    int32_t g_n_ctx = 0;
    int32_t g_n_batch = 0;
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
        g_loaded_path.clear();
        g_n_ctx = 0;
        g_n_batch = 0;
    }

    jstring make_jstring(JNIEnv* env, const std::string& value) {
        return env->NewStringUTF(value.c_str());
    }

    // Returns byte length of the longest valid UTF-8 prefix in buf so accented Italian chars
    // split across two BPE token pieces are never passed half-formed to NewStringUTF.
    size_t valid_utf8_prefix_len(const std::string& s) {
        const size_t n = s.size();
        size_t i = 0;
        while (i < n) {
            const unsigned char c = static_cast<unsigned char>(s[i]);
            size_t len = 1;
            if ((c & 0x80) == 0x00) len = 1;
            else if ((c & 0xE0) == 0xC0) len = 2;
            else if ((c & 0xF0) == 0xE0) len = 3;
            else if ((c & 0xF8) == 0xF0) len = 4;
            else {
                // Invalid lead byte: skip one byte conservatively.
                i += 1;
                continue;
            }
            if (i + len > n) {
                return i; // Incomplete multi-byte sequence at tail: keep buffered.
            }
            i += len;
        }
        return n;
    }

    std::string format_qwen_prompt(const std::string& sys, const std::string& user) {
        std::string p;
        p.reserve(sys.size() + user.size() + 128);
        if (!sys.empty()) {
            p += "<|im_start|>system\n";
            p += sys;
            p += "<|im_end|>\n";
        }
        p += "<|im_start|>user\n";
        p += user;
        p += "<|im_end|>\n<|im_start|>assistant\n";
        return p;
    }

    std::string jstring_to_std(JNIEnv* env, jstring js) {
        if (js == nullptr) return "";
        const char* c = env->GetStringUTFChars(js, nullptr);
        if (c == nullptr) return "";
        std::string out(c);
        env->ReleaseStringUTFChars(js, c);
        return out;
    }

    int64_t now_ms() {
        using namespace std::chrono;
        return duration_cast<milliseconds>(steady_clock::now().time_since_epoch()).count();
    }

    void emit_token(JNIEnv* env, jobject callback, jmethodID on_token_mid, const std::string& text) {
        if (text.empty() || callback == nullptr || on_token_mid == nullptr) return;
        jstring jt = env->NewStringUTF(text.c_str());
        if (jt != nullptr) {
            env->CallVoidMethod(callback, on_token_mid, jt);
            env->DeleteLocalRef(jt);
        }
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
    if (g_n_ctx > 0) {
        info += " | n_ctx=" + std::to_string(g_n_ctx);
    }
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
    std::string path = jstring_to_std(env, j_model_path);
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

    // Avoid duplicate load if the exact same model and context are already resident.
    if (g_model != nullptr && g_ctx != nullptr && g_loaded_path == path && g_n_ctx == context_size) {
        LOGI("Modello già caricato: %s (riuso istanza)", path.c_str());
        return make_jstring(env, "");
    }

    release_model_locked();

    const int64_t t0 = now_ms();
    llama_model_params mparams = llama_model_default_params();
    mparams.load_mode = (use_mmap == JNI_TRUE) ? LLAMA_LOAD_MODE_MMAP : LLAMA_LOAD_MODE_NONE;
    mparams.n_gpu_layers = 0; // CPU baseline.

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

    g_loaded_path = path;
    g_n_ctx = context_size;
    g_n_batch = batch_size;
    LOGI("Modello GGUF caricato in %lld ms: %s (n_ctx=%d, threads=%d, n_batch=%d)",
         static_cast<long long>(now_ms() - t0), path.c_str(), context_size, threads, batch_size);
    return make_jstring(env, "");
}

/**
 * Generates tokens progressively via llama.cpp and streams UTF-8-safe text chunks to Kotlin.
 * Returns jlongArray of 5 elements:
 *   [0] status: 0=OK, 1=CANCELLED, -1=ERROR
 *   [1] promptTokens
 *   [2] generatedTokens
 *   [3] ttftMs
 *   [4] totalMs
 */
JNIEXPORT jlongArray JNICALL
Java_com_janus_neural_LlamaCppEngine_nativeGenerateStream(
    JNIEnv* env,
    jobject /* thiz */,
    jstring j_system_prompt,
    jstring j_user_prompt,
    jint max_tokens,
    jfloat temperature,
    jobject callback
) {
    auto finish = [&](jlong status, jlong prompt_toks, jlong gen_toks, jlong ttft_ms, jlong total_ms) -> jlongArray {
        jlong arr[5] = {status, prompt_toks, gen_toks, ttft_ms, total_ms};
        jlongArray out = env->NewLongArray(5);
        if (out != nullptr) {
            env->SetLongArrayRegion(out, 0, 5, arr);
        }
        return out;
    };

    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_backend_initialized || g_model == nullptr || g_ctx == nullptr) {
        LOGE("nativeGenerateStream chiamato senza modello/contesto valido");
        return finish(-1, 0, 0, 0, 0);
    }
    if (max_tokens < 1 || max_tokens > 4096) {
        LOGE("max_tokens fuori intervallo: %d", max_tokens);
        return finish(-1, 0, 0, 0, 0);
    }

    g_cancel_requested.store(false);
    jmethodID on_token_mid = nullptr;
    if (callback != nullptr) {
        jclass cb_cls = env->GetObjectClass(callback);
        if (cb_cls != nullptr) {
            on_token_mid = env->GetMethodID(cb_cls, "onToken", "(Ljava/lang/String;)V");
            env->DeleteLocalRef(cb_cls);
        }
    }

    const int64_t t_start = now_ms();
    const std::string sys_prompt = jstring_to_std(env, j_system_prompt);
    const std::string user_prompt = jstring_to_std(env, j_user_prompt);
    const std::string full_prompt = format_qwen_prompt(sys_prompt, user_prompt);

    const llama_vocab* vocab = llama_model_get_vocab(g_model);
    if (vocab == nullptr) {
        return finish(-1, 0, 0, 0, now_ms() - t_start);
    }

    // Tokenize prompt (two-pass sizing).
    int32_t n_prompt = -llama_tokenize(
        vocab,
        full_prompt.c_str(),
        static_cast<int32_t>(full_prompt.size()),
        nullptr,
        0,
        true,
        true
    );
    if (n_prompt <= 0) {
        LOGE("llama_tokenize fallito (n_prompt=%d)", n_prompt);
        return finish(-1, 0, 0, 0, now_ms() - t_start);
    }
    const int32_t max_prompt = std::max(16, g_n_ctx - max_tokens - 16);
    if (n_prompt > max_prompt) {
        LOGW("Prompt troncato da %d a %d token per rispettare n_ctx=%d", n_prompt, max_prompt, g_n_ctx);
    }

    std::vector<llama_token> prompt_tokens(static_cast<size_t>(n_prompt));
    int32_t got = llama_tokenize(
        vocab,
        full_prompt.c_str(),
        static_cast<int32_t>(full_prompt.size()),
        prompt_tokens.data(),
        static_cast<int32_t>(prompt_tokens.size()),
        true,
        true
    );
    if (got < 0) {
        return finish(-1, 0, 0, 0, now_ms() - t_start);
    }
    prompt_tokens.resize(static_cast<size_t>(std::min(got, max_prompt)));
    const int32_t prompt_len = static_cast<int32_t>(prompt_tokens.size());

    // Clear KV cache for deterministic isolated request execution.
    llama_memory_t mem = llama_get_memory(g_ctx);
    if (mem != nullptr) {
        llama_memory_clear(mem, true);
    }

    // Decode prompt in safe n_batch chunks.
    const int32_t chunk_cap = std::max(16, g_n_batch);
    llama_batch batch = llama_batch_init(chunk_cap, 0, 1);

    int32_t n_cur = 0;
    while (n_cur < prompt_len) {
        if (g_cancel_requested.load()) {
            llama_batch_free(batch);
            return finish(1, prompt_len, 0, 0, now_ms() - t_start);
        }
        const int32_t chunk = std::min(chunk_cap, prompt_len - n_cur);
        batch.n_tokens = chunk;
        for (int32_t i = 0; i < chunk; ++i) {
            batch.token[i] = prompt_tokens[static_cast<size_t>(n_cur + i)];
            batch.pos[i] = n_cur + i;
            batch.n_seq_id[i] = 1;
            batch.seq_id[i][0] = 0;
            batch.logits[i] = (n_cur + i == prompt_len - 1) ? 1 : 0;
        }
        if (llama_decode(g_ctx, batch) != 0) {
            LOGE("llama_decode prompt fallito a pos=%d", n_cur);
            llama_batch_free(batch);
            return finish(-1, prompt_len, 0, 0, now_ms() - t_start);
        }
        n_cur += chunk;
    }

    // Build sampler chain.
    llama_sampler_chain_params sparams = llama_sampler_chain_default_params();
    llama_sampler* smpl = llama_sampler_chain_init(sparams);
    if (temperature <= 0.0f) {
        llama_sampler_chain_add(smpl, llama_sampler_init_greedy());
    } else {
        llama_sampler_chain_add(smpl, llama_sampler_init_top_k(40));
        llama_sampler_chain_add(smpl, llama_sampler_init_top_p(0.90f, 1));
        llama_sampler_chain_add(smpl, llama_sampler_init_temp(temperature));
        llama_sampler_chain_add(smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
    }

    int64_t ttft_ms = 0;
    int32_t n_gen = 0;
    bool cancelled = false;
    std::string utf8_buf;
    char piece_buf[256];

    for (int32_t step = 0; step < max_tokens; ++step) {
        if (g_cancel_requested.load()) {
            cancelled = true;
            break;
        }

        const llama_token next_tok = llama_sampler_sample(smpl, g_ctx, -1);
        if (llama_vocab_is_eog(vocab, next_tok)) {
            break;
        }

        const int32_t piece_len = llama_token_to_piece(vocab, next_tok, piece_buf, sizeof(piece_buf), 0, false);
        if (piece_len > 0) {
            utf8_buf.append(piece_buf, static_cast<size_t>(piece_len));
            const size_t safe_len = valid_utf8_prefix_len(utf8_buf);
            if (safe_len > 0) {
                if (ttft_ms == 0) {
                    ttft_ms = now_ms() - t_start;
                }
                std::string chunk_out = utf8_buf.substr(0, safe_len);
                utf8_buf.erase(0, safe_len);
                emit_token(env, callback, on_token_mid, chunk_out);
                if (env->ExceptionCheck()) {
                    env->ExceptionClear();
                    cancelled = true;
                    break;
                }
            }
        }
        n_gen++;

        // Feed sampled token back for the next decode step.
        batch.n_tokens = 1;
        batch.token[0] = next_tok;
        batch.pos[0] = n_cur;
        batch.n_seq_id[0] = 1;
        batch.seq_id[0][0] = 0;
        batch.logits[0] = 1;
        if (llama_decode(g_ctx, batch) != 0) {
            LOGE("llama_decode generation fallito a step=%d", step);
            llama_sampler_free(smpl);
            llama_batch_free(batch);
            return finish(-1, prompt_len, n_gen, ttft_ms, now_ms() - t_start);
        }
        n_cur++;
        if (n_cur >= g_n_ctx) {
            LOGW("Raggiunto limite n_ctx=%d", g_n_ctx);
            break;
        }
    }

    // Flush any remaining complete UTF-8 bytes if not cancelled.
    if (!cancelled && !utf8_buf.empty()) {
        const size_t safe_len = valid_utf8_prefix_len(utf8_buf);
        if (safe_len > 0) {
            emit_token(env, callback, on_token_mid, utf8_buf.substr(0, safe_len));
        }
    }

    llama_sampler_free(smpl);
    llama_batch_free(batch);

    const int64_t total_ms = now_ms() - t_start;
    LOGI("Generazione %s: prompt=%d tok, gen=%d tok, ttft=%lld ms, total=%lld ms",
         cancelled ? "ANNULLATA" : "OK", prompt_len, n_gen,
         static_cast<long long>(ttft_ms), static_cast<long long>(total_ms));
    return finish(cancelled ? 1 : 0, prompt_len, n_gen, ttft_ms, total_ms);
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
