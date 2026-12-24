# JANUS 0.1.1 — AUDIT DI CHIUSURA E VERIFICA CORREZIONI

- **Data:** 2026-12-24
- **Baseline di partenza:** `2fcf95d` (`0.1.0`) + rapporto `JANUS_AUDIT_0.1.0.md` (`2da272a`)
- **Commit di correzione su `main` (nessun push effettuato su GitHub):**
  - `3d6ed96` — `fix(security,j-mod): restrict cleartext HTTP to local hosts, redact errors, close sockets`
  - `3180a60` — `feat(storage): complete 11-table JSON backup export and atomic validated restore (DB v2)`
  - `4ab4ab3` — `fix(j-gov,j-evo,j-idn): sync approval decisions, enforce payload approval check, gate operational evo`
  - `d44b4be` — `feat(ui): add API 35 WindowInsets, state save/restore, backup restore, and wire core flows (0.1.1)`
- **APK generato:** `JANUS-Android-0.1.1-debug.apk` (`916 KB`)
- **SHA-256 APK:** `9314a1981ebfc9a4c13153cf59c06a3620850ac95ecb5df6f1e547286994846f`
- **Verifica firma (`apksigner`):** **`Verifies`** — APK Signature Scheme v2: `true`, RSA 2048-bit (`Android Debug`)
- **Application ID / firma invariati:** `com.janus.core.debug` (`versionCode = 2`, `versionName = "0.1.1"`)
- **Dispositivi/emulatori Android (`adb devices -l`):** **nessuno connesso**.

---

## 1. Stato delle correzioni richieste

| Voce | Classificazione | Evidenza / Note |
|---|---|---|
| `WindowInsets` ed edge-to-edge Android 15 / API 35 (`MainActivity.kt`) | **IMPLEMENTATO MA NON VERIFICATO** | Gestisce `systemBars()`, `displayCutout()` e `ime()` su API 30+ e fallback `systemWindowInset*` su API 26–29. Richiede verifica visiva su dispositivo Android 15+. |
| Conservazione schermata e filtri durante rotazione (`onSaveInstanceState`) | **IMPLEMENTATO MA NON VERIFICATO** | Salva/ripristina `currentScreen`, `genomeFilter`, `memoryFilter`, `memoryQuery`. Richiede test rotazione su Android reale. |
| Export JSON completo di tutte le 11 tabelle (`JanusDatabase.exportBackupJson`) | **IMPLEMENTATO MA NON VERIFICATO** | Esporta tutte le 11 tabelle previste escludendo API key/credenziali. Struttura schema verificata da `BackupCodec` in JUnit; esecuzione SQLite end-to-end da verificare su Android. |
| Validazione backup JSON (schema, 11 sezioni, rifiuto malformati e `apiKey`) (`BackupCodec`) | **IMPLEMENTATO E VERIFICATO** | Coperta da `backupCodec_validatesComplete11TableBackup` e `backupCodec_rejectsMalformedMissingSectionWrongSystemAndSecrets`. |
| Ripristino JSON atomico (`JanusDatabase.importBackupJson`) | **IMPLEMENTATO MA NON VERIFICATO** | Valida prima di aprire la transazione, usa `beginTransaction()` / `setTransactionSuccessful()`, preserva regole immutabili `J-GOV` e memorie `IDENTITY` bloccate, richiede conferma esplicita. Da verificare su SQLite Android reale. |
| Allineamento `J-EVO` ↔ `J-GOV` (approvazione/rifiuto sincronizzato + audit trail) | **IMPLEMENTATO MA NON VERIFICATO** | Colonne `approval_id`, `decided_at`, `decided_by` in DB v2; `decideApproval()` aggiorna entrambe le tabelle in una singola transazione SQLite. Da verificare su dispositivo reale. |
| Permesso `PERM_AUTO_OPERATIONAL_EVO` in `J-EVO` | **IMPLEMENTATO MA NON VERIFICATO** | `EvolutionEngine.propose()` blocca le proposte operative se il permesso `J-GOV` è disattivato e notifica in UI. |
| `IdentityManager`: richiesta e applicazione approvata (`J-IDN` ↔ `J-GOV`) | **IMPLEMENTATO MA NON VERIFICATO** | `payload_json` salvato in `governance_approvals`; `applyApprovedIdentityUpdate()` rifiuta se `status != APPROVED` o `changeType != STRUCTURAL_IDENTITY`. Collegato alla schermata `Governance`. |
| `ResearchEngine.updateResult()` collegato alla UI (`Ricerca`) | **IMPLEMENTATO MA NON VERIFICATO** | Dialogo `"Aggiorna Esito"` aggiunto su ogni scheda di ricerca. |
| `CognitiveCore.clearChat()` collegato alla UI (`Interazione`) | **IMPLEMENTATO MA NON VERIFICATO** | Pulsante `"Svuota"` con dialogo di conferma esplicita. |
| Conferma prima di `deleteModel()` (`Modelli`) | **IMPLEMENTATO MA NON VERIFICATO** | Dialogo di conferma aggiunto; segnala che anche le credenziali associate nel Vault vengono rimosse. |
| Campi `dataset` e `distillationStatus` nel dialogo Cognitive Genome | **IMPLEMENTATO MA NON VERIFICATO** | Entrambi i campi ora editabili in `showCapabilityDialog()`. |
| `network_security_config.xml` (rimosso `usesCleartextTraffic="true"` globale) | **IMPLEMENTATO MA NON VERIFICATO** | Consente HTTP solo verso `localhost`, `127.0.0.1`, `10.0.2.2`. Da verificare enforcement Android runtime su dispositivo. |
| `EndpointPolicy` (blocco HTTP remoto in codice) | **IMPLEMENTATO E VERIFICATO** | Verificato sia da `endpointPolicy_allowsLocalHttpAndRemoteHttps_blocksRemoteHttp` sia da `ModelGatewayHttpTest` su entrambi gli adattatori. |
| `OpenAiCompatibleAdapter` HTTP mock (200 OK, HTTP 401 redazione segreti, JSON malformato) | **IMPLEMENTATO E VERIFICATO** | Tutti i casi passati in `ModelGatewayHttpTest` contro server `ServerSocket` reale su `127.0.0.1`. |
| `OllamaAdapter` HTTP mock (200 OK, HTTP 500 redazione segreti, `/api/tags` modello presente/assente) | **IMPLEMENTATO E VERIFICATO** | Tutti i casi passati in `ModelGatewayHttpTest` contro server `ServerSocket` reale su `127.0.0.1`. |
| Chiusura connessioni HTTP (`conn.disconnect()` in `finally`) | **IMPLEMENTATO E VERIFICATO** | Presente in tutti i percorsi di `OpenAiCompatibleAdapter` e `OllamaAdapter`. |
| Redazione segreti (`Bearer`, `sk-`, `AIza`, `ghp_`, `x-api-key`, `api_key`, `token`, `secret`, `password`) | **IMPLEMENTATO E VERIFICATO** | Verificato in `JanusCoreUnitTest` e negli errori HTTP di `ModelGatewayHttpTest`. |
| Cifratura credenziali `AndroidKeyStore` (`AES-256-GCM`) | **IMPLEMENTATO MA NON VERIFICATO** | Richiede runtime Android reale. |
| Sincronizzazione distribuita multi-nodo (`J-NET`) | **NON IMPLEMENTATA** | Fuori ambito `0.1.1` (resta predisposta per fasi successive). |

---

## 2. Test automatici effettivamente eseguiti

Comando: `gradle testDebugUnitTest assembleDebug --no-daemon` — **`BUILD SUCCESSFUL`** (`13/13` test superati, `0` falliti, `0` errori).

- **`com.janus.JanusCoreUnitTest` (`7/7` — `0.066s`):**
  1. `secretRedaction_masksApiKeysBearerGhpAndHeaders`
  2. `endpointPolicy_allowsLocalHttpAndRemoteHttps_blocksRemoteHttp`
  3. `backupCodec_validatesComplete11TableBackup`
  4. `backupCodec_rejectsMalformedMissingSectionWrongSystemAndSecrets`
  5. `cognitiveGenome_hasAll10RequiredCategoriesAnd6Statuses`
  6. `memoryTypes_includeLockedIdentityAndOperationalTypes`
  7. `localDiagnosticAdapter_isTransparentWithoutFakeAi`
- **`com.janus.ModelGatewayHttpTest` (`6/6` — `0.072s`):**
  1. `openAiAdapter_parsesValidResponse`
  2. `openAiAdapter_redactsSecretsOnHttpError`
  3. `openAiAdapter_handlesMalformedJsonGracefully`
  4. `openAiAdapter_blocksRemoteCleartextHttp`
  5. `ollamaAdapter_parsesValidResponseAndRedactsErrors`
  6. `ollamaAdapter_testConnectionChecksModelPresenceAndBlocksRemoteHttp`

**Dipendenza aggiunta esclusivamente per i test JVM:** `testImplementation("org.json:json:20240303")` (non inclusa nell'APK finale).

---

## 3. Criticità residue note
1. `OpenAiCompatibleAdapter.testConnection()` invia ancora una richiesta `"ping"` a `generate()` (può consumare token minimi su API a pagamento).
2. Il backup/ripristino JSON usa attualmente gli appunti / testo incollato (manca ancora la selezione file tramite Storage Access Framework).
3. Gli host in LAN privata diversi da `localhost` / `127.0.0.1` / `10.0.2.2` (es. `192.168.x.x`) non sono abilitati in HTTP chiaro per sicurezza: se si usa Ollama su un altro dispositivo in LAN, serve HTTPS/tunnel o un'eccezione esplicita in `network_security_config.xml`.
4. Non sono ancora presenti test `androidTest` (instrumented) o Robolectric per eseguire transazioni SQLite reali nel CI.

---

## 4. Verifiche che richiedono un dispositivo Android reale
- Installazione/aggiornamento sopra `0.1.0` (verifica migrazione `DB_VERSION 1 → 2` senza perdita dati).
- Layout `WindowInsets` / *edge-to-edge* su Android 15 (API 35) e apertura tastiera nella schermata `Interazione`.
- Rotazione schermo su tutte le 8 schermate e persistenza filtri/tab.
- Verifica effettiva cifratura/decifratura `AndroidKeyStore`.
- Esportazione e ripristino completo JSON tramite UI su SQLite reale.
- Controllo `logcat` e assenza di crash durante l'uso continuativo.
- Collegamento reale verso un server Ollama o un'API OpenAI-compatibile HTTPS.
