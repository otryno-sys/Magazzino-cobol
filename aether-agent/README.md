# Aether Agent (`v0.1.0-alpha`)

Prototipo sperimentale Android (`arm64-v8a`) di agente autonomo con **cervello ibrido** e **ciclo di auto-miglioramento controllato**, completamente distaccato da `Magazzino-cobol` (sul branch `exp/mobile-agent`).

> **Nota trasparente:** questo non è un'AGI vera e propria (ancora inesistente nella ricerca attuale), ma un'architettura reale, ispezionabile e verificabile per costruire un agente locale evolutivo su smartphone.

## Funzionalità incluse in `v0.1.0-alpha`
- **Memoria persistente SQLite (`MemoryStore`)**: fatti appresi, cronologia chat, versioni del genoma (`AgentGenome`) e log delle evoluzioni. Export JSON negli appunti.
- **Cervello Ibrido**:
  - **Solo Locale (`LocalRuleBrain`)**: 100% offline, classificazione intenti guidata da regole evolvibili, ricerca in memoria, calcolatrice sicura (`SafeMathEvaluator`), pianificazione base e comandi rapidi (`/help`, `/bench`, `/stats`).
  - **Endpoint OpenAI-compatibile (`HttpLlmBrain`)**: pronto per collegare OpenRouter, Groq, OpenAI, Gemini compat o un server locale `llama.cpp`/Ollama su Termux (`127.0.0.1:8080`). Le chiavi API restano solo sul dispositivo.
- **Ciclo di auto-miglioramento controllato (`SelfImprover`)**:
  1. Valuta il genoma attivo su `BenchmarkSuite`.
  2. Propone una mutazione (via LLM se collegato, o sintesi evolutiva locale offline).
  3. Valuta il candidato in sandbox.
  4. Accetta la modifica **solo** se lo score migliora senza regressioni.
  5. Permette il **rollback** alla versione precedente.

## Compilazione automatica senza PC (GitHub Actions)
Il workflow `.github/workflows/build-aether-apk.yml` compila automaticamente l'APK di debug ad ogni push su `exp/mobile-agent` che modifica `aether-agent/`, e lo rende scaricabile come artifact dalla scheda **Actions** di GitHub direttamente dallo smartphone.

## Compilazione locale
```bash
cd aether-agent
gradle assembleDebug
```
L'APK viene generato in `aether-agent/app/build/outputs/apk/debug/app-debug.apk`.
