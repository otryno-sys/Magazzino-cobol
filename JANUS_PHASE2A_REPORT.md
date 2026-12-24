# JANUS 0.2.0 — Report Fase 2a (`ModelRepository`, `LocalModelManager`, `LocalNeuralModelAdapter`)

- **Data:** 2026-12-24
- **Branch:** `feature/janus-0.2.0-mobile-neural-core` (`main` e `4b6b663` **invariati**)
- **Push GitHub:** **non effettuato**
- **Modelli GGUF scaricati/integrati:** **nessuno**
- **Moduli di produzione non toccati:** `J-GOV`, `J-IDN`, `J-MEM`, `J-CGF`, `J-COR`, `OllamaAdapter`, `MainActivity.kt`, `UiKit.kt`, `AndroidManifest.xml`.

---

## 1. Componenti implementati

1. **`app/src/main/java/com/janus/neural/ModelRepository.kt`**
   - Stati: `NOT_DOWNLOADED`, `DOWNLOADING`, `VERIFYING`, `READY_UNLOADED`, `LOADED`, `ERROR_CORRUPTED`, `REMOVED`.
   - Catalogo iniziale candidati (`Qwen2.5-1.5B-Instruct Q4_K_M` per smoke test e `Qwen2.5-3B-Instruct Q4_K_M` per confronto), entrambi esplicitamente `NOT_DOWNLOADED` con hash `PENDING_VERIFICATION` (**nessun hash inventato**).
   - Registrazione modelli custom con validazione estensione `.gguf` e tracciamento accettazione licenza.

2. **`app/src/main/java/com/janus/neural/LocalModelManager.kt`**
   - Storage privato `<modelsRootDir>/<modelId>/<fileName>`.
   - `preflightDownloadCheck()`: verifica accettazione licenza, URL **HTTPS** obbligatorio, SHA-256 ufficiale presente (rifiuta `PENDING_VERIFICATION`), estensione `.gguf` e spazio libero (`size * 1.35 + 1.5 GB`).
   - `computeSha256()`: calcolo streaming con `MessageDigest` (`SHA-256`, buffer 64 KB).
   - `verifyAndInstallStagedFile()`: promozione atomica `.part → .gguf` (con backup `.bak` temporaneo per update atomici) **solo** se SHA-256 corrisponde; eliminazione immediata del file `.part` corrotto in caso di mismatch.
   - `removeModel()`: chiama obbligatoriamente `engine.unloadModel()` se il modello è attivo prima di eliminare i file.

3. **`app/src/main/java/com/janus/neural/LocalNeuralModelAdapter.kt`**
   - Implementa `ModelAdapter` wrappando `NeuralCoreEngine` + `ModelRepository` per l'integrazione futura in `J-MOD` senza modificare `J-COR` né `OllamaAdapter`.

---

## 2. Test automatici (`gradle testDebugUnitTest --no-daemon`)

**Esito:** **`BUILD SUCCESSFUL in 28s`** — **`21/21` test superati**, `0` falliti, `0` errori.

- `JanusCoreUnitTest`: **`7/7`** (`0.090s`)
- `ModelGatewayHttpTest`: **`6/6`** (`0.064s`)
- `NeuralCoreContractTest`: **`4/4`** (`0.009s`)
- `LocalModelManagerTest`: **`4/4`** (`0.059s`):
  1. `candidateCatalog_startsNotDownloadedWithPendingHashes`
  2. `preflight_enforcesLicenseHttpsHashAndFreeSpace`
  3. `verifyAndInstall_promotesOnValidSha256_andDeletesOnMismatch`
  4. `localNeuralModelAdapter_reportsHonestStateErrors`

---

## 3. Stato e prossimo passo (non avviato)
- **Fase 2a completata.** L'inferenza neurale reale (`nativeGenerateStream`), il download HTTPS effettivo su dispositivo, l'inserimento degli hash SHA-256 ufficiali e il collaudo sul **Samsung Galaxy S25 Ultra** appartengono alla **Fase 2b**, in attesa di tua autorizzazione esplicita (e dei risultati `T1`–`T17` su telefono reale).
