# JANUS 0.2.0 — Stato Fase 2A (Chiusura Preliminare)

- **Data:** 2026-12-24
- **Branch:** `feature/janus-0.2.0-mobile-neural-core`
- **Commit di riferimento:** `4a0f938` (`main` e baseline `4b6b663` invariati)
- **Stato:** **COMPLETATA come prototipo preliminare** (pronta per la Fase 2B)

---

## 1. Funzionalità implementate e verificate su JVM (`21/21` test superati)
- **`ModelRepository.kt`:** catalogo metadati dei modelli candidati (`Qwen2.5-1.5B-Instruct Q4_K_M`, `Qwen2.5-3B-Instruct Q4_K_M`), macchina a stati (`NOT_DOWNLOADED` → `DOWNLOADING` → `VERIFYING` → `READY_UNLOADED` → `LOADED` / `ERROR_CORRUPTED` / `REMOVED`), registrazione modelli custom `.gguf`, tracciamento accettazione licenza.
- **`LocalModelManager.kt`:** storage privato `<modelsRootDir>/<modelId>/<fileName>`, `preflightDownloadCheck()` (licenza accettata, **HTTPS obbligatorio**, SHA-256 non `PENDING_VERIFICATION`, estensione `.gguf`, margine spazio `size * 1.35 + 1.5 GB`), calcolo streaming `SHA-256`, promozione atomica `.part → .gguf` (con backup `.bak` per update sicuri ed eliminazione file corrotto su mismatch), rimozione sicura con `unloadModel()` obbligatorio.
- **`LocalNeuralModelAdapter.kt`:** wrapper `ModelAdapter` agnostico sopra `NeuralCoreEngine` + `ModelRepository` (non tocca `J-COR` né `OllamaAdapter`).
- **`LocalModelManagerTest.kt`:** 4 test unitari verdi; `17` test precedenti tutti verdi (`21/21` totali).

## 2. Funzionalità ancora incomplete (previste in Fase 2B+)
- **Download HTTP/HTTPS effettivo e resumable (`Range`):** solo validazione/preflight e promozione atomica implementati; il downloader di rete su `.part` sarà aggiunto in Fase 2B.
- **Hash SHA-256 ufficiali e verifica licenza finale:** i candidati sono marcati `PENDING_VERIFICATION` (nessun hash inventato).
- **Persistenza su SQLite del catalogo `ModelRepository`:** attualmente in memoria RAM.
- **Generazione token nativa (`nativeGenerateStream`):** non ancora implementata in `janus_llama_jni.cpp`.
- **Collegamento UI (`Modelli` / `Interazione`) e `J-MOD`:** rinviato a Fase 2B/3 (nessuna modifica a UI o moduli core finora).
- **Collaudo runtime Android ARM64 (`T1`–`T17`):** APK e `androidTest` già compilati, in attesa di esecuzione su **Samsung Galaxy S25 Ultra**.
- **Monitoraggio termico/batteria/RAM dinamico:** previsto in Fase 4 (`ResourceMonitor` + `InferenceScheduler`).
