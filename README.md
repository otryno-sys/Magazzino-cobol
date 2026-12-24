# JANUS — Joint Adaptive Neural Unified System (`v0.1.0`)

**JANUS 0.1.0** è la prima incarnazione software Android indipendente del progetto JANUS: un centro di controllo e interazione modulare, local-first e governato, progettato per acquisire, valutare e integrare progressivamente capacità cognitive verso una futura intelligenza neurale proprietaria unificata.

> **Principio di trasparenza:** questa versione **non** contiene ancora un modello neurale proprietario addestrato e non simula capacità AI inesistenti. In assenza di un provider esterno collegato (Ollama o API OpenAI-compatibile), il sistema lo dichiara esplicitamente e mantiene pienamente operative tutte le funzioni locali (identità, memoria, Cognitive Genome, ricerca, laboratorio, governance e audit log).

## Stato del progetto
- **Nome:** JANUS — Joint Adaptive Neural Unified System
- **Versione:** `0.1.0` (`versionCode 1`)
- **Piattaforma:** Android nativo (`minSdk 26`, `targetSdk 35`, `compileSdk 35`)
- **Linguaggio:** Kotlin `1.9.22` (monolite modulare, zero dipendenze runtime superflue)
- **Persistenza:** SQLite locale (`janus_core.db`) + `CredentialVault` cifrato via `AndroidKeyStore` (`AES-256-GCM`)
- **APK di consegna:** `JANUS-Android-0.1.0-debug.apk`

## Funzionalità implementate in `0.1.0`
- **A. Dashboard:** identità, versione, stato operativo, metriche sottosistemi, accesso rapido e log recenti.
- **B. Interazione:** pipeline `J-COR → J-THK → J-MOD` con separazione dati/istruzioni e supporto reale a modelli remoti/Ollama.
- **C. Cognitive Genome (`J-CGF`):** 10 categorie obbligatorie, 6 stati di avanzamento, schede complete (modello sorgente, benchmark, dataset, distillazione, licenza, versione, integrazione), filtri, creazione e aggiornamento.
- **D. Modelli (`J-MOD`):** adattatori indipendenti dal fornitore (`LocalDiagnosticAdapter`, `OllamaAdapter`, `OpenAiCompatibleAdapter`), test connessione reale, selezione modello attivo e cifratura credenziali.
- **E. Memoria (`J-MEM`):** 6 tipi di memoria (`IDENTITY` protetta e bloccata, `WORKING`, `EPISODIC`, `SEMANTIC`, `PROCEDURAL`, `RESEARCH`), provenienza, ricerca, eliminazione confermata ed esportazione backup JSON (senza credenziali).
- **F. Ricerca (`J-RSH`):** gestione ricerche, ipotesi, obiettivi, esperimenti e risultati.
- **G. Laboratorio (`J-NET` / `J-EVO`):** telemetria hardware reale del dispositivo Android (CPU, ABI, RAM, storage, SDK), nodo locale primario e proposte evolutive (operative vs strutturali).
- **H. Governance (`J-GOV` / `J-OBS`):** regole immutabili bloccate, permessi espliciti, coda di approvazioni umane (`Approva` / `Rifiuta`) e log di audit con redazione automatica dei segreti.

## Funzionalità non ancora implementate (roadmap)
- Modello neurale proprietario unificato JANUS (pesi locali addestrati/distillati).
- Pipeline automatizzata di distillazione e valutazione benchmark su GPU/cloud.
- Sincronizzazione multi-nodo distribuita (`J-NET` attualmente opera in modalità singolo nodo).
- Ripristino/importazione guidata da file JSON (export già disponibile).
- Backup cifrato automatico su storage esterno selezionato dall'utente.

## Documentazione
- [ARCHITECTURE.md](ARCHITECTURE.md)
- [JANUS_COGNITIVE_GENOME.md](JANUS_COGNITIVE_GENOME.md)
- [JANUS_GOVERNANCE.md](JANUS_GOVERNANCE.md)
- [BUILD_AND_INSTALL.md](BUILD_AND_INSTALL.md)
- [CHANGELOG.md](CHANGELOG.md)
