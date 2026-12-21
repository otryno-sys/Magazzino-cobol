/*
 * magjrn_jni.c - Bridge JNI minimale per MAGJRN (Android ARM64 & Host Linux JVM)
 *
 * Responsabilita' esclusiva:
 *  - inizializzazione runtime GnuCOBOL (cob_init) con TMPDIR sicuro per Android
 *  - serializzazione delle chiamate via pthread_mutex_t (WORKING-STORAGE non rientrante)
 *  - passaggio diretto del buffer JRQ-BLOCK (361B) -> JRS-BLOCK (3584B) a MAGJRN()
 *
 * Nessuna logica di magazzino risiede in questo file.
 */

#define _POSIX_C_SOURCE 200809L

#include <jni.h>
#include <pthread.h>
#include <stddef.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <libcob.h>

#ifdef __ANDROID__
#include <android/log.h>
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "MAGJRN_JNI", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "MAGJRN_JNI", __VA_ARGS__)
#else
#define LOGI(...) do { } while (0)
#define LOGE(...) do { fprintf(stderr, "MAGJRN_JNI: "); fprintf(stderr, __VA_ARGS__); fprintf(stderr, "\n"); } while (0)
#endif

#if __has_include("magjrn_build_meta.h")
#include "magjrn_build_meta.h"
#else
#define MAGJRN_CONTRACT_MODE "UNKNOWN"
#define MAGJRN_COBC_VERSION  "GnuCOBOL"
#define MAGJRN_GIT_SHA       "unknown"
#endif

#define MAGJRN_JRQ_LEN 361
#define MAGJRN_JRS_LEN 3584

extern int MAGJRN(cob_u8_t *jrq, cob_u8_t *jrs);

static pthread_mutex_t g_cobol_mtx = PTHREAD_MUTEX_INITIALIZER;
static int g_cob_initialized = 0;

static void escape_json_str(const char *src, char *dst, size_t cap) {
    size_t j = 0;
    size_t i;
    if (cap == 0) {
        return;
    }
    for (i = 0; src[i] != '\0' && j + 2 < cap; i++) {
        char c = src[i];
        if (c == '"' || c == '\\') {
            if (j + 3 >= cap) {
                break;
            }
            dst[j++] = '\\';
            dst[j++] = c;
        } else if ((unsigned char)c < 0x20) {
            dst[j++] = ' ';
        } else {
            dst[j++] = c;
        }
    }
    dst[j] = '\0';
}

JNIEXPORT jint JNICALL
Java_com_otryno_magjrn_nativebridge_MagJrnNative_nativeInit(
    JNIEnv *env, jclass cls, jstring jTmpDir) {
    (void)cls;
    pthread_mutex_lock(&g_cobol_mtx);
    if (jTmpDir != NULL) {
        const char *tmp = (*env)->GetStringUTFChars(env, jTmpDir, NULL);
        if (tmp != NULL) {
            if (tmp[0] != '\0') {
                setenv("TMPDIR", tmp, 1);
            }
            (*env)->ReleaseStringUTFChars(env, jTmpDir, tmp);
        }
    }
    setenv("COB_DISABLE_WARNINGS", "Y", 1);
    if (!g_cob_initialized) {
        cob_init(0, NULL);
        g_cob_initialized = 1;
        LOGI("GnuCOBOL runtime initialized (mode=%s, sha=%s)",
             MAGJRN_CONTRACT_MODE, MAGJRN_GIT_SHA);
    }
    pthread_mutex_unlock(&g_cobol_mtx);
    return 0;
}

JNIEXPORT jbyteArray JNICALL
Java_com_otryno_magjrn_nativebridge_MagJrnNative_nativeCall(
    JNIEnv *env, jclass cls, jbyteArray jrqArr) {
    cob_u8_t jrq[MAGJRN_JRQ_LEN];
    cob_u8_t jrs[MAGJRN_JRS_LEN];
    jsize len;
    jbyteArray out;

    (void)cls;
    if (jrqArr == NULL) {
        LOGE("nativeCall: jrqArr is NULL");
        return NULL;
    }
    len = (*env)->GetArrayLength(env, jrqArr);
    if (len != MAGJRN_JRQ_LEN) {
        LOGE("nativeCall: invalid JRQ length %d (expected %d)", (int)len, MAGJRN_JRQ_LEN);
        return NULL;
    }

    memset(jrq, ' ', sizeof(jrq));
    memset(jrs, 0, sizeof(jrs));
    (*env)->GetByteArrayRegion(env, jrqArr, 0, MAGJRN_JRQ_LEN, (jbyte *)jrq);
    if ((*env)->ExceptionCheck(env)) {
        return NULL;
    }

    pthread_mutex_lock(&g_cobol_mtx);
    if (!g_cob_initialized) {
        setenv("COB_DISABLE_WARNINGS", "Y", 1);
        cob_init(0, NULL);
        g_cob_initialized = 1;
    }
    (void)MAGJRN(jrq, jrs);
    pthread_mutex_unlock(&g_cobol_mtx);

    out = (*env)->NewByteArray(env, MAGJRN_JRS_LEN);
    if (out == NULL) {
        return NULL;
    }
    (*env)->SetByteArrayRegion(env, out, 0, MAGJRN_JRS_LEN, (const jbyte *)jrs);
    return out;
}

JNIEXPORT jstring JNICALL
Java_com_otryno_magjrn_nativebridge_MagJrnNative_nativeGetEngineInfo(
    JNIEnv *env, jclass cls) {
    char mode_esc[160];
    char cobc_esc[160];
    char buf[640];
    const char *abi;

    (void)cls;
#if defined(__aarch64__) && defined(__ANDROID__)
    abi = "android-arm64-v8a";
#elif defined(__aarch64__)
    abi = "linux-aarch64";
#elif defined(__x86_64__)
    abi = "linux-x86_64";
#else
    abi = "other";
#endif
    escape_json_str(MAGJRN_CONTRACT_MODE, mode_esc, sizeof(mode_esc));
    escape_json_str(MAGJRN_COBC_VERSION, cobc_esc, sizeof(cobc_esc));
    snprintf(buf, sizeof(buf),
             "{\"abi\":\"%s\",\"cobol\":\"%s\",\"contract_mode\":\"%s\","
             "\"git_sha\":\"%s\",\"lock\":\"F_OFD_SETLK\","
             "\"noreplace\":\"renameat2+link_fallback\","
             "\"jrq_len\":%d,\"jrs_len\":%d}",
             abi, cobc_esc, mode_esc, MAGJRN_GIT_SHA,
             MAGJRN_JRQ_LEN, MAGJRN_JRS_LEN);
    return (*env)->NewStringUTF(env, buf);
}
