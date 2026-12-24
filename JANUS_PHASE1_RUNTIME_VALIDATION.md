# JANUS 0.2.0 — Verifica Runtime Preliminare dopo Fase 1

- **Data:** 2026-12-24
- **Branch:** `feature/janus-0.2.0-mobile-neural-core` (baseline `4b6b663` e `main` invariati)
- **Push GitHub:** **non effettuato**
- **Modelli GGUF scaricati/integrati:** **nessuno**
- **`nativeGenerateStream`:** **non implementato** (come richiesto)
- **UI di produzione e moduli core (`J-GOV`, `J-IDN`, `J-MEM`, `J-CGF`, `J-COR`, `OllamaAdapter`):** **non modificati**

---

## 1. Artefatti verificati

| Artefatto | Dimensione | SHA-256 | Firma |
|---|---|---|---|
| `JANUS-Android-0.2.0-phase1-jni-debug.apk` | `17 MB` | `bba1f31fdbe96fd54cb326c405779a9282fffe9ea1d35495f1c1dfaa8a4e208b` | **`Verifies`** (v2) |
| `JANUS-Android-0.2.0-phase1-jni-androidTest.apk` | `12 KB` | `f98d42c1f943d405cd37bc520ec106e32f05d060607bf0ba9d0b7297e896ffb2` | **`Verifies`** |

---

## 2. Test realmente eseguiti in questo ambiente

### 2.1 Verifica installabilità e metadati ARM64 (`aapt2 dump badging`) — **SUPERATO**
- `package`: `com.janus.core.debug` (`versionCode=2`, `versionName='0.1.1'`)
- `minSdkVersion`: `26` (Android 8.0) / `targetSdkVersion`: `35` (Android 15)
- `native-code`: **`arm64-v8a`**
- `launchable-activity`: `com.janus.ui.MainActivity`
- Permessi: `android.permission.INTERNET`, `android.permission.ACCESS_NETWORK_STATE` (nessun permesso non necessario)

### 2.2 Allineamento 16 KB per Android 15 (`zipalign -c -P 16 -v 4`) — **SUPERATO**
- `lib/arm64-v8a/libc++_shared.so` — **OK**
- `lib/arm64-v8a/libjanus_llama.so` — **OK**
- `resources.arsc` — **OK**
- Esito finale: **`Verification succesful`**

### 2.3 Allineamento segmenti ELF (`llvm-readelf -l` su `libjanus_llama.so`) — **SUPERATO**
- Tutti e 3 i segmenti `LOAD` hanno allineamento **`0x4000` (16 KB)** — conforme ai requisiti Android 15+ sui dispositivi a pagina da 16 KB.

### 2.4 Compilazione e firma del test strumentale isolato — **SUPERATO**
- File: `app/src/androidTest/java/com/janus/neural/LlamaCppRuntimeInstrumentation.kt` + `app/src/androidTest/AndroidManifest.xml`
- Zero nuove dipendenze (`android.app.Instrumentation` puro, compatibile con `android.useAndroidX=false`).
- Comando: `gradle assembleDebugAndroidTest --no-daemon` — **`BUILD SUCCESSFUL in 25s`**, firma verificata con `apksigner`.

### 2.5 Test unitari JVM già verificati (Fase 1) — **SUPERATO (`17/17`)**
- `JanusCoreUnitTest` (`7/7`), `ModelGatewayHttpTest` (`6/6`), `NeuralCoreContractTest` (`4/4`).

---

## 3. Test NON eseguibili in questo ambiente (dispositivo ARM64 assente)

`adb devices -l` ha restituito **lista vuota** (`List of devices attached` senza dispositivi né emulatori).

Di conseguenza **NON sono stati eseguiti** e non vengono dichiarati superati:
- Installazione reale via `adb install` sul Samsung Galaxy S25 Ultra.
- Caricamento runtime di `libjanus_llama.so` tramite `System.loadLibrary("janus_llama")`.
- Esecuzione reale di `nativeGetRuntimeInfo()`, `nativeInit()`, `nativeShutdown()`.
- Stress test da 20 cicli `init → info → cancel → unload → close` su hardware ARM64.
- Acquisizione `logcat` e verifica assenza di crash/leak nativi in runtime.

---

## 4. Procedura pronta per l'esecuzione su dispositivo Android ARM64

Il runner `LlamaCppRuntimeInstrumentation` esegue **17 verifiche (`T1`–`T17`)**:
- `T1`–`T2`: caricamento `libjanus_llama.so` e verifica stringa `nativeGetRuntimeInfo()`.
- `T3`–`T4`: rifiuto `loadModel` e `generateStream` prima di `nativeInit()`.
- `T5`–`T7`: `nativeInit()`, idempotenza seconda chiamata e stato `backend_init=true`.
- `T8`–`T14`: gestione errori/input non validi (blank `modelId`, blank path, file mancante, estensione errata `.txt`, `contextSize=16`, `threads=99`, `batchSize=2048`).
- `T15`–`T16`: `close()`/`nativeShutdown()` e sicurezza della seconda chiusura.
- `T17`: ciclo ripetuto **20 volte** (`init → info → cancel → unload → close`) con misura delta heap JVM (`heapDeltaKb`).

**Comandi da eseguire con il telefono collegato via USB/ADB:**
```bash
adb install -r JANUS-Android-0.2.0-phase1-jni-debug.apk
adb install -r JANUS-Android-0.2.0-phase1-jni-androidTest.apk
adb logcat -c
adb shell am instrument -w com.janus.core.debug.test/com.janus.neural.LlamaCppRuntimeInstrumentation
adb logcat -d -s JANUS_JNI_VAL JANUS_LLAMA_JNI AndroidRuntime
```

---

## 5. Problemi individuati e modifiche necessarie

- **Problemi bloccanti individuati:** **nessuno** nelle verifiche statiche, di packaging, di allineamento 16 KB o di compilazione del test strumentale.
- **Note minori non bloccanti:**
  1. `versionName` è ancora `'0.1.1'` in `app/build.gradle.kts` (coerente con Fase 1, dove non è stata modificata la UI/versione esterna; andrà aggiornato a `0.2.0` nella fase finale di rilascio).
  2. La dimensione di `libjanus_llama.so` è `15 MB` in `Debug` (normale con simboli/backend CPU completo; ottimizzabile in `Release`).
- **Modifiche strutturali necessarie prima della Fase 2:** **nessuna**. L'infrastruttura nativa `arm64-v8a` è già allineata a 16 KB e pronta per il test strumentale su dispositivo reale.

---

## 6. Punto di arresto
In attesa dell'esecuzione su dispositivo reale (o di tua autorizzazione esplicita) prima di avviare la **Fase 2**.
