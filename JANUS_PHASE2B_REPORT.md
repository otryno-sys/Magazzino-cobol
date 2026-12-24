# JANUS 0.2.0 — Report Fase 2B (Motore di Inferenza Locale Offline)

- **Data:** 2026-12-24
- **Branch:** `feature/janus-0.2.0-mobile-neural-core` (`main` e baseline `4b6b663` **invariati**)
- **Regime:** **progetto privato e sperimentale** (nessuna pubblicazione su Google Play, nessuna distribuzione pubblica/terzi, nessun push su GitHub)
- **Dispositivo target:** Samsung Galaxy S25 Ultra (Snapdragon 8 Elite, 12 GB RAM, Android 15)
- **Backup pre-Fase 2B verificato:** `/home/antigravity/janus_backups/janus-0.2.0-pre-phase2b-4a0f938/` (`SHA256SUMS.txt` `4/4 OK`, `55` file ripristinati in test isolato)

> **Dichiarazione di trasparenza obbligatoria:** poiché in questo ambiente Linux remoto **`adb devices -l` è vuoto**, **l'inferenza neurale reale su Samsung Galaxy S25 Ultra NON è ancora stata eseguita e non viene dichiarata completata sul dispositivo.** Tutto il codice nativo JNI, il downloader HTTPS riprendibile, i metadati ufficiali verificati di `Qwen2.5-1.5B-Instruct Q4_K_M`, i test JVM e l'APK sperimentale `arm64-v8a` sono invece **implementati, compilati e verificati**.

---

## 1. Artefatti e checksum SHA-256

| Artefatto | Dimensione | SHA-256 | Verifica |
|---|---|---|---|
| `JANUS-Android-0.2.0-phase2b-debug.apk` | `31 MB` | `d224346a321362fef10ccb8cfde7cb470e35a59290c94d4f46fd13101273143d` | `apksigner` **`Verifies` (v2)**, `zipalign -c -P 16` **OK** |
| `Qwen2.5-1.5B-Instruct Q4_K_M` *(ufficiale Hugging Face — **non scaricato** su questo host)* | `1.117.320.736` byte (~`1.04 GiB`) | `6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e` | Licenza **`apache-2.0`**, fonte `https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf` |
| `Qwen2.5-3B-Instruct Q4_K_M` | — | `PENDING_VERIFICATION` | **Non scaricato** (rimandato a decisione successiva) |

---

## 2. Cosa è stato implementato e verificato in questa sessione

### 2.1 `nativeGenerateStream` in C++/JNI (`bba3f29`)
- File: `app/src/main/cpp/janus_llama_jni.cpp`, `app/src/main/java/com/janus/neural/LlamaCppEngine.kt`.
- Funzionalità reali implementate:
  - Tokenizzazione a doppio passaggio (`llama_tokenize`) con troncamento sicuro entro `n_ctx`.
  - Formattazione prompt ChatML compatibile con `Qwen2.5-Instruct`.
  - Pulizia KV cache (`llama_memory_clear`) per richieste isolate.
  - Decodifica prompt chunked rispettando `n_batch`.
  - Catena campionamento (`greedy` se `temperature <= 0`, altrimenti `top_k=40`, `top_p=0.90`, `temp`, `dist`).
  - **Buffer UTF-8 sicuro** per caratteri accentati italiani (`à`, `è`, `é`, `ì`, `ò`, `ù`) spezzati tra token BPE.
  - Streaming progressivo verso Kotlin tramite `TokenStreamCallback.onToken(piece)`.
  - Cancellazione cooperativa (`g_cancel_requested`) controllata tra ogni token.
  - Prevenzione caricamenti duplicati dello stesso modello/contesto e rilascio pulito di `llama_sampler`, `llama_batch`, `llama_context`, `llama_model`.
  - Metriche reali restituite via `LongArray`: `[status, promptTokens, generatedTokens, ttftMs, totalMs]` + calcolo `tokensPerSec` e `peakRamMb`.

### 2.2 Simboli JNI esportati verificati (`llvm-nm -D`)
- `nativeGetRuntimeInfo`
- `nativeInit`
- `nativeLoadModel`
- **`nativeGenerateStream`**
- `nativeUnloadModel`
- `nativeCancel`
- `nativeShutdown`

### 2.3 Download HTTPS riprendibile e adattatore streaming (`f18fe40`)
- **`ModelRepository.kt`:** inseriti dimensione esatta, `SHA-256` ufficiale e licenza `Apache-2.0` di `Qwen2.5-1.5B-Instruct Q4_K_M` (verificati tramite API ufficiale Hugging Face il `2026-12-24`). `Qwen 3B` lasciato esplicitamente in `PENDING_VERIFICATION`.
- **`LocalModelManager.kt`:** aggiunto `downloadModel(modelId, onProgress, isCancelled)` con **HTTPS obbligatorio**, ripresa tramite header HTTP `Range` su file `.part`, cancellazione cooperativa senza perdere byte validi, chiusura connessione in `finally`, verifica **SHA-256** streaming e promozione atomica `.part → .gguf`.
- **`LocalNeuralModelAdapter.kt`:** aggiunto overload `generateStream(...)` con `onToken`, `maxTokens`, `temperature` e `cancelSignal`.

### 2.4 Test automatici JVM (`gradle testDebugUnitTest --no-daemon`)
- **Esito:** **`BUILD SUCCESSFUL in 40s`** — **`21/21` test superati**, `0` falliti, `0` errori:
  - `JanusCoreUnitTest`: **`7/7`** (`0.071s`)
  - `LocalModelManagerTest`: **`4/4`** (`0.046s`)
  - `ModelGatewayHttpTest`: **`6/6`** (`0.064s`)
  - `NeuralCoreContractTest`: **`4/4`** (`0.009s`)

### 2.5 Isolamento dei moduli protetti
Verificato: **`0` righe modificate** in `J-GOV`, `J-IDN`, `J-MEM`, `J-CGF`, `J-COR`, `OllamaAdapter`, `MainActivity.kt` e `UiKit.kt`.

---

## 3. Passaggi NON ancora eseguibili in questo ambiente (richiedono Galaxy S25 Ultra)

1. Esecuzione di `LlamaCppRuntimeInstrumentation` (`T1`–`T17`) su hardware ARM64 reale.
2. Download effettivo o import locale del file `qwen2.5-1.5b-instruct-q4_k_m.gguf` sullo smartphone e verifica `SHA-256` on-device.
3. Prima inferenza reale in italiano in **modalità aereo** (offline completo) e più richieste consecutive.
4. Misurazione reale di: RAM `PSS`/nativa, temperatura (`thermalStatus`), consumo batteria, tempo di caricamento, `TTFT`, `tok/s`, throttling su sessioni da 5–15 minuti e verifica assenza chiamate cloud.

---

## 4. Problemi residui e note tecniche
1. **Warning API deprecate in `llama.cpp` (`5f859592`):** la build segnala 7 warning di deprecazione su `llama_batch_init`, `llama_batch_free` e `llama_decode` (sostituite in futuro da `llama_batch_ext_*` / `llama_process`). Funzionano correttamente ma vanno migrate in un successivo refactoring.
2. **Dimensione APK Debug (`31 MB`):** include simboli di debug nativi; in build `Release` con strip completo scenderà sensibilmente.
3. **UI di produzione non ancora collegata** (per rispettare il vincolo della Fase 2B): la schermata di download/inferenza locale in `MainActivity.kt` va autorizzata nella fase successiva.
4. **Confronto con `Qwen 3B`:** rimandato a dopo i risultati reali sul Galaxy S25 Ultra con `Qwen 1.5B`.

---

## 5. Punto di arresto
**Lo sviluppo si ferma qui.** APK, metadati ufficiali, backup, commit separati e `JANUS_PHASE2B_REPORT.md` sono pronti. In attesa del collaudo su **Samsung Galaxy S25 Ultra** e di una nuova autorizzazione esplicita prima della Fase 3.
