# JANUS 0.1.0 — AUDIT TECNICO E COLLAUDO REALE

- **Data audit:** 2026-12-24
- **Baseline verificata:** commit `2fcf95d` (branch `main`, repository `/home/antigravity/janus`, working tree pulito)
- **APK verificato:** `JANUS-Android-0.1.0-debug.apk` (`911.140` byte / `890 KB`)
- **SHA-256 APK:** `f394b961bde1f8c186bba47493b6014c0ada770b2d212c0c928b077ae16281b9`
- **Modifiche al codice sorgente durante l'audit:** **nessuna** (audit di sola lettura su `2fcf95d` per preservare integralmente la baseline).
- **Dispositivi/emulatori Android (`adb devices -l`):** **nessuno connesso**.

> **Nota di trasparenza:** dove un comportamento dipende dal runtime Android reale (SQLite su dispositivo, `AndroidKeyStore`, UI su schermo, `logcat`, traffico HTTP verso server esterni/Ollama), **non** è stato marcato come `IMPLEMENTATA E VERIFICATA`.

---

## 1. Riepilogo esecutivo

**JANUS 0.1.0** è un prototipo Android reale, compilabile, firmato (`apksigner` v2 `true`) e architettonicamente pulito, con separazione modulare chiara tra gli 11 sottosistemi e assenza di AI simulata. Tuttavia, **l'audit statico ha individuato lacune reali e difetti importanti** che vanno corretti prima della `0.2.0`:

### Criticità prioritarie emerse
1. **[ALTA — Compatibilità Android 15 / API 35]** `targetSdk = 35` attiva il layout *edge-to-edge* di default, ma `MainActivity.kt` non applica `WindowInsets` né `fitsSystemWindows`: su Android 15+ l'header può sovrapporsi alla status bar e la barra chat alla navigation bar.
2. **[ALTA — Backup e Ripristino]** L'esportazione JSON (`exportBackupJson`) copre solo 4 tabelle (mancano `models`, `governance_permissions`, `governance_approvals`, `evolution_proposals`, `network_nodes`, `events`, `conversations`) e **il ripristino/importazione JSON non è implementato**.
3. **[MEDIA — Disallineamento J-EVO ↔ J-GOV]** Quando l'utente approva/rifiuta una richiesta strutturale in `Governance`, lo stato corrispondente in `evolution_proposals` rimane bloccato su `AWAITING_APPROVAL` (manca una chiave esterna `approval_id` o callback di sincronizzazione).
4. **[MEDIA — Metodi core non collegati alla UI]**
   - `IdentityManager.requestIdentityChange()` e `applyApprovedIdentityUpdate()` non sono collegati alla UI (e `requestIdentityChange` non salva i nuovi principi proposti).
   - `ResearchEngine.updateResult()` non è collegato alla UI (si possono creare ricerche, ma non aggiornarne esiti/risultati da app).
   - `CognitiveCore.clearChat()` non è esposto in `Interazione`.
5. **[MEDIA — Sicurezza `J-IDN` / `J-MOD`]**
   - `IdentityManager.applyApprovedIdentityUpdate()` non verifica la presenza di un record `APPROVED` in `governance_approvals`.
   - `AndroidManifest.xml` abilita `usesCleartextTraffic="true"` globalmente (utile per `127.0.0.1` Ollama, rischioso se l'utente inserisce per errore `http://` per un'API remota).
   - `OllamaAdapter.generate()` non applica `CredentialVault.redactSecrets()` al messaggio d'errore e nessuno dei due adattatori HTTP chiama `conn.disconnect()` in un blocco `finally`.
6. **[BASSA — UX/Robustezza UI]**
   - Nessun `onSaveInstanceState` in `MainActivity.kt` (la rotazione schermo riporta alla `Dashboard`).
   - Nessun dialogo di conferma per `Rimuovi` modello in `Modelli`.
   - `showCapabilityDialog()` non espone i campi `dataset` e `distillationStatus` per la modifica diretta.
   - `PERM_AUTO_OPERATIONAL_EVO` definito in `J-GOV` ma non verificato da `EvolutionEngine.propose()`.

---

## 2. Audit dettagliato degli 11 moduli core

| Modulo | File | Classificazione | Evidenza e note tecniche |
|---|---|---|---|
| **J-COR** (Cognitive Core) | `core/CognitiveCore.kt` | **PARZIALMENTE IMPLEMENTATA** | Collega tutti gli 11 moduli, genera `SystemSnapshot` e gestisce `interact()`. `clearChat()` esiste ma non è collegato alla UI. Nessun test su runtime Android. |
| **J-IDN** (Identity Manager) | `identity/IdentityManager.kt` | **PARZIALMENTE IMPLEMENTATA** | Lettura/seed identità v1 funzionante nel codice. `requestIdentityChange()` ignora i parametri `newPrinciples`/`newPolicy` (warning compilatore Kotlin) e non è collegato alla UI. `applyApprovedIdentityUpdate()` non verifica l'approvazione in `J-GOV`. |
| **J-MOD** (Model Gateway) | `gateway/ModelGateway.kt` | **PARZIALMENTE IMPLEMENTATA** | `LocalDiagnosticAdapter` **IMPLEMENTATA E VERIFICATA** (test JUnit passato). `OllamaAdapter` e `OpenAiCompatibleAdapter` sono **IMPLEMENTATA MA NON VERIFICATA** contro server reali; mancano `conn.disconnect()`, validazione input endpoint/modelId e redazione errori in `OllamaAdapter`. |
| **J-THK** (Thinking Engine) | `thinking/ThinkingEngine.kt` | **IMPLEMENTATA MA NON VERIFICATA** | Costruisce il prompt separando `<DATI_MEMORIA>` dalle istruzioni e recupera contesto da `J-MEM`. Non implementa ancora catene di verifica/confronto multi-risposta. |
| **J-MEM** (Memory Engine) | `memory/MemoryEngine.kt` | **PARZIALMENTE IMPLEMENTATA** | 6 tipi di memoria verificati da test JUnit; `IDENTITY` protetta da `locked = 1` in SQL; redazione segreti presente. Export JSON parziale negli appunti; **import/ripristino NON IMPLEMENTATO**. |
| **J-CGF** (Cognitive Genome) | `genome/CognitiveGenomeEngine.kt` | **IMPLEMENTATA MA NON VERIFICATA** | 10 categorie e 6 stati verificati da test JUnit; CRUD SQLite con ID stabili e versione. Campi `dataset` e `distillationStatus` non modificabili dal dialogo UI. |
| **J-RSH** (Research Engine) | `research/ResearchEngine.kt` | **PARZIALMENTE IMPLEMENTATA** | Inserimento e lettura ricerche implementati; permesso `PERM_AUTO_RESEARCH` verificato su `origin = "AUTO"`. `updateResult()` non collegato alla UI. |
| **J-GOV** (Governance) | `governance/GovernanceEngine.kt` | **PARZIALMENTE IMPLEMENTATA** | Blocco regole immutabili presente sia in Kotlin sia nella clausola SQL `WHERE immutable = 0`. `PERM_AUTO_OPERATIONAL_EVO` definito ma mai controllato. Mancano test instrumented/SQLite reali. |
| **J-EVO** (Evolution Engine) | `evolution/EvolutionEngine.kt` | **PARZIALMENTE IMPLEMENTATA** | Inoltra correttamente le proposte `STRUCTURAL` a `J-GOV`, ma non aggiorna lo stato della proposta dopo la decisione umana e non implementa ancora rollback o esecuzione automatica delle modifiche operative. |
| **J-NET** (Network Manager) | `network/NetworkManager.kt` | **SOLTANTO PREDISPOSTA** | Registra solo il nodo primario locale Android (`node_primary_android`). Nessun protocollo di discovery, sincronizzazione o collaborazione multi-nodo. |
| **J-OBS** (Observability) | `observability/ObservabilityEngine.kt` | **IMPLEMENTATA MA NON VERIFICATA** | Redazione segreti (`CredentialVault.redactSecrets`) verificata da test JUnit. Persistenza log in SQLite implementata ma non verificata su dispositivo reale. |

---

## 3. Audit dell'interfaccia Android (8 schermate)

| Schermata | Classificazione | Verifica statica e criticità |
|---|---|---|
| **A. Dashboard** | **IMPLEMENTATA MA NON VERIFICATA** | Mostra identità, versione, stato, metriche 2×2, accesso rapido e ultimi 8 log `J-OBS`. Lo stato `CONNESSO` dei modelli può restare stantio fino al successivo test manuale. |
| **B. Interazione** | **IMPLEMENTATA MA NON VERIFICATA** | Banner motore attivo, invio su thread in background (`ExecutorService`), stato vuoto gestito. Manca pulsante per `clearChat()`. |
| **C. Cognitive Genome** | **PARZIALMENTE IMPLEMENTATA** | Filtri per le 10 categorie, schede complete, creazione e modifica funzionanti nel codice. Mancano campi editabili per `dataset` e `distillationStatus` nel dialogo. |
| **D. Modelli** | **PARZIALMENTE IMPLEMENTATA** | Elenco, aggiunta Ollama/OpenAI-compat, selezione attivo, test connessione e rimozione. Mancano: conferma prima di `Rimuovi`, validazione di `endpoint`/`modelId` non vuoti. |
| **E. Memoria** | **PARZIALMENTE IMPLEMENTATA** | Ricerca, filtri per tipo, distinzione `IDENTITY` bloccata, aggiunta, eliminazione con conferma, copia backup JSON. Manca import/ripristino JSON e salvataggio su file SAF. |
| **F. Ricerca** | **PARZIALMENTE IMPLEMENTATA** | Visualizzazione e creazione ricerche implementate. Manca UI per aggiornare stato/esperimento/risultato (`updateResult`). |
| **G. Laboratorio** | **IMPLEMENTATA MA NON VERIFICATA** | Legge telemetria reale (`ActivityManager.MemoryInfo`, `StatFs`, `Build`, `Runtime.availableProcessors()`), nodi `J-NET` e proposte `J-EVO`. |
| **H. Governance** | **IMPLEMENTATA MA NON VERIFICATA** | Mostra identità corrente, coda approvazioni (`Approva`/`Rifiuta`), permessi con regole immutabili disabilitate e ultimi 25 log `J-OBS`. Non espone UI per richiedere modifica identità. |

**Compatibilità schermi moderni:**
- `MainActivity.kt` **non** gestisce `WindowInsets` (`edge-to-edge` obbligatorio con `targetSdk 35` su Android 15+). Classificazione: **NON IMPLEMENTATA** (da correggere in `0.1.1` / `0.2.0`).
- Rotazione schermo / ripristino stato tab (`onSaveInstanceState`): **NON IMPLEMENTATA**.

---

## 4. Audit del Model Gateway (`J-MOD`)

| Funzione | Classificazione | Dettagli |
|---|---|---|
| Interfaccia `ModelAdapter` agnostica | **IMPLEMENTATA E VERIFICATA** | Compilata e verificata con `LocalDiagnosticAdapter` in JUnit. |
| `LocalDiagnosticAdapter` | **IMPLEMENTATA E VERIFICATA** | Test unitario `localDiagnosticAdapter_isTransparentWithoutFakeAi` superato (`0.010s`). Non simula AI. |
| `OpenAiCompatibleAdapter` | **IMPLEMENTATA MA NON VERIFICATA** | Gestisce `normalizeChatUrl`, header `Bearer`, codici HTTP ≠ 2xx e redazione errori. Mai testata contro un endpoint HTTP reale/mock in runtime. Manca `conn.disconnect()`. |
| `OpenAiCompatibleAdapter.testConnection()` | **PARZIALMENTE IMPLEMENTATA** | Invia un prompt `"ping"` a `generate()` (consuma token e potrebbe fallire su provider con policy/limiti). |
| `OllamaAdapter` | **IMPLEMENTATA MA NON VERIFICATA** | Invia POST a `/api/chat` con `stream: false`. Mai testata contro un server Ollama reale. Manca `conn.disconnect()` e `redactSecrets()` sugli errori. |
| `OllamaAdapter.testConnection()` | **PARZIALMENTE IMPLEMENTATA** | Verifica solo HTTP 2xx su `/api/tags`, senza controllare che `model.modelId` sia realmente scaricato sul server. |
| Gestione timeout | **IMPLEMENTATA MA NON VERIFICATA** | `connectTimeout` 5–10s, `readTimeout` 5–30s impostati. Non testati con server lento. |
| Gestione JSON malformato | **IMPLEMENTATA MA NON VERIFICATA** | Catturato da `catch (e: Exception)` e restituito come `ModelResponse(ok = false, ...)`. Non coperto da test automatici. |
| Cifratura `CredentialVault` | **IMPLEMENTATA MA NON VERIFICATA** | Usa `AndroidKeyStore` (`AES/GCM/NoPadding`, 256 bit). Non verificabile su JVM pura; richiede dispositivo/emulatore Android. |
| Redazione segreti (`redactSecrets`) | **IMPLEMENTATA E VERIFICATA** | Test JUnit `secretRedaction_masksApiKeysAndBearerTokens` superato (`0.017s`). Da estendere per altri formati (`ghp_`, `x-api-key`, ecc.). |
| `usesCleartextTraffic="true"` | **PARZIALMENTE IMPLEMENTATA** | Permette HTTP non cifrato ovunque; consigliata una `network_security_config.xml` limitata a `localhost`/`127.0.0.1`/LAN privata. |

---

## 5. Stato dei test eseguiti vs non eseguibili

### Test effettivamente eseguiti
1. **Compilazione Kotlin + Android (`gradle assembleDebug --no-daemon`)**: **SUPERATO** (`BUILD SUCCESSFUL`).
   - Unico warning compilatore rilevato: parametri inutilizzati `newPrinciples` e `newPolicy` in `IdentityManager.kt:19`.
2. **Test unitari JVM (`gradle testDebugUnitTest --no-daemon`)**: **SUPERATO** — `4/4` passati (`0.051s`, `0` falliti, `0` errori):
   - `secretRedaction_masksApiKeysAndBearerTokens` (`0.017s`)
   - `cognitiveGenome_hasAll10RequiredCategoriesAnd6Statuses` (`0.019s`)
   - `localDiagnosticAdapter_isTransparentWithoutFakeAi` (`0.010s`)
   - `memoryTypes_includeLockedIdentityAndOperationalTypes` (`0.004s`)
3. **Integrità e firma APK (`apksigner verify --verbose --print-certs`)**: **SUPERATO** — APK Signature Scheme v2: `true`, RSA 2048-bit (`Android Debug`).
4. **Struttura pacchetto (`unzip -l`)**: **SUPERATO** — `classes.dex`..`classes11.dex`, `AndroidManifest.xml`, `ic_janus_logo.xml`, `resources.arsc` presenti (22 file totali).

### Test NON eseguiti (mancanza dispositivo / emulatore Android)
- Installazione reale via `adb install` (`adb devices -l` vuoto).
- Avvio app, smoke test navigazione delle 8 schermate e verifica `logcat`.
- Verifica effettiva persistenza SQLite dopo chiusura/riavvio processo.
- Verifica effettiva cifratura/decifratura `AndroidKeyStore`.
- Test end-to-end verso `Ollama` reale e API OpenAI-compatibile reale.
- Verifica layout *edge-to-edge* su Android 15 (API 35).

---

## 6. Raccomandazioni mirate per `JANUS 0.1.1` (correzioni prima di nuove feature)
1. Applicare `WindowInsets` (`systemBars` + `ime`) in `MainActivity.kt` e salvare `currentScreen` in `onSaveInstanceState`.
2. Implementare **import/ripristino JSON completo** in `JanusDatabase` coprendo tutte le tabelle (escluse le credenziali).
3. Collegare `ResearchEngine.updateResult()`, `CognitiveCore.clearChat()` e un dialogo di conferma per `deleteModel()`.
4. Sincronizzare la decisione di `J-GOV` sullo stato di `evolution_proposals` (`approval_id` FK).
5. Completare `IdentityManager` (salvare i campi proposti e verificare `APPROVED` prima di applicare la nuova versione).
6. Sostituire `usesCleartextTraffic="true"` globale con `network_security_config.xml` ristretta agli host locali, aggiungere `conn.disconnect()` e `redactSecrets()` in `OllamaAdapter`.
7. Aggiungere test automatici HTTP con server mock locale e test instrumented Android appena disponibile un dispositivo/emulatore.
