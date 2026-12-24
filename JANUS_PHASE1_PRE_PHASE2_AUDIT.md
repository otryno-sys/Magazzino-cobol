# JANUS 0.2.0 — Audit Finale Pre-Fase 2

- **Data:** 2026-12-24
- **Branch corrente:** `feature/janus-0.2.0-mobile-neural-core` (`HEAD`: `7a123b7`)
- **Baseline `main` / `4b6b663`:** `4b6b6639fc8340fb3868ece741b4895f42670dca` (**invariato**)
- **Modifiche al codice di produzione:** **nessuna** (audit di sola lettura)
- **Push GitHub / download modelli / avvio Fase 2:** **non eseguiti**

---

## 1. Verifica `targetSdk` e metadati Gradle

| Parametro | `2fcf95d` (`0.1.0`) | `4b6b663` (`0.1.1`) | `HEAD` (`7a123b7`) | Differenza |
|---|---|---|---|---|
| `compileSdk` | `35` | `35` | `35` | Nessuna |
| `minSdk` | `26` | `26` | `26` | Nessuna |
| `targetSdk` | `35` | `35` | `35` | Nessuna |
| `versionCode` | `1` | `2` | `2` | Nessuna vs `4b6b663` |
| `versionName` | `"0.1.0"` | `"0.1.1"` | `"0.1.1"` | Nessuna vs `4b6b663` |

**Causa esatta della differenza percepita (`targetSdk 36` vs `35`):**
- Il progetto **JANUS non ha mai usato `targetSdk 36`**. Sia in `0.1.0`, sia in `0.1.1` (`4b6b663`), sia in `HEAD` il valore configurato in `app/build.gradle.kts` e riportato in tutti i documenti (`README.md`, `CHANGELOG.md`, `JANUS_AUDIT_0.1.0.md`, `JANUS_PHASE1_RUNTIME_VALIDATION.md`) è sempre **`35`** (Android 15).
- L'unica modifica in `app/build.gradle.kts` tra `4b6b663` e `HEAD` riguarda `ndkVersion = "28.2.13676358"`, `abiFilters.add("arm64-v8a")` e il blocco `externalNativeBuild.cmake`.
- **Origine probabile della confusione:** nella VM di build sono installate le piattaforme SDK `android-34`, `android-35` e **`android-36`**; quest'ultima è presente solo nell'ambiente SDK e non è mai stata selezionata da JANUS.
- **Proposta:** mantenere `compileSdk = 35` e `targetSdk = 35` (già validati con `WindowInsets` edge-to-edge e allineamento 16 KB). Non è necessaria alcuna modifica prima della Fase 2.

---

## 2. Audit del test strumentale (`LlamaCppRuntimeInstrumentation.kt`)

File esaminati:
- `app/src/androidTest/java/com/janus/neural/LlamaCppRuntimeInstrumentation.kt`
- `app/src/androidTest/AndroidManifest.xml`
- `JANUS_PHASE1_RUNTIME_VALIDATION.md`

### Verifica puntuale delle coperture richieste

| Requisito | Implementato nel codice? | Eseguito su Android reale? | Evidenza |
|---|---|---|---|
| Caricamento libreria JNI (`libjanus_llama.so`) | **SÌ** (`T1`) | **NO** (`adb devices` vuoto) | Controlla `engine.capabilities().nativeLibraryLoaded` |
| `nativeGetRuntimeInfo()` | **SÌ** (`T2`, `T7`) | **NO** | Verifica stringa `"llama.cpp JNI"` e `"backend_init=true"` |
| `nativeInit()` (e idempotenza) | **SÌ** (`T5`, `T6`) | **NO** | Verifica prima e seconda chiamata `initialize()` |
| `nativeShutdown()` (e idempotenza) | **SÌ** (`T15`, `T16`) | **NO** | Verifica `close()` ripetuto senza crash e `isInitialized() == false` |
| Gestione errori e input non validi | **SÌ** (`T3`, `T4`, `T8`–`T14`) | **NO** | Verifica pre-init, `modelId`/path vuoti, file mancante, estensione `.txt`, `contextSize`/`threads`/`batchSize` fuori soglia |
| 20 cicli ripetuti di init/chiusura | **SÌ** (`T17`) | **NO** | `repeat(20)` con `initialize → runtimeInfo → cancel → unload → close` e log `heapDeltaKb` |

### Osservazioni tecniche minori sul test (non bloccanti)
1. `T12`–`T14` verificano `!loadModel(...).ok` su input fuori intervallo passando `"/tmp/x.gguf"`: l'ordine di controllo in `LlamaCppEngine.kt` valuta prima `config.validate()`, quindi il test colpisce il ramo atteso, ma controllare anche il testo del messaggio renderebbe l'asserzione più rigorosa.
2. `T17` misura il delta dello heap JVM (`Runtime.getRuntime()`), non eventuali leak di memoria nativa C++ (`Debug.getNativeHeapAllocatedSize()` o `VmRSS`). Da integrare quando si eseguirà il collaudo su telefono reale.
3. Il manifest di test (`app/src/androidTest/AndroidManifest.xml`) punta correttamente a `com.janus.core.debug` e dichiara zero permessi extra.

---

## 3. Integrità del progetto

- **Branch corrente:** `feature/janus-0.2.0-mobile-neural-core` (**OK**).
- **`main` e `4b6b663`:** identici (`4b6b6639fc8340fb3868ece741b4895f42670dca`, **OK**).
- **Moduli di produzione intatti (`git diff 4b6b663..HEAD --stat`):**
  - `J-GOV`, `J-IDN`, `J-MEM`, `J-CGF`, `J-COR`, `OllamaAdapter`, `MainActivity.kt`, `UiKit.kt`, `AndroidManifest.xml` — **0 righe modificate** (**OK**).
- **Controllo file `.gguf`:**
  - **0 modelli neurali/pesi GGUF** scaricati o inclusi nell'APK.
  - Sono presenti soltanto 19 file fixture di vocabolario (`ggml-vocab-*.gguf`) interni al checkout ignorato da Git `third_party/llama.cpp/models/` (contenuto standard del repository upstream `llama.cpp`, non incluso nell'APK).
- **Test unitari JVM (`gradle testDebugUnitTest --no-daemon`):** **`BUILD SUCCESSFUL in 14s`** — **`17/17` superati** (`JanusCoreUnitTest` 7/7, `ModelGatewayHttpTest` 6/6, `NeuralCoreContractTest` 4/4, `0` falliti, `0` errori).

---

## 4. Rischi residui e controlli su dispositivo reale

1. **Rischio principale:** `libjanus_llama.so` non è ancora mai stata caricata in runtime su Android ARM64 (`adb devices` vuoto). Un errore di caricamento linker o ABI emergerebbe solo su dispositivo/emulatore.
2. **Controlli obbligatori sul Galaxy S25 Ultra:**
   - Installazione `JANUS-Android-0.2.0-phase1-jni-debug.apk` + `JANUS-Android-0.2.0-phase1-jni-androidTest.apk`.
   - Esecuzione `LlamaCppRuntimeInstrumentation` (`T1`–`T17` tutti `PASS`).
   - Verifica `logcat` (`JANUS_JNI_VAL`, `JANUS_LLAMA_JNI`, `AndroidRuntime`) per assenza di crash/SIGILL/errori JNI.
   - Verifica manuale avvio/navigazione delle 8 schermate dell'app invariata.

---

## 5. Raccomandazione motivata per la Fase 2

**Raccomandazione: VIA LIBERA CONDIZIONATA (GO con sequenza sicura).**

- **Perché non ci sono blocchi strutturali:** la presunta incongruenza `targetSdk 36` non esiste (il progetto è sempre stato a `35`), l'isolamento dei moduli di produzione è totale, i `17/17` test JVM sono verdi, la libreria nativa è compilata e allineata a 16 KB, e il test strumentale copre tutti i punti richiesti.
- **Sequenza prudente consigliata:**
  1. Eseguire appena possibile sul **Samsung Galaxy S25 Ultra** il test `LlamaCppRuntimeInstrumentation` già compilato.
  2. In parallelo (oppure subito dopo l'autorizzazione esplicita), si possono avviare in sicurezza i componenti Kotlin testabili su JVM della **Fase 2** (`ModelRepository`, `LocalModelManager`, verifica SHA-256, controlli spazio disco e licenza), **rimandando** l'attivazione e il benchmark reale di un modello GGUF sul telefono a dopo la conferma `T1`–`T17 PASS`.

**Audit concluso. Nessuna modifica al codice effettuata. In attesa di autorizzazione esplicita.**
