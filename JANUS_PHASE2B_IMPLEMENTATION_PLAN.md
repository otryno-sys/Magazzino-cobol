# JANUS 0.2.0 — Piano di Implementazione Fase 2B (Prima Inferenza Neurale Locale)

- **Data:** 2026-12-24
- **Branch:** `feature/janus-0.2.0-mobile-neural-core` (da commit `4a0f938`)
- **Dispositivo target:** **Samsung Galaxy S25 Ultra** (Snapdragon 8 Elite `SM8750-AB`, 12 GB RAM, UFS 4.0, 5000 mAh, Android 15)
- **Obiettivo:** ottenere il primo APK installabile capace di scaricare/verificare/caricare un modello **GGUF** ed eseguire **inferenza reale in italiano completamente offline** sullo smartphone.
- **Stato:** Solo piano tecnico — **Fase 2B NON ancora avviata**.

> **Nota:** nessun hash SHA-256, link finale o testo di licenza viene inventato in questo documento. Andranno verificati direttamente sulla pagina ufficiale al momento dell'acquisizione del modello.

---

## 1. Confronto candidati iniziali (Snapdragon 8 Elite / 12 GB RAM)

| Criterio | `Qwen2.5-1.5B-Instruct Q4_K_M` | `Qwen2.5-3B-Instruct Q4_K_M` |
|---|---|---|
| Ruolo consigliato | **Smoke test iniziale (raccomandato per primo)** | **Confronto qualitativo successivo** |
| Dimensione file stimata | ~1.0–1.1 GB | ~1.9–2.1 GB |
| RAM stimata (`n_ctx=2048`) | ~1.5–1.8 GB | ~2.6–3.1 GB |
| Velocità attesa CPU Oryon | Alta (risposta rapida, ideale per debug loop) | Media-alta (più sensibile a throttling su turni lunghi) |
| Qualità italiano | Discreta (sintesi, comandi, test di funzionamento) | Buona (conversazione e ragionamento base) |
| Stabilità su 12 GB RAM | Ampio margine anche in multitasking | Buon margine in foreground; attenzione con app pesanti aperte |
| Licenza / SHA-256 | **Da verificare su fonte ufficiale prima del download** | **Da verificare su fonte ufficiale prima del download** |

**Strategia pragmatica:** partire con **`Qwen2.5-1.5B-Instruct Q4_K_M`** per validare l'intera catena end-to-end con basso rischio RAM/termico; passare subito dopo a **`Qwen2.5-3B-Instruct Q4_K_M`** per valutare il salto qualitativo in italiano.

---

## 2. Ordine di implementazione (8 step)

1. **Verifica runtime JNI sul dispositivo reale (`T1`–`T17`)**
   - Installare `JANUS-Android-0.2.0-phase1-jni-debug.apk` e `JANUS-Android-0.2.0-phase1-jni-androidTest.apk` sul Galaxy S25 Ultra.
   - Eseguire `LlamaCppRuntimeInstrumentation` e verificare assenza di crash/SIGILL in `logcat`.
   - *Dipendenza:* disponibilità del telefono via ADB (o installazione manuale della futura build con schermo diagnostico minimo).

2. **Implementazione `nativeGenerateStream` in `janus_llama_jni.cpp` + `LlamaCppEngine.kt`**
   - Aggiungere tokenizzazione (`llama_tokenize`), `llama_batch` (`n_batch = 128..256`), loop di decodifica con campionamento base (`temperature`, `top_p`, greedy se `temp == 0`), detokenizzazione (`llama_token_to_piece`) e callback streaming verso Kotlin.
   - Controllare `g_cancel_requested` tra ogni token generato e restituire metriche reali (`promptTokens`, `generatedTokens`, `ttftMs`, `tokensPerSec`).
   - Applicare il chat template letto dai metadati del modello GGUF (`llama_model_chat_template`).
   - *File interessati:* `app/src/main/cpp/janus_llama_jni.cpp`, `app/src/main/java/com/janus/neural/LlamaCppEngine.kt`.

3. **Integrazione caricamento GGUF e gestione ciclo di vita**
   - Verificare `loadModel()` / `unloadModel()` / `generateStream()` / `cancelCurrent()` con un file GGUF reale.
   - Garantire **un solo modello in RAM** alla volta e rilascio pulito in `onDestroy()` / errori.

4. **Completamento `LocalModelManager` (download HTTPS resumable + import locale SAF)**
   - Aggiungere `downloadModel(modelId, onProgress)` via `HttpURLConnection` HTTPS con header `Range` (ripresa su `.part`), timeout e verifica `SHA-256` obbligatoria prima della rename atomica.
   - Aggiungere supporto **import manuale** da file locale tramite `ACTION_OPEN_DOCUMENT` (utile per trasferire il GGUF anche offline).
   - Persistenza leggera dello stato del catalogo (senza alterare regole immutabili `J-GOV` o identità `J-IDN`).
   - *File interessati:* `app/src/main/java/com/janus/neural/LocalModelManager.kt`, `app/src/main/java/com/janus/neural/ModelRepository.kt`.

5. **Collegamento con `LocalNeuralModelAdapter` (senza toccare `J-COR` / `OllamaAdapter`)**
   - Passare `onToken` streaming attraverso `LocalNeuralModelAdapter` e verificare che `testConnection()` e `generate()` gestiscano correttamente gli stati `READY_UNLOADED`, `LOADED`, `ERROR_CORRUPTED`, `CANCELLED`.
   - *File interessati:* `app/src/main/java/com/janus/neural/LocalNeuralModelAdapter.kt`.

6. **Acquisizione del primo modello compatibile (dopo approvazione utente)**
   - Verificare **licenza ufficiale**, **provenienza** e **SHA-256 ufficiale** di `Qwen2.5-1.5B-Instruct Q4_K_M`.
   - Aggiornare `ModelRepository` con l'hash reale verificato.
   - Scaricare via HTTPS o importare sul dispositivo; confermare che la rimozione (`removeModel`) funzioni senza compromettere il DB o l'app.

7. **Test di inferenza in italiano completamente offline**
   - Attivare **modalità aereo** (Wi-Fi e dati mobili OFF).
   - Eseguire un set minimo di prompt in italiano (saluto, sintesi, domanda logica elementare, rispetto formato, cancellazione a metà risposta).
   - Ripetere poi il confronto con `Qwen2.5-3B-Instruct Q4_K_M`.

8. **Monitoraggio base RAM, temperatura, batteria e stabilità**
   - Durante sessioni di 5–15 minuti registrare: `availMem` residua, `PSS` processo, `PowerManager.getCurrentThermalStatus()`, `%` batteria iniziale/finale, `TTFT`, `tok/s` e `logcat`.
   - Documentare risultati reali in `JANUS_PHASE2B_REPORT.md` prima di procedere alla Fase 3 (integrazione UI/`J-COR`) e Fase 4 (`ResourceMonitor`/`InferenceScheduler`).

---

## 3. Dipendenze tecniche
- `llama.cpp` pinnato al commit `5f85959287ca8e7e9bdeff2b03508be33e384010` (`MIT`) già integrato.
- Android NDK `28.2.13676358` + CMake `3.22.1` già installati.
- **Zero** nuove librerie esterne richieste per `downloadModel` o streaming SHA-256 (standard JDK/Android).
- Prerequisito prima del primo test reale: **backup JSON completo** dell'eventuale installazione `0.1.1` esistente sul telefono + verifica `T1`–`T17`.

---

## 4. Test previsti
- **JVM:** estensione `LocalModelManagerTest` con server mock locale per download resumable `.part` + hash mismatch + cancellazione download; regressione dei `21/21` test esistenti.
- **Nativo/APK:** `gradle assembleDebug` con `libjanus_llama.so` aggiornata, verifica simboli JNI (`nativeGenerateStream` incluso), allineamento 16 KB (`zipalign -c -P 16`), firma `apksigner`.
- **Dispositivo reale (S25 Ultra, offline):** caricamento → generazione IT → stop/cancel → unload → rimozione file → riavvio app.

---

## 5. Rischi principali e mitigazioni

| Rischio | Impatto | Mitigazione |
|---|---|---|
| Cambiamenti API nella revisione pinnata `llama.cpp` (`llama_tokenize` / `llama_sampler` / `llama_batch`) | Medio | Verificare le firme esatte in `third_party/llama.cpp/include/llama.h` prima di scrivere `nativeGenerateStream`. |
| Crash UTF-8 troncato durante lo streaming token per token | Medio | Accumulare byte grezzi nel buffer C++/Kotlin e decodificare solo sequenze UTF-8 complete. |
| OOM o throttling durante i primi test | Medio | Partire sempre con `1.5B Q4_K_M`, `n_ctx = 2048`, `n_batch = 128`, `threads = 4`. |
| Download interrotto o file corrotto | Basso | File `.part` + header `Range` + verifica `SHA-256` obbligatoria prima della promozione atomica. |
| Impossibilità di debug diretto senza dispositivo collegato | Medio | Mantenere log JNI chiari (`JANUS_LLAMA_JNI`) e runner/report facili da condividere dallo smartphone. |

---

## 6. Punto di arresto
**Piano pronto.** Nessun codice della Fase 2B è stato scritto e nessun modello è stato scaricato. In attesa della tua autorizzazione esplicita per avviare l'implementazione della **Fase 2B**.
