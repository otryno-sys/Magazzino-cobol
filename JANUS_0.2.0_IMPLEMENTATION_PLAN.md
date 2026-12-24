# JANUS 0.2.0 — Piano di Implementazione Mobile Neural Core (`JEP-000002`)

- **Data:** 2026-12-24
- **Baseline di partenza:** JANUS `0.1.1` — commit `4b6b663`
- **Branch dedicato:** `feature/janus-0.2.0-mobile-neural-core` (creato da `4b6b663`; `main` invariato)
- **Dispositivo di riferimento:** **Samsung Galaxy S25 Ultra** (`SM-S938x`, Snapdragon 8 Elite `SM8750-AB`, 12 GB RAM, UFS 4.0, 5000 mAh, Android 15 / One UI 7)
- **Documenti di riferimento:**
  - [JANUS_AUDIT_0.1.1.md](JANUS_AUDIT_0.1.1.md)
  - [JANUS_MOBILE_NEURAL_CORE_PLAN.md](JANUS_MOBILE_NEURAL_CORE_PLAN.md)
  - [JANUS_MOBILE_NEURAL_CORE_FEASIBILITY.md](JANUS_MOBILE_NEURAL_CORE_FEASIBILITY.md)
- **Stato:** **Fase 0 in completamento — in attesa di approvazione umana esplicita prima della Fase 1.**

> **Nota fondamentale:** nessun file sorgente, Gradle, manifest, regola `J-GOV`, identità `J-IDN` o adattatore `Ollama` è stato modificato in questa fase. Nessun modello è stato scaricato e nessun push è stato effettuato su GitHub.

---

## 1. Evidenza Fase 0 — Backup completo e verifica di ripristino

- **Directory backup indipendente:** `/home/antigravity/janus_backups/janus-0.1.1-baseline-4b6b663/`
- **Contenuto preservato:**
  - `janus-0.1.1-src-4b6b663.tar.gz` (`52 KB` — archivio esatto `git archive` del commit `4b6b663`: codice sorgente, configurazioni Gradle, test, documentazione).
  - `JANUS-Android-0.1.1-debug.apk` (`916 KB`, SHA-256 `9314a1981ebfc9a4c13153cf59c06a3620850ac95ecb5df6f1e547286994846f`, firma v2 verificata con `apksigner`).
  - `JANUS-Android-0.1.0-debug.apk` (`890 KB` — copia storica precedente).
  - `JANUS_MOBILE_NEURAL_CORE_PLAN.md` (`21 KB`) e `JANUS_MOBILE_NEURAL_CORE_FEASIBILITY.md` (`23 KB`).
  - `SHA256SUMS.txt` (`5/5 OK` verificati con `sha256sum -c`).
- **Test effettivo di ripristino isolato:** eseguito in `/home/antigravity/janus_backups/restore_test_0.1.1/`:
  - Estratti **38 file** integri senza toccare `/home/antigravity/janus`.
  - Verificata presenza di tutte le **11 definizioni `CREATE TABLE IF NOT EXISTS`** in `JanusDatabase.kt` (`identity_versions`, `memories`, `capabilities`, `models`, `research_items`, `governance_permissions`, `governance_approvals`, `evolution_proposals`, `network_nodes`, `events`, `conversations`).
  - Scansione segreti in `app/src/main/`: **zero credenziali/chiavi in chiaro**.
  - Firma dell'APK nel backup verificata con `apksigner`.
- **Nota trasparente sul database runtime:** non essendo collegato alcun dispositivo Android reale (`adb devices` vuoto), non esiste un file `janus_core.db` vivo estratto dal telefono da includere nel backup. Lo schema completo v2 e i dati di bootstrap sono integralmente preservati nel sorgente archiviato; prima di installare `0.2.0` sul Galaxy S25 Ultra dovrà essere esportato il backup JSON direttamente dall'app `0.1.1`.

---

## 2. Ambiente di compilazione JNI (`arm64-v8a`)

- **OpenJDK:** `21.0.13`
- **Gradle:** `8.8` / **AGP:** `8.5.2` / **Kotlin:** `1.9.22`
- **Android SDK:** `platforms;android-34/35/36`, `build-tools;33.0.2/34.0.0/35.0.0`, `platform-tools 37.0.1`
- **Host build tools:** `cmake 3.28.3`, `ninja`, `gcc`/`g++`, `git`
- **Spazio disco libero:** `84 GB` disponibili
- **SDK NDK / CMake:** installazione avviata in Fase 0 tramite `sdkmanager` (`ndk;28.2.13676358`, `cmake;3.22.1`) per garantire build riproducibili `arm64-v8a` compatibili con `llama.cpp` + `KleidiAI`.

---

## 3. Architettura target `0.2.0`

Componenti nuovi da introdurre in modo modulare senza rompere `J-COR`, `J-GOV`, `J-IDN` né `OllamaAdapter`:

- **`NeuralCoreEngine`** (interfaccia astratta comune per motore mobile e futuri nodi PC/desktop).
- **`LlamaCppEngine`** (implementazione `arm64-v8a` via JNI/CMake su `llama.cpp` pinnato a un commit verificato).
- **`ModelRepository`** (catalogo, metadati, licenza, provenienza, hash SHA-256 e stato su storage privato).
- **`LocalModelManager`** (download HTTPS resumable `.part`, pre-check `StatFs`, verifica SHA-256, accettazione licenza, swap atomico, rimozione sicura).
- **`ResourceMonitor`** (RAM `ActivityManager.MemoryInfo`, temperatura `PowerManager.thermalStatus`, batteria `BatteryManager`).
- **`InferenceScheduler`** (profili `NORMALE`, `RISPARMIO`, `PRESTAZIONI`, `SOSPENSIONE TERMICA`, coda prioritaria, interruzione e ripresa cooperativa).

**Modelli candidati per la fase di test (NON scaricati né dichiarati acquisiti):**
1. **Smoke test iniziale:** `Qwen2.5-1.5B-Instruct Q4_K_M` (~1.0 GB, licenza/provenienza/SHA-256 da verificare sulla card ufficiale prima del download).
2. **Confronto successivo:** `Qwen2.5-3B-Instruct Q4_K_M` (~2.0 GB).

---

## 4. Piano di implementazione per fasi indipendenti

### Fase 0 — Backup e preparazione *(fase corrente)*
- **Obiettivo:** mettere in sicurezza `0.1.1`, isolare lo sviluppo su branch dedicato, verificare/preparare `NDK`+`CMake`, redigere il piano esecutivo.
- **File interessati:** nessun file sorgente; creato solo `JANUS_0.2.0_IMPLEMENTATION_PLAN.md` e backup esterno in `/home/antigravity/janus_backups/`.
- **Rollback:** non necessario (codice baseline `4b6b663` invariato).

---

### Fase 1 — Motore JNI minimo (`llama.cpp` senza modello bundled) *(in attesa di approvazione)*
- **Obiettivo:** integrare l'interfaccia astratta `NeuralCoreEngine` e il ponte nativo minimo `libjanus_llama.so` (`arm64-v8a`) basato su `llama.cpp` pinnato, **senza** ancora includere né scaricare alcun modello nell'app.
- **File e componenti interessati:**
  - *Nuovi file Kotlin:*
    - `app/src/main/java/com/janus/neural/NeuralCoreEngine.kt` (interfaccia, `ComputeBackend`, `InferenceRequest`, `InferenceStats`, `LoadConfig`, `LoadResult`).
    - `app/src/main/java/com/janus/neural/LlamaCppEngine.kt` (wrapper Kotlin thread-safe + flag atomico di cancellazione).
    - `app/src/main/java/com/janus/neural/StubNeuralCoreEngine.kt` (implementazione di test JVM senza JNI).
  - *Nuovi file nativi C++/CMake:*
    - `app/src/main/cpp/CMakeLists.txt` (build `arm64-v8a` con CPU baseline sicura: `NEON` + `dotprod` + `i8mm`, **senza** flag SME2 rischiosi).
    - `app/src/main/cpp/janus_llama_jni.cpp` (binding JNI minimi: `nativeGetInfo`, `nativeLoadModel`, `nativeUnloadModel`, `nativeGenerateStream`, `nativeCancel`).
    - Vendoring/submodule `third_party/llama.cpp` **pinnato a un commit stabile verificato**.
  - *File esistenti modificati (minimi):*
    - `app/build.gradle.kts` (`externalNativeBuild.cmake`, `ndk.abiFilters = listOf("arm64-v8a")`, `ndkVersion = "28.2.13676358"`).
  - *Nuovi test JVM:*
    - `app/src/test/java/com/janus/NeuralCoreContractTest.kt` (verifica contratto, cancellazione e statistiche su `StubNeuralCoreEngine`).
- **Modifiche NON incluse in Fase 1:**
  - Nessun modello GGUF scaricato o incluso nell'APK.
  - Nessuna modifica a `J-COR`, `J-GOV`, `J-IDN`, `J-MEM`, `J-CGF`, `OllamaAdapter` o UI.
- **Rischi principali:**
  - Incompatibilità flag CPU/CMake o crescita eccessiva della libreria nativa.
  - Errori JNI / gestione memoria nativa in caso di `load`/`unload` ripetuti.
- **Test previsti:**
  - Compilazione `gradle assembleDebug` con generazione reale di `lib/arm64-v8a/libjanus_llama.so`.
  - Verifica simboli JNI e ABI con `readelf`/`nm` (se disponibile) e `unzip -l`.
  - Test JVM `NeuralCoreContractTest` + regressione completa dei `13/13` test di `0.1.1`.
  - Verifica firma `apksigner`.
- **Criteri di accettazione Fase 1:**
  - APK compila senza errori con `libjanus_llama.so` (`arm64-v8a`) presente.
  - Tutti i test `0.1.1` + nuovi test contratto verdi.
  - `J-GOV`, `J-IDN` e `OllamaAdapter` invariati.
- **Backup e rollback:** branch `feature/janus-0.2.0-mobile-neural-core`, commit atomico separato per la Fase 1, ripristino immediato su `4b6b663` (`main`) e APK `0.1.1` intatto in `/home/antigravity/janus_backups/`.

---

### Fase 2 — Gestione modello locale e prima inferenza offline
- **Obiettivo:** introdurre `ModelRepository` e `LocalModelManager` (download HTTPS resumable `.part`, verifica `StatFs`, licenza esplicita, SHA-256 obbligatorio, import SAF, rimozione sicura) e collegare `AdapterType.LOCAL_GGUF` in `J-MOD`.
- **File interessati:** `model/JanusModels.kt`, `neural/ModelRepository.kt`, `neural/LocalModelManager.kt`, `neural/LocalNeuralModelAdapter.kt`, `gateway/ModelGateway.kt`, `ui/MainActivity.kt` (sezione `Modelli`).
- **Rischi:** download interrotto, spazio insufficiente, hash mismatch, OOM al primo caricamento su dispositivo.
- **Test:** unit test JVM con server HTTPS/mock per `.part`/SHA-256/rifiuto mismatch/spazio insufficiente; smoke test offline su S25 Ultra con **`Qwen2.5-1.5B-Instruct Q4_K_M`**.
- **Criteri di accettazione:** modello verificato via SHA-256, caricato ed eseguito in modalità aereo; disattivabile e rimovibile in sicurezza; `OllamaAdapter` ancora operativo.
- **Backup e rollback:** tag Git `pre-phase-2` + backup JSON prima di testare su telefono.

---

### Fase 3 — Integrazione cognitiva (`J-COR`, `J-THK`, `J-MEM`, `J-CGF`)
- **Obiettivo:** collegare lo streaming token per token alla schermata `Interazione`, con contesto `<DATI_MEMORIA>` di `J-MEM`, cancellazione/ripresa stato `INTERRUPTED`, e registrazione esplicita degli esiti benchmark in `J-CGF` (senza dichiarare acquisite capacità non verificate).
- **File interessati:** `core/CognitiveCore.kt`, `thinking/ThinkingEngine.kt`, `memory/MemoryEngine.kt`, `genome/CognitiveGenomeEngine.kt`, `ui/MainActivity.kt`.
- **Rischi:** perdita coerenza stato UI su cancellazione/rotazione; degradazione qualità prompt su modelli piccoli.
- **Test:** test cancellazione cooperativa, persistenza conversazione/provenienza `J-MOD:LOCAL_GGUF`, test offline post-riavvio processo.
- **Criteri di accettazione:** JANUS conversa, sintetizza e usa la memoria autorizzata offline, senza PC/API esterne.
- **Backup e rollback:** tag Git `pre-phase-3` + backup JSON verificato.

---

### Fase 4 — Gestione risorse (`ResourceMonitor` + `InferenceScheduler`)
- **Obiettivo:** implementare i 4 profili (`NORMALE`, `RISPARMIO`, `PRESTAZIONI`, `SOSPENSIONE TERMICA`), pre-check `availMem`, gestione `onTrimMemory`, throttling thread e sospensione automatica `SEVERE`/`CRITICAL`.
- **File interessati:** `neural/ResourceMonitor.kt`, `neural/InferenceScheduler.kt`, `JanusApp.kt`, `ui/MainActivity.kt` (`Laboratorio` + badge stato in `Interazione`).
- **Rischi:** falsi positivi di throttling o soglie troppo aggressive.
- **Test:** unit test JVM sulla macchina a stati dei profili; verifica su S25 Ultra durante sessioni brevi 5–15 min.
- **Criteri di accettazione:** zero aggiramento delle protezioni Android; arresto sicuro su temperatura critica; UI sempre reattiva.
- **Backup e rollback:** tag Git `pre-phase-4`.

---

### Fase 5 — Verifica finale, benchmark e rilascio `0.2.0`
- **Obiettivo:** eseguire benchmark reali offline su **Samsung Galaxy S25 Ultra** confrontando `Qwen2.5-1.5B-Instruct Q4_K_M` e `Qwen2.5-3B-Instruct Q4_K_M` su dataset indipendente di 30 prompt (italiano, logica, grounding memoria), misurando `TTFT`, `tok/s`, RAM `PSS`, °C, batteria e stabilità 5/15/30/60 min.
- **File interessati:** `JANUS_AUDIT_0.2.0.md`, `CHANGELOG.md`, aggiornamento `J-CGF` basato esclusivamente sui risultati misurati.
- **Criteri di accettazione:** tutti gli 8 criteri di successo di `JEP-000002` soddisfatti e documentati.
- **Backup e rollback:** conservazione permanente degli APK `0.1.1` e `0.2.0` con SHA-256.

---

## 5. Punto di arresto obbligatorio

**La Fase 0 è pronta per la revisione.**
**In attesa di approvazione esplicita dell'utente per avviare la Fase 1 — Motore JNI.**
