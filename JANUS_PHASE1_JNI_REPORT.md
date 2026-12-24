# JANUS — Report Fase 1: Motore JNI Minimo (`JEP-000002`)

- **Data:** 2026-12-24
- **Branch:** `feature/janus-0.2.0-mobile-neural-core` (da baseline `4b6b663`; `main` invariato)
- **Push GitHub:** **non effettuato**
- **Modelli GGUF inclusi o scaricati:** **nessuno**
- **Stato inferenza neurale:** **NON ancora operativa né dichiarata tale** (questa fase dimostra esclusivamente l'integrazione nativa minima pronta a ricevere un modello GGUF in Fase 2).

---

## 1. Dipendenza nativa pinnata e licenze

| Componente | Provenienza | Revisione / Versione | Licenza |
|---|---|---|---|
| `llama.cpp` | `https://github.com/ggml-org/llama.cpp.git` | Commit fisso `5f85959287ca8e7e9bdeff2b03508be33e384010` (`2026-12-24`) | **MIT** (`third_party/LLAMA_CPP_LICENSE.txt`) |
| Android NDK | Google Android SDK | `28.2.13676358` | Android SDK License |
| CMake (SDK) | Google Android SDK | `3.22.1` | BSD 3-Clause |
| `libc++_shared.so` | Android NDK LLVM runtime | Bundled con NDK `28.2.13676358` | Apache 2.0 w/ LLVM Exception |
| Test deps (solo JVM, non nell'APK) | `junit:junit:4.13.2`, `org.json:json:20240303` | Invariate da `0.1.1` | EPL-1.0 / Public Domain |

Manifesto di pin tracciato in [third_party/LLAMA_CPP_PIN.txt](third_party/LLAMA_CPP_PIN.txt).

---

## 2. File creati / modificati e isolamento dei moduli

**Commit separati sul branch `feature/janus-0.2.0-mobile-neural-core`:**
- `cf43edc` — `chore(native): pin llama.cpp commit 5f859592 and record MIT license`
- `7a2ef61` — `feat(neural): add NeuralCoreEngine contract, StubNeuralCoreEngine, and LlamaCppEngine wrapper`
- `99ced87` — `build(jni): add llama.cpp arm64-v8a CMakeLists, minimal JNI bridge, and NDK 28.2 config`
- Commit di fix API `load_mode` + `NeuralCoreContractTest.kt` + `JANUS_PHASE1_JNI_REPORT.md`

**Moduli esplicitamente NON modificati (verificato via `git diff 4b6b663 --stat`):**
- `J-GOV`, `J-IDN`, `J-MEM`, `J-CGF`, `J-COR`, `J-MOD` (`OllamaAdapter` incluso), `MainActivity.kt`, `UiKit.kt`, `AndroidManifest.xml`, branch `main`.

---

## 3. Verifica APK e librerie native (`arm64-v8a`)

- **APK di test:** `JANUS-Android-0.2.0-phase1-jni-debug.apk`
- **Dimensione:** `17 MB` (include `libjanus_llama.so` + `libc++_shared.so`, **nessun modello GGUF**)
- **SHA-256:** `bba1f31fdbe96fd54cb326c405779a9282fffe9ea1d35495f1c1dfaa8a4e208b`
- **Firma (`apksigner verify --verbose`):** **`Verifies`** — APK Signature Scheme v2: `true`, 1 signer (`Android Debug`)

### Librerie native nell'APK (`unzip -l`)
- `lib/arm64-v8a/libjanus_llama.so` (`15.013.360` byte, `ELF64`, `AArch64`)
- `lib/arm64-v8a/libc++_shared.so` (`1.253.544` byte)

### Dipendenze dinamiche (`llvm-readelf -d`)
- `liblog.so`
- `libm.so`
- `libdl.so`
- `libc++_shared.so` *(bundled nell'APK)*
- `libc.so`
- `SONAME`: `libjanus_llama.so`

### Simboli JNI esportati (`llvm-nm -D --defined-only`)
- `Java_com_janus_neural_LlamaCppEngine_nativeGetRuntimeInfo`
- `Java_com_janus_neural_LlamaCppEngine_nativeInit`
- `Java_com_janus_neural_LlamaCppEngine_nativeLoadModel`
- `Java_com_janus_neural_LlamaCppEngine_nativeUnloadModel`
- `Java_com_janus_neural_LlamaCppEngine_nativeCancel`
- `Java_com_janus_neural_LlamaCppEngine_nativeShutdown`

---

## 4. Risultati completi dei test (`gradle testDebugUnitTest assembleDebug --no-daemon`)

**Esito:** **`BUILD SUCCESSFUL`** — **`17/17` test superati**, `0` falliti, `0` errori.

- **`com.janus.JanusCoreUnitTest` (`7/7` — `0.079s`):** tutti i test di regressione `0.1.1` superati.
- **`com.janus.ModelGatewayHttpTest` (`6/6` — `0.084s`):** tutti i test HTTP mock locali superati.
- **`com.janus.NeuralCoreContractTest` (`4/4` — `0.014s`):**
  1. `loadConfig_validatesSafeBounds`
  2. `inferenceRequest_validatesInputs`
  3. `stubEngine_enforcesLifecycleAndCancellation`
  4. `llamaCppEngine_failsGracefullyOnJvmWithoutNativeLib`

---

## 5. Criticità residue e verifiche non ancora eseguibili
1. **Nessun dispositivo Android reale connesso (`adb devices` vuoto):** `System.loadLibrary("janus_llama")`, `nativeInit()` e `nativeShutdown()` non sono ancora stati eseguiti in runtime su Android `arm64-v8a`.
2. **Dimensione `libjanus_llama.so` (15 MB in debug):** normale per build `Debug` con backend CPU `ggml` completo; in release si potrà ridurre ulteriormente con build `Release` e flags mirati.
3. **Generazione token (`nativeGenerateStream`) non ancora implementata:** deliberatamente rimandata alla Fase 2 dopo approvazione esplicita e selezione/verifica del primo modello GGUF.
4. **Checkout `third_party/llama.cpp/` ignorato da Git** (per evitare 5.331 file nel repository): la riproducibilità è garantita dal commit esatto in `third_party/LLAMA_CPP_PIN.txt`.

---

## 6. Punto di arresto
**Fase 1 completata.** Mi fermo in attesa di autorizzazione esplicita prima di avviare la **Fase 2 — Gestione modello locale e prima inferenza offline**.
