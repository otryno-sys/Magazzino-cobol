# JANUS — JEP-000001: Studio di Fattibilità Operativa Mobile Neural Core

- **Codice proposta:** `JEP-000001`
- **Data:** 2026-12-24
- **Baseline:** JANUS `0.1.1` — commit `4b6b663` (`/home/antigravity/janus`)
- **Documento di riferimento:** [JANUS_MOBILE_NEURAL_CORE_PLAN.md](JANUS_MOBILE_NEURAL_CORE_PLAN.md)
- **Dispositivo di riferimento:** **Samsung Galaxy S25 Ultra** (`SM-S938x`)
- **Versione futura interessata:** `0.2.0` (**non avviata**)
- **Stato:** Solo analisi, progettazione e verifica documentale. Nessuna modifica al codice, nessuna dipendenza installata, nessun modello scaricato, nessun push su GitHub.

### Legenda evidenza dei dati
Per evitare di confondere ipotesi con misure reali, ogni dato tecnico è contrassegnato con:
- **`[DOC]`** — dato documentato da specifiche ufficiali o letteratura tecnica.
- **`[STIMA]`** — calcolo o proiezione ingegneristica prudenziale.
- **`[REAL]`** — dato che **richiede necessariamente misura sul Galaxy S25 Ultra reale**.

---

## 1. Sintesi esecutiva

**Verdetto preliminare: FATTIBILITÀ CONDIZIONATA (SÌ con vincoli operativi).**

Sul **Samsung Galaxy S25 Ultra** un Mobile Neural Core locale offline (`llama.cpp` via JNI, `GGUF` `Q4_K_M`, fascia **1.5B–3.2B**) è tecnicamente **sostenibile per inferenza occasionale e sessioni interattive di media durata**, ma **non** è sostenibile per esecuzione intensiva continua ad alto carico in background senza throttling termico, consumo batteria elevato e possibili kill del processo da parte di Android / One UI.

La sostenibilità operativa dipende quindi da due pilastri:
1. Un modello **conservativo** (classe `1.2B–3.2B` `Q4_K_M`, `n_ctx = 2048` di default).
2. Un sistema di controllo adattivo (**`ResourceMonitor`** + **`InferenceScheduler`**) che adegui carico, thread, contesto e sospensione termica/energetica entro limiti governati da **`J-GOV`**.

---

## 2. Analisi delle risorse (Samsung Galaxy S25 Ultra)

### 2.1 Specifiche di riferimento e memoria disponibile
| Risorsa | Valore | Tipo | Impatto su JANUS Mobile Neural Core |
|---|---|---|---|
| SoC | Qualcomm Snapdragon 8 Elite (`SM8750-AB`, 3 nm) | `[DOC]` | Architettura `arm64-v8a` con elevata efficienza CPU single/multi-thread. |
| CPU | Octa-core (`2× 4.47 GHz` Oryon V2 Phoenix L + `6× 3.53 GHz` Oryon V2 Phoenix M) | `[DOC]` | Ottima base per `llama.cpp` CPU (`NEON`/`dotprod`/`i8mm`/`KleidiAI`). |
| GPU | Adreno 830 | `[DOC]` | Utilizzabile solo in fase successiva (OpenCL/Vulkan) previo test driver. |
| NPU | Qualcomm Hexagon (HTP) | `[DOC]` | Massima efficienza W/tok, ma con `llama.cpp` ancora sperimentale; più matura su `LiteRT-LM` + QAIRT. |
| RAM fisica | **12 GB LPDDR5X** (esiste variante 16 GB in alcuni mercati; progettare per **12 GB**) | `[DOC]` | OS + One UI + servizi + app utente consumano in media **5.0–6.5 GB** `[STIMA]`. |
| RAM utilizzabile in sicurezza da JANUS | **~3.5–4.5 GB** (margine residuo consigliato ≥ 1.5 GB per evitare *LMK*) | `[STIMA]` / `[REAL]` | Limite critico per il singolo processo in foreground. |
| Batteria | **5000 mAh Li-Ion** (~19.3 Wh nominali), 45W cablata / 15W wireless | `[DOC]` | Base solida, ma carichi CPU sostenuti incidono fortemente su autonomia e calore. |
| Storage | 256 / 512 / 1024 GB **UFS 4.0** | `[DOC]` | Velocità di lettura sequenziale molto alta: `mmap` e avvio modello rapidi `[STIMA]`. |
| Sistema operativo | Android 15 / One UI 7.0 (e successivi) | `[DOC]` | Edge-to-edge forzato (`API 35`) e gestione background molto aggressiva (*Sleeping Apps*). |

### 2.2 Stima consumo RAM (`pesi + KV cache + buffer + runtime`)
Assunzioni conservative per modelli `Q4_K_M`, KV cache `f16` (riducibile a `q8_0` se supportato e verificato), `n_batch = 128..256`:

| Voce di memoria | Modello ~1.5B `Q4_K_M` | Modello ~3.1B `Q4_K_M` | Modello ~3.8B `Q4_K_M` | Tipo |
|---|---|---|---|---|
| Pesi modello (file / `mmap`) | ~0.95–1.1 GB | ~1.9–2.1 GB | ~2.4–2.5 GB | `[STIMA]` |
| KV cache (`n_ctx = 2048`) | ~0.12–0.18 GB | ~0.20–0.32 GB | ~0.25–0.40 GB | `[STIMA]` |
| KV cache (`n_ctx = 4096`) | ~0.24–0.36 GB | ~0.40–0.64 GB | ~0.50–0.80 GB | `[STIMA]` |
| Buffer compute + runtime JNI + JVM/UI | ~0.35–0.55 GB | ~0.45–0.70 GB | ~0.50–0.80 GB | `[STIMA]` |
| **Totale processo (`n_ctx = 2048`)** | **~1.4–1.8 GB** | **~2.6–3.1 GB** | **~3.2–3.7 GB** | `[STIMA]` |
| **Totale processo (`n_ctx = 4096`)** | **~1.5–2.0 GB** | **~2.8–3.4 GB** | **~3.4–4.1 GB** | `[STIMA]` |
| Verifica effettiva `PSS` su S25 Ultra | Da misurare | Da misurare | Da misurare | `[REAL]` |

> **Nota chiave:** su Android, `n_batch` e `n_ubatch` molto grandi (es. `2048 / 512`) provocano forte pressione di paging e swap `[DOC]`. Vanno mantenuti valori conservativi (`n_batch = 128..256`).

### 2.3 Consumo energetico, temperatura e batteria
- **Inferenza breve (CPU burst 5–15 s):** assorbimento medio stimato **~3–6 W** `[STIMA]`; impatto minimo su batteria (< 0.2% per richiesta) e temperatura quasi invariata `[REAL]`.
- **Inferenza prolungata continua (CPU multi-thread):** assorbimento stimato **~5–9 W** `[STIMA]` in funzione dei core attivi e frequenza. Su una batteria da ~19.3 Wh, un carico **continuo ininterrotto** a ~6 W equivale teoricamente a **~15–25% di batteria all'ora** `[STIMA]` (esclusi display ad alta luminosità e radio 5G).
- **Thermal throttling:** dopo alcuni minuti di carico sostenuto (tipicamente **3–10 minuti** a seconda di temperatura ambiente e cover `[STIMA]`/`[REAL]`), Android/Samsung riduce le frequenze di Oryon per proteggere scocca e batteria, abbassando i `tok/s` `[REAL]`.
- **Spazio disco necessario:** per un modello da ~2.0 GB servono **~4.2–4.5 GB liberi** (`2.0 * 1.35 + 1.5 GB` margine per `.part`, aggiornamento atomico e cache) `[STIMA]`. Con 2 modelli (es. `1.5B` fallback + `3B` principale) stimare **~7–8 GB** complessivi.

### 2.4 Reattività UI e limiti background di Android 15 / One UI
- L'inferenza **non** deve mai girare sul main thread UI; deve usare un `ExecutorService` dedicato con priorità di thread leggermente ridotta (`Process.THREAD_PRIORITY_BACKGROUND`) per lasciare reattiva l'interfaccia Android.
- **Limiti background:** su Android 15 + One UI 7, un processo senza `ForegroundService` attivo viene sospeso o terminato rapidamente (*Doze*, *App Standby Buckets*, *Sleeping Apps*). Inoltre, la rimozione memoria (`onTrimMemory`) può avvenire appena l'utente apre fotocamera o giochi pesanti.
- **Interruzione/ripresa:** serve cancellazione cooperativa atomica tra ogni token (`AtomicBoolean`), persistenza del prefisso parziale in `J-MEM` con stato `INTERRUPTED`, e scaricamento automatico del modello (`unloadModel`) in caso di pressione memoria o temperatura critica.

---

## 3. Scenari operativi di utilizzo

| Scenario | Risorse impegnate | Durata sostenibile stimata | Rischi principali | Limitazioni e mitigazioni |
|---|---|---|---|---|
| **A. Inferenza occasionale** (brevi richieste utente) | CPU media 4–6 thread, RAM ~1.6–3.1 GB | **Illimitata** nell'uso quotidiano (`[STIMA]`) | Latenza caricamento modello a freddo se scaricato da RAM | Mantenere il modello caricato finché l'app è attiva; pre-check RAM prima del load. |
| **B. Sessione prolungata** (chat/ragionamento 15–30 min) | CPU intermittente, RAM stabile, display acceso | **20–45 min** sostenibili con pause naturali `[STIMA]`/`[REAL]` | Riscaldamento progressivo, calo batteria (~10–20% in 1h col display) | Attivare riduzione thread se `thermalStatus >= MODERATE`; limitare `n_ctx` a 2048. |
| **C. Lavoro in background** (task autorizzati mentre si usano altre app) | CPU limitata (2–3 thread), RAM ≤ 1.8 GB (preferire modello 1.5B) | **Brevi burst** (1–5 min) solo con `ForegroundService` visibile `[STIMA]` | Kill da parte di *LMK* / One UI se l'utente apre app pesanti | Solo task brevi, idempotenti e autorizzati da `J-GOV`; auto-stop su `onTrimMemory`. |
| **D. Lavoro intensivo** (generazioni lunghe continuative) | CPU alta prolungata, calore elevato | **5–15 min** prima di throttling marcato `[STIMA]`/`[REAL]` | Thermal throttling, forte drain batteria, rallentamento UI | Sconsigliato a batteria; richiedere alimentazione collegata e monitoraggio termico stretto. |
| **E. Modalità risparmio** (batteria < 20% o temperatura `MODERATE+`) | 2 thread CPU, `maxTokens` ridotto, modello piccolo (se presente) | Solo richieste brevi `[STIMA]` | Degrado UX se troppo lento | Passaggio automatico a profilo `POWER_SAVER`; stop obbligatorio su `SEVERE`/`CRITICAL`. |
| **F. Offline completo** (aereo / zero nodi esterni) | Solo storage locale, RAM e CPU dispositivo | **Piena autonomia operativa** entro i limiti termici/batteria | Nessun aggiornamento catalogo né accesso a modelli remoti | `J-COR`, `J-THK`, `J-MEM`, `J-CGF`, `J-GOV` e `LocalNeuralCore` restano 100% operativi. |

---

## 4. Confronto dei modelli candidati (`1B–4B`)

*Nota critica sulla quantizzazione:* evidenze sperimentali recenti (`[DOC]`, studi comparativi su piccoli GGUF) mostrano che sulle lingue diverse dall'inglese una quantizzazione aggressiva come `Q3_K_M` degrada in modo sproporzionato la correttezza rispetto a `Q4_K_M`. Per l'uso in **italiano** si raccomanda di **non scendere sotto `Q4_K_M`**.

| Modello | Fascia | Licenza (`[DOC]`) | Formato / Quant. | Dimensione file (`[STIMA]`) | RAM runtime `n_ctx=2048` (`[STIMA]`) | Velocità attesa CPU (`[STIMA]`/`[REAL]`) | Qualità IT & ragionamento (`[STIMA]`) | Contesto realistico mobile | Compatibilità `llama.cpp` | Limiti / rischi |
|---|---|---|---|---|---|---|---|---|---|---|
| **Qwen2.5-1.5B-Instruct** | 1B–2B | Apache 2.0 (verificare card ufficiale) | `GGUF` `Q4_K_M` | ~1.0 GB | ~1.5–1.8 GB | Molto alta (25–45 tok/s `[REAL]`) | Discreta IT, buona per sintesi/routing | 2048–4096 | Piena `[DOC]` | Ragionamento complesso limitato; ottimo per fallback/background. |
| **Llama-3.2-1B-Instruct** | 1B–2B | Llama 3.2 Community License | `GGUF` `Q4_K_M` / `Q8_0` | ~0.8–1.3 GB | ~1.3–2.0 GB | Altissima `[REAL]` | Base; migliore in EN che in IT | 2048–4096 | Piena `[DOC]` | Licenza community con vincoli d'uso da verificare; italiano più debole di Qwen. |
| **Qwen2.5-3B-Instruct** *(candidato)* | 3B–4B | Apache 2.0 / Qwen (verificare card esatta) | `GGUF` `Q4_K_M` | ~1.9–2.1 GB | ~2.6–3.1 GB | Alta (12–22 tok/s `[REAL]`) | Buona IT, solida logica/pianificazione | 2048 (4096 max) | Piena `[DOC]` | Maggiore consumo termico rispetto a 1.5B; non ancora scelto definitivamente. |
| **Llama-3.2-3B-Instruct** | 3B–4B | Llama 3.2 Community License | `GGUF` `Q4_K_M` | ~2.0 GB | ~2.6–3.2 GB | Alta (12–22 tok/s `[REAL]`) | Buona conversazione; IT discreto/buono | 2048 (4096 max) | Piena `[DOC]` | Clausole licenza Meta da verificare prima della distribuzione. |
| **Phi-4-mini-instruct** (~3.8B) | 3B–4B | **MIT** | `GGUF` `Q4_K_M` | ~2.4–2.5 GB | ~3.2–3.7 GB | Media (8–16 tok/s `[REAL]`) | Molto forte su logica/math/code | 2048 | Piena `[DOC]` | Più vicino alla soglia RAM/termica su dispositivi da 12 GB in multitasking. |
| **Gemma-3-4B-it** | Alternativo (4B) | Gemma Terms of Use | `GGUF` `Q4_K_M` | ~2.5–2.8 GB | ~3.3–4.0 GB | Media `[REAL]` | Ottimo multilingua e qualità generale | 2048 | Piena `[DOC]` | Peso maggiore; termini di licenza proprietaria Google da verificare. |

*(Tutti i valori `tok/s` e di qualità in italiano vanno confermati tramite misurazione reale sul Galaxy S25 Ultra; nessun modello è stato scaricato.)*

---

## 5. Gestione intelligente delle risorse (`ResourceMonitor` + `InferenceScheduler`)

JANUS deve adattare autonomamente la propria intensità di elaborazione **entro i limiti fissati dall'utente e da `J-GOV`**, senza **mai** poter disattivare le protezioni termiche o energetiche di Android:

| Profilo operativo | Trigger di attivazione | Thread CPU | `n_ctx` max | `maxTokens` | Comportamento |
|---|---|---|---|---|---|
| **NORMALE** | Batteria ≥ 25% (o in carica), `thermalStatus ∈ {NONE, LIGHT}`, RAM libera ≥ 2.0 GB | 4–5 | 2048 | 512 | Equilibrio tra reattività UI, velocità e calore. |
| **RISPARMIO** | Batteria < 25% non in carica, oppure `thermalStatus == MODERATE`, oppure RAM libera < 2.0 GB | 2–3 | 1024 | 256 | Preferisce modello piccolo (`1.5B`) se disponibile; avvisa l'utente. |
| **PRESTAZIONI** | Solo esplicita scelta utente + batteria ≥ 40% (o in carica) + `thermalStatus ∈ {NONE, LIGHT}` | 6 | 4096 | 1024 | Massima velocità consentita entro i margini termici di Android. |
| **SOSPENSIONE TERMICA** | `thermalStatus >= SEVERE` (stop immediato su `CRITICAL`+) | 0 | — | 0 | Interrompe token loop, salva stato `INTERRUPTED` in `J-MEM`, scarica modello se `CRITICAL`. |

**Priorità di sistema:**
1. Sicurezza termica/batteria Android (`PowerManager.getCurrentThermalStatus()`, `BatteryManager`).
2. Reattività dell'interfaccia e funzioni essenziali del telefono (chiamate, app in foreground).
3. Attività interattive dell'utente in `JANUS`.
4. Attività autonome in background (sospendibili in qualsiasi momento e riprese in modo controllato).

**Ripresa controllata:** le attività interrotte salvano il prefisso già generato in `J-MEM` (`status = INTERRUPTED`) e ripartono solo quando `ResourceMonitor` segnala il rientro entro le soglie sicure (e, se in background, su permesso `J-GOV`).

---

## 6. Protocollo di benchmark e criteri di accettazione

Ogni prova dovrà essere eseguita sul **Samsung Galaxy S25 Ultra in modalità aereo (Wi-Fi e dati OFF)**, annotando temperatura ambiente, % batteria iniziale e presenza/assenza di cover.

### 6.1 Metriche da misurare (`[REAL]`)
- **Velocità:** `TTFT` (Time To First Token, ms) e `tok/s` medi (prompt brevi 64 tok e medi 512 tok).
- **Memoria:** `PSS` processo Android, `availMem` minima residua, picco `native heap`.
- **Hardware:** utilizzo CPU % / core attivi (e GPU/NPU se testati in fasi future).
- **Termica e batteria:** `thermalStatus` e °C batteria iniziale/finale, drop `%` batteria e calo `tok/s` nel tempo.
- **Stabilità temporale:** finestre a **5, 15, 30 e 60 minuti** (con pause naturali tra i turni a 30 e 60 min).
- **Reattività UI:** assenza di ANR, freeze percepibili o perdita di frame durante streaming e cancellazione.
- **Qualità indipendente:** dataset chiuso di **30 prompt** non usati per tuning (10 italiano generale/sintesi, 10 logica/pianificazione/matematica, 10 aderenza a `<DATI_MEMORIA>` e rifiuto allucinazioni).

### 6.2 Soglie di accettazione proposte
| Criterio | Soglia target proposta | Misurabile su dispositivo | Stato attuale |
|---|---|---|---|
| Crash / ANR (60 min) | **0 crash, 0 ANR** | Sì (`logcat` + uso reale) | **Da verificare** |
| RAM residua minima di sistema | **≥ 1.5 GB `availMem`** | Sì (`ActivityManager`) | **Da verificare** |
| `TTFT` (modello 3B, prompt ≤ 256 tok) | **≤ 2.5 s** (1.5B: ≤ 1.2 s) | Sì (timer nativo) | **Da verificare** |
| Throughput generazione (3B `Q4_K_M`) | **≥ 10 tok/s** (1.5B: ≥ 20 tok/s) | Sì (timer nativo) | **Da verificare** |
| Stabilità termica (15 min continui) | Nessun `CRITICAL`; calo `tok/s` ≤ 35% | Sì (`PowerManager`) | **Da verificare** |
| Cancellazione cooperativa | Arresto **≤ 500 ms** (10/10 prove) | Sì (test manuale/auto) | **Da verificare** |
| Qualità su dataset indipendente | Target numerico **da definire** dopo baseline | Sì (valutazione umana/rubrica) | **Da determinare** |
| Consumo batteria (sessione 30 min) | Target numerico **da calibrare** sul device | Sì (`BatteryManager`) | **Da determinare** |

*Nessun benchmark si considera superato finché non è misurato realmente sul dispositivo.*

---

## 7. Architettura futura raccomandata (confini netti)

```text
  ┌─────────────────────────┐
  │   J-COR CognitiveCore   │  ← invariato: ignora backend locale/remoto
  └───────────┬─────────────┘
              │
  ┌───────────▼─────────────┐     ┌────────────────────────────┐
  │   J-THK ThinkingEngine  │────▶│  J-MEM MemoryEngine        │
  └───────────┬─────────────┘     │  (provenienza & offline)   │
              │                   └────────────────────────────┘
  ┌───────────▼─────────────┐
  │   J-MOD ModelGateway    │
  └───┬────────┬────────┬───┘
      │        │        │
      │        │        └──────────────────────┐
      ▼        ▼                               ▼
  Ollama   OpenAI-Compat              LocalNeuralModelAdapter
  Adapter  Adapter (HTTPS)                     │
                                ┌──────────────▼──────────────┐
                                │     NeuralCoreEngine        │ (interfaccia astratta:
                                └──────────────┬──────────────┘  mobile O futuri nodi PC)
                                               │
                    ┌──────────────────────────┼──────────────────────────┐
                    ▼                          ▼                          ▼
            ResourceMonitor           InferenceScheduler          LocalModelManager
            (RAM/°C/batteria)         (coda, profili,             (download HTTPS, SHA-256,
                                       pause/resume)               licenza, swap atomico)
                                               │
                                    ┌──────────▼──────────┐
                                    │   ModelRepository   │ (catalogo + storage privato
                                    │                     │  + metadati/checksum)
                                    └─────────────────────┘
  Controllo trasversale indipendente:  J-GOV (permessi/limiti)  •  J-OBS (audit)  •  J-CGF (benchmark)
```

- **Indipendenza dai nodi esterni:** quando PC, Ollama o rete Internet non sono raggiungibili, `InferenceScheduler`instrada su `NeuralCoreEngine` locale senza interrompere la continuità operativa.
- **Estensibilità PC futura:** un eventuale `RemotePcNeuralCore` implementerà la stessa interfaccia `NeuralCoreEngine` dietro `J-NET`, senza riscrivere `J-COR`.

---

## 8. Procedura obbligatoria di backup e integrità (pre-`0.2.0`)

*Operazioni da eseguire **prima** di qualsiasi modifica strutturale futura (NON eseguite in questa fase):*

1. **Backup completo ripristinabile** generato dalla versione funzionante `0.1.1` (esportazione JSON completa).
2. **Copertura integrale:** tutte le **11 tabelle** (`identity_versions`, `memories`, `capabilities`, `models`, `research_items`, `governance_permissions`, `governance_approvals`, `evolution_proposals`, `network_nodes`, `events`, `conversations`) incluse memorie, identità, configurazioni, Cognitive Genome, dataset/riferimenti, esperimenti e storico autorizzazioni.
3. **Verifica checksum:** calcolo e registrazione **SHA-256** del file di backup esportato e dell'APK `JANUS-Android-0.1.1-debug.apk`.
4. **Test effettivo di ripristino:** importazione del backup su un'istanza/database pulito di prova e verifica di integrità record-per-record.
5. **Conservazione baseline:** mantenere intatto e installabile `JANUS-Android-0.1.1-debug.apk` (commit `4b6b663`).
6. **Branch Git dedicato:** sviluppare la `0.2.0` su un branch separato (es. `feat/mobile-neural-core-0.2.0`), mai direttamente su `main`.

---

## 9. Rischi principali e limitazioni

| Rischio | Severità | Mitigazione |
|---|---|---|
| Dati reali su S25 Ultra diversi dalle stime (`tok/s`, RAM, calore) | Alta | Validazione obbligatoria in Fase 4 prima di fissare il modello predefinito. |
| `SIGILL` / instabilità JNI da flag CPU/SME incompatibili | Alta | Pinnare commit `llama.cpp` + `KleidiAI`, partire da baseline `NEON/i8mm` verificata. |
| Kill app in background da One UI 7 | Media | Limitare task background a brevi burst idempotenti e solo con `ForegroundService` autorizzato. |
| Consumo batteria elevato con CPU sostenuta | Media | Profili adattivi `RISPARMIO` / `NORMALE` / `PRESTAZIONI` e warning batteria < 25%. |
| Degrado qualitativo in italiano da quantizzazione bassa | Media | Soglia minima `Q4_K_M`; verifica su dataset italiano indipendente. |
| Complessità toolchain (`NDK` + `CMake` non ancora installati) | Bassa/Media | Installazione controllata e riproducibile solo ad autorizzazione Fase 0. |

---

## 10. Piano di implementazione futuro suddiviso in fasi

- **Fase 0 — Gate backup e prerequisiti:** backup completo 11 tabelle + SHA-256 + test ripristino; branch dedicato; installazione `NDK` + `CMake`.
- **Fase 1 — Contratti astratti e test JVM:** `NeuralCoreEngine`, `ModelRepository`, `LocalModelManager`, `ResourceMonitor`, `InferenceScheduler` (con unit test su limiti, validazioni e transizioni profilo).
- **Fase 2 — Integrazione JNI `llama.cpp` (`arm64-v8a`):** caricamento/scaricamento modello, streaming, cancellazione cooperativa, telemetria `TTFT`/`tok/s`/`RAM`.
- **Fase 3 — UI e guardrail runtime:** integrazione in `Modelli`, `Interazione` (Stop/Riprendi) e `Laboratorio` (stato termico/profilo); nessun cambiamento a `J-GOV`/`J-IDN`.
- **Fase 4 — Collaudo reale su Galaxy S25 Ultra:** benchmark offline con modello `1.5B` (smoke test) e poi confronto con `3B`/`4B` candidati; aggiornamento trasparente `J-CGF` e `JANUS_AUDIT_0.2.0.md`.
- **Fase 5 (futura, opzionale):** valutazione accelerazione GPU (`OpenCL`/`Vulkan`) o NPU (`LiteRT-LM` QNN/HTP) dietro la stessa interfaccia `NeuralCoreEngine`.

---

## 11. Raccomandazione finale motivata

**Si raccomanda di approvare il passaggio alla Fase 0/1 di `JANUS 0.2.0`** con architettura **`llama.cpp` (JNI, `GGUF` `arm64-v8a`, CPU baseline)** affiancata da `ResourceMonitor`, `InferenceScheduler` e `LocalModelManager`, mantenendo **pienamente invariati** `OllamaAdapter`, `OpenAiCompatibleAdapter`, `J-GOV` e `J-IDN`.

- **Perché è fattibile:** il Galaxy S25 Ultra ha CPU Oryon molto veloce, 12 GB RAM, storage UFS 4.0 e batteria 5000 mAh, sufficienti per gestire offline modelli `1.5B–3.2B` `Q4_K_M` con margini adeguati nell'uso interattivo.
- **Perché è prudente:** evita il lock-in e la complessità QAIRT/Bazel di `LiteRT-LM` nella prima iterazione, impone protezioni termiche/RAM/batteria reali e rimanda la scelta definitiva del modello ai soli benchmark eseguiti sul dispositivo.

**In attesa di valutazione umana.** Nessuna implementazione della versione `0.2.0` è stata avviata.
