# CHANGELOG — JANUS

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
