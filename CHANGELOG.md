# CHANGELOG — JANUS

## [0.1.1] - 2026-12-24
### Corretto e consolidato (audit `JANUS_AUDIT_0.1.0.md`)
- `WindowInsets` (`systemBars`, `displayCutout`, `ime`) per Android 15 / API 35 e `onSaveInstanceState` per tab/filtri in `MainActivity.kt`.
- Backup JSON completo delle **11 tabelle** (`exportBackupJson`) e ripristino atomico validato (`BackupCodec` + `importBackupJson`), escludendo credenziali e preservando regole immutabili `J-GOV` e memorie `IDENTITY`.
- Migrazione DB v2 non distruttiva con `approval_id`, `payload_json`, `decided_at`, `decided_by`.
- Allineamento atomico tra decisioni `J-GOV` e proposte `J-EVO`; controllo `PERM_AUTO_OPERATIONAL_EVO`; verifica stretta `APPROVED` in `IdentityManager.applyApprovedIdentityUpdate()`.
- Collegati in UI: `clearChat()` (con conferma), `ResearchEngine.updateResult()`, `IdentityManager` richiesta/applicazione identità, conferma prima di `deleteModel()`, campi `dataset` e `distillationStatus` nel dialogo Cognitive Genome.
- Rimossa `usesCleartextTraffic="true"` globale: introdotti `network_security_config.xml` (solo host locali) e `EndpointPolicy`, `conn.disconnect()` in `finally` e redazione segreti in `OllamaAdapter` e `CredentialVault`.
- Test automatici estesi (`13/13` passati, incluso server mock HTTP `ServerSocket` locale).

## [0.1.0] - 2026-12-24
### Aggiunto
- Progetto Android nativo indipendente in `/home/antigravity/janus` (Kotlin `1.9.22`, AGP `8.5.2`, `minSdk 26`, `targetSdk 35`).
- Logo geometrico originale JANUS (`ic_janus_logo.xml`) e tema scuro da laboratorio (`UiKit.kt`).
- Implementazione architettura modulare monolitica con tutti gli 11 moduli: `J-COR`, `J-IDN`, `J-MOD`, `J-THK`, `J-MEM`, `J-CGF`, `J-RSH`, `J-GOV`, `J-EVO`, `J-NET`, `J-OBS`.
- Database SQLite persistente (`janus_core.db`) con backup export JSON privo di credenziali.
- `CredentialVault` cifrato via `AndroidKeyStore` (`AES-256-GCM`) e redazione automatica segreti in `J-OBS` e `J-MEM`.
- Interfaccia completa con le 8 schermate obbligatorie: Dashboard, Interazione, Cognitive Genome, Modelli, Memoria, Ricerca, Laboratorio, Governance.
- Adattatori `J-MOD`: `LocalDiagnosticAdapter` (onesto, nessuna AI simulata), `OllamaAdapter`, `OpenAiCompatibleAdapter`.
- Test unitari JVM (`JanusCoreUnitTest.kt`).
- Documentazione completa (`README.md`, `ARCHITECTURE.md`, `JANUS_COGNITIVE_GENOME.md`, `JANUS_GOVERNANCE.md`, `BUILD_AND_INSTALL.md`, `CHANGELOG.md`).
