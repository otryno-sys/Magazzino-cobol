# JANUS — Studio Preliminare Mobile Neural Core (`v0.2.0` Plan)

- **Data:** 2026-12-24
- **Baseline:** JANUS `0.1.1` — commit `4b6b663` (`/home/antigravity/janus`)
- **Dispositivo di riferimento:** **Samsung Galaxy S25 Ultra** (`SM-S938x`, Snapdragon 8 Elite `SM8750`, CPU Qualcomm Oryon `arm64-v8a`, GPU Adreno 830, NPU Hexagon, tipicamente 12 GB RAM — variante 16 GB in alcuni mercati)
- **Fase attuale:** **Studio preliminare (solo progettazione)** — nessuna modifica al codice, nessun download di modelli, nessuna installazione, nessun push su GitHub.

> **Stato ambiente di build rilevato:** nel container Linux attuale sono presenti OpenJDK 21, Gradle 8.8 e Android SDK 34/35/36, ma **non** risultano ancora installati `NDK` (`/opt/android-sdk/ndk`) né `CMake` (`/opt/android-sdk/cmake`). Entrambi saranno prerequisiti della fase di implementazione `0.2.0`.

---

## 1. Obiettivo e principi vincolanti

Dotare JANUS del **primo motore neurale locale realmente eseguibile offline su smartphone**, senza dipendere da Ollama, PC, API esterne o connessione Internet:

- **Offline-first reale:** nessuna richiesta di rete durante l'inferenza locale; funzionamento completo anche senza altri nodi `J-NET`.
- **Nessuna rimozione degli adattatori esistenti:** `OllamaAdapter`, `OpenAiCompatibleAdapter` e `LocalDiagnosticAdapter` restano pienamente attivi in `J-MOD`.
- **Governance e identità invariate:** `J-GOV` conserva il controllo esclusivo di permessi/approvazioni e i principi di `J-IDN` non vengono modificati.
- **Trasparenza scientifica:** nessuna capacità in `J-CGF` può passare a `INTEGRATA` senza benchmark eseguiti e risultati registrati.
- **Prerequisito obbligatorio pre-implementazione:** prima di qualsiasi modifica strutturale futura in `0.2.0` dovrà essere eseguito e verificato un **backup completo e ripristinabile delle 11 tabelle** (`exportBackupJson` + verifica `BackupCodec.validate`).

---

## 2. Analisi tecnica: `llama.cpp` (JNI/GGUF) vs Google `LiteRT-LM`

### 2.1 `llama.cpp` integrato via Android JNI
- **Formato modelli:** `GGUF` (ecosistema aperto e standard *de facto* condiviso con PC, Ollama e LM Studio).
- **Accelerazione su Snapdragon 8 Elite (`SM8750`):**
  - **CPU (`arm64-v8a`):** `NEON`, `dotprod`, `i8mm` e kernel ottimizzati **KleidiAI** (se la revisione `llama.cpp` + `KleidiAI` viene fissata a commit compatibili per evitare crash `SIGILL` su flag SME/SME2 non supportati).
  - **GPU:** backend **OpenCL (Adreno)** e **Vulkan** disponibili ma con maturità dipendente dalla versione del driver Adreno; consigliabile attivarli solo come opzione sperimentale verificata da benchmark su S25 Ultra.
  - **NPU (Hexagon/QNN):** supporto sperimentale/in evoluzione in `llama.cpp`; non ancora la scelta più semplice o stabile per una prima release `0.2.0`.
- **Punti di forza:**
  - Finestra di contesto configurabile a runtime (`n_ctx`), streaming token per token verso Kotlin, gestione esplicita della KV cache.
  - Stesso formato file (`GGUF`) utilizzabile anche su futuri nodi PC senza riconversione.
  - Licenza permissiva (`MIT`).
  - Nessun vincolo stretto alla versione QAIRT/SDK Qualcomm per il path CPU baseline.
- **Limiti e rischi:**
  - Richiede toolchain C++ (`Android NDK` + `CMake`) e manutenzione del ponte JNI (`libjanus_llama.so`).
  - Senza NPU, consumi e calore sotto generazione lunga sono superiori rispetto a un backend Hexagon HTP ben ottimizzato.
  - Dimensione APK cresce di alcuni MB (tipicamente ~4–12 MB solo per `arm64-v8a`).

### 2.2 Google `LiteRT-LM` (ex MediaPipe/TFLite LLM stack)
- **Formato modelli:** bundle compilati `.litertlm` / `.task` (AOT).
- **Accelerazione su Snapdragon 8 Elite (`SM8750`):**
  - Supporta **CPU**, **GPU** e **NPU Qualcomm Hexagon** tramite **Qualcomm AI Engine Direct (QNN/HTP)** con librerie vendor e QAIRT allineate.
- **Punti di forza:**
  - Prestazioni ed efficienza energetica superiori su NPU Hexagon per modelli supportati e precompilati.
  - Minore riscaldamento in sessioni lunghe rispetto alla sola CPU.
- **Limiti e rischi per JANUS `0.2.0`:**
  - **Forte accoppiamento toolchain/runtime:** i modelli NPU devono spesso corrispondere esattamente alla versione di QAIRT/SoC (es. `SM8750`); la compilazione da sorgente richiede `Bazel` e librerie vendor Qualcomm.
  - **Finestra di contesto rigida:** tipicamente fissata al momento della compilazione AOT (non estendibile liberamente a runtime).
  - **Ecosistema modelli più ristretto:** minore libertà rispetto all'enorme catalogo di modelli GGUF open-weight e scarsa riusabilità diretta su PC generici.

### 2.3 Matrice di confronto

| Criterio | `llama.cpp` (JNI / GGUF) | Google `LiteRT-LM` (QNN/HTP) |
|---|---|---|
| Formato modelli | `GGUF` (universale mobile/PC) | `.litertlm` (compilato per target/SoC) |
| CPU Snapdragon 8 Elite | Eccellente (`NEON`/`i8mm`/`KleidiAI`) | Buona (`XNNPACK`) |
| GPU Adreno 830 | OpenCL / Vulkan (sperimentale, da testare) | Supportata (dipende dal bundle) |
| NPU Hexagon (`SM8750`) | Sperimentale | Supporto ufficiale (richiede QAIRT/libs) |
| Flessibilità `n_ctx` runtime | Alta | Bassa (spesso fissa in AOT) |
| Compatibilità futura con nodi PC | Massima (stesso formato GGUF) | Media/bassa (bundle dedicati) |
| Complessità build Android | Media (`NDK` + `CMake`) | Alta (`Bazel` + QAIRT + librerie vendor) |
| Rischio di lock-in hardware | Basso | Medio-alto |

### 2.4 Percorso tecnicamente più affidabile per JANUS
**Raccomandazione: `llama.cpp` via JNI (`arm64-v8a`) come Mobile Neural Core primario in `0.2.0`**, con:
1. **Profilo predefinito sicuro:** backend CPU (`NEON` + `dotprod` + `i8mm` + `KleidiAI` con commit fissato e verificato).
2. **Accelerazione GPU opzionale (`Vulkan` / `OpenCL`)** disattivata di default finché non supera i benchmark di stabilità e latenza sul Galaxy S25 Ultra.
3. **Architettura estensibile:** mantenere l'interfaccia astratta pronta per aggiungere in seguito un adattatore **`LiteRT-LM` (NPU Hexagon)** come backend opzionale ad alta efficienza, senza riscrivere `J-COR`, `J-THK`, `J-MEM` o `J-CGF`.

---

## 3. Valutazione modelli candidati (`1B–4B`, quantizzazione, licenze, RAM)

*Nota:* sul Galaxy S25 Ultra (12 GB RAM totali; tipicamente **~4.5–6.0 GB** disponibili in sicurezza per un singolo processo in foreground senza rischiare l'uccisione da parte del *Low Memory Killer* Android), il budget ideale per `peso modello + KV cache + runtime` è **≤ 3.5 GB** (preferibilmente **1.5–2.6 GB** per l'uso quotidiano).

| Modello candidato | Parametri | Quantizzazione consigliata | Dimensione file (stima) | RAM runtime stimata (`n_ctx=2048–4096`) | Licenza | Note per JANUS |
|---|---|---|---|---|---|---|
| **Qwen2.5-3B-Instruct** | 3.1B | `Q4_K_M` | ~1.9–2.1 GB | ~2.6–3.2 GB | Apache 2.0 (da verificare sulla card esatta prima del download) | Buon equilibrio italiano/logica/coding; ottima licenza permissiva. |
| **Llama-3.2-3B-Instruct** | 3.2B | `Q4_K_M` | ~2.0 GB | ~2.6–3.3 GB | Llama 3.2 Community License | Ottima qualità generale; verificare clausole licenza. |
| **Phi-4-mini-instruct** | ~3.8B | `Q4_K_M` | ~2.4–2.5 GB | ~3.1–3.8 GB | MIT | Forte su logica/ragionamento/matematica; vicino al limite termico/RAM per sessioni lunghe. |
| **Gemma-3-4B-it** (o variante 2B/4B) | 4B | `Q4_K_M` / `Q4_0` | ~2.5–2.8 GB | ~3.2–4.0 GB | Gemma Terms of Use | Buona qualità multilingua; valutare vincoli d'uso della licenza. |
| **Llama-3.2-1B-Instruct** / **Qwen2.5-1.5B-Instruct** | 1.2B–1.5B | `Q4_K_M` o `Q8_0` | ~0.8–1.6 GB | ~1.2–2.2 GB | Community / Apache 2.0 | **Ottimo modello di fallback/smoke test** rapidissimo, bassissimo consumo e zero pressione RAM. |

**Strategia consigliata per `0.2.0`:**
1. **Modello di collaudo iniziale (smoke test):** classe **1.5B `Q4_K_M`** (~1.0 GB) per validare stabilità JNI, streaming, cancellazione, memoria e gestione termica.
2. **Modello operativo candidato principale:** **`Qwen2.5-3B-Instruct` `Q4_K_M`** (~2.0 GB) — miglior compromesso tra qualità in italiano, capacità di pianificazione/logica, licenza permissiva e margine RAM su S25 Ultra.

*(Nessun modello è stato scaricato o incluso in questa fase. La scelta finale andrà confermata solo dopo verifica licenza ufficiale e benchmark su dispositivo reale.)*

---

## 4. Integrazione con i moduli JANUS esistenti

```text
                       ┌──────────────────────┐
                       │  J-COR CognitiveCore │
                       └──────────┬───────────┘
                                  │
                       ┌──────────▼───────────┐
                       │  J-THK ThinkingEngine│
                       └──────────┬───────────┘
                                  │ (ModelAdapter / NeuralCoreEngine)
                       ┌──────────▼───────────┐
                       │   J-MOD ModelGateway │
                       └─┬────────┬─────────┬─┘
                         │        │         │
           ┌─────────────▼─┐  ┌───▼──────┐  ▼─────────────────────┐
           │ LocalLlamaJni │  │  Ollama  │  │ OpenAiCompatible    │
           │ (OFFLINE)     │  │ Adapter  │  │ Adapter (HTTPS)     │
           └───────┬───────┘  └──────────┘  └─────────────────────┘
                   │
     ┌─────────────▼──────────────────────────────┐
     │ LocalModelManager (download, SHA-256,      │
     │ licenza, spazio disco, rimozione, update)  │
     └───────┬────────────────────────────────────┘
             │ (controlli permessi e limiti)
       ┌─────▼─────┐     ┌───────────┐     ┌────────────┐
       │   J-GOV   │     │   J-MEM   │     │   J-CGF    │
       │ (invariato│     │(provenance│     │(benchmark  │
       │  e sicuro)│     │ e offline)│     │ verificati)│
       └───────────┘     └───────────┘     └────────────┘
```

- **`J-COR`**: invariato; orchestra il contesto senza conoscere dettagli di `llama.cpp`, `Ollama` o server PC.
- **`J-MOD`**: registra i modelli locali GGUF come `AdapterType.LOCAL_GGUF` accanto a `LOCAL_STUB`, `OLLAMA` e `OPENAI_COMPAT`.
- **`J-THK`**: mantiene la separazione `<DATI_MEMORIA>` vs istruzioni e applica il template chat dichiarato nei metadati GGUF del modello.
- **`J-MEM`**: continua a persistere conversazioni e memorie con provenienza `J-MOD:LOCAL_GGUF (<modelId>)` anche offline.
- **`J-CGF`**: aggiorna una capacità solo dopo l'esecuzione della suite benchmark locale e la registrazione dei punteggi.
- **`J-GOV`**: introduce/applica il controllo sul permesso per il **download di file modello** (rete esterna, dimensione, licenza accettata) e sul **budget risorse**. Nessuna regola immutabile viene modificata.

---

## 5. Interfaccia astratta del Neural Core (mobile + futuri nodi PC)

Per consentire in futuro di sostituire o affiancare il motore locale Android con modelli PC (o una futura rete neurale JANUS proprietaria) **senza modificare `J-COR`**:

```kotlin
enum class ComputeBackend { CPU, GPU_OPENCL, GPU_VULKAN, NPU_HEXAGON, REMOTE_NODE }

data class NeuralCoreCapabilities(
    val backend: ComputeBackend,
    val maxContextTokens: Int,
    val supportsStreaming: Boolean,
    val supportsCancel: Boolean,
    val supportsKvCacheSnapshot: Boolean,
    val estimatedRamMb: Long
)

data class InferenceRequest(
    val modelId: String,
    val systemPrompt: String,
    val userPrompt: String,
    val maxTokens: Int = 512,
    val temperature: Float = 0.3f,
    val contextWindow: Int = 2048,
    val cancelSignal: () -> Boolean = { false }
)

data class InferenceStats(
    val promptTokens: Int,
    val generatedTokens: Int,
    val ttftMs: Long,          // Time To First Token
    val tokensPerSec: Double,
    val peakRamMb: Long,
    val thermalStatus: Int,
    val backendUsed: ComputeBackend
)

interface NeuralCoreEngine {
    val engineId: String
    fun capabilities(): NeuralCoreCapabilities
    fun isModelLoaded(modelId: String): Boolean
    fun loadModel(modelPath: String, config: LoadConfig): LoadResult
    fun unloadModel()
    fun generateStream(
        request: InferenceRequest,
        onToken: (String) -> Unit
    ): Pair<ModelResponse, InferenceStats>
    fun cancelCurrent()
}
```

Un `LocalNeuralModelAdapter : ModelAdapter` wrappa `NeuralCoreEngine` dentro `J-MOD`. In futuro, un `RemotePcNeuralCore` (es. via `J-NET`) implementerà la stessa interfaccia senza cambiare una riga di `J-COR`.

---

## 6. Sistema di gestione dei modelli locali (`LocalModelManager`)

1. **Storage privato:** `context.filesDir/models/<modelId>/<file>.gguf` (non nel bundle APK, non accessibile da altre app).
2. **Pre-check spazio disco (`StatFs`):** richiedere `dim_file * 1.35 + 1.5 GB` liberi prima di scaricare (margine per download parziale + temp + OS).
3. **Accettazione licenza:** ogni voce del catalogo mostra nome licenza, link ai termini e flag esplicito `licenseAcceptedAt` prima dell'avvio del download.
4. **Download sicuro e resumable:** solo **HTTPS**, con supporto header `Range` (ripresa download), file temporaneo `.part`, controllo permesso `J-GOV`.
5. **Verifica integrità SHA-256:** calcolo streaming SHA-256 sul `.part`; **solo** se combacia con l'hash atteso nel catalogo si esegue `rename` atomico a `.gguf`. In caso di mismatch il file viene eliminato e loggato in `J-OBS`.
6. **Import manuale da dispositivo (opzionale):** tramite Android Storage Access Framework (`ACTION_OPEN_DOCUMENT`), comunque soggetto a verifica estensione, dimensione e SHA-256 opzionale.
7. **Rimozione sicura:** `unloadModel()` obbligatorio prima di eliminare il file (con conferma utente e log audit `J-OBS`).
8. **Aggiornamento atomico:** il nuovo file viene scaricato e verificato in parallelo; lo swap avviene solo a verifica superata, preservando la possibilità di rollback alla versione precedente.

---

## 7. Gestione RAM, temperatura, batteria, interruzione e ripresa

- **RAM / prevenzione OOM:**
  - Prima di `loadModel()`, leggere `ActivityManager.MemoryInfo.availMem` e rifiutare il caricamento se `availMem < stimaModelloMb + 1024 MB` di margine OS.
  - Usare `mmap` per i pesi GGUF e **dimensioni batch conservative** (es. `n_batch = 128..256`, `n_ctx = 2048` di default; evitare `-b 2048` che provoca swapping su Android).
  - Un solo modello caricato per volta in memoria.
  - Gestire `ComponentCallbacks2.onTrimMemory()`: rilasciare il modello se l'app passa in background sotto pressione memoria (`TRIM_MEMORY_RUNNING_CRITICAL` / `TRIM_MEMORY_BACKGROUND`).
- **Temperatura (`PowerManager.getCurrentThermalStatus()` su API 29+):**
  - `NONE` / `LIGHT`: inferenza normale.
  - `MODERATE`: ridurre thread CPU (es. da 6 a 4) e notificare in UI.
  - `SEVERE`: limitare `maxTokens` o sospendere generazione continua con messaggio esplicito.
  - `CRITICAL`+: fermare immediatamente l'inferenza e scaricare il modello per proteggere il dispositivo.
- **Batteria (`BatteryManager`):**
  - Avvisare se batteria `< 15%` e non in carica; opzione "Solo in carica per benchmark lunghi".
- **Interruzione e ripresa dell'inferenza:**
  - Flag atomico `AtomicBoolean` controllato dal loop nativo C++ tra ogni token generato (risposta cancellabile istantaneamente senza killare il processo).
  - **Salvataggio stato conversazione:** persistere il testo parziale generato in `J-COR`/`J-MEM` con stato `INTERRUPTED`, così l'utente può premere **"Riprendi"** reinviando il prefisso già prodotto (o, in una fase successiva, ripristinando uno snapshot KV cache in `cacheDir`).
  - L'inferenza gira sempre su un `ExecutorService` / foreground worker dedicato, mai sul main thread UI.

---

## 8. Piano di benchmark obbligatorio (prima di dichiarare qualsiasi capacità)

Nessuna capacità in `J-CGF` potrà essere marcata `INTEGRATA` finché non supera i test seguenti sul **Samsung Galaxy S25 Ultra in modalità aereo (offline)**:

1. **Velocità:**
   - Time To First Token (`TTFT`, target indicativo: `< 1.5s` su prompt da 256 token).
   - Throughput generazione (`tok/s`, target indicativo: `>= 10–15 tok/s` per modello 3B `Q4_K_M` su CPU).
2. **Stabilità e memoria:**
   - Picco RAM processo (`PSS` / `availMem` residua > 1.5 GB durante 20 turni consecutivi).
   - Test di cancellazione a metà generazione (10 ripetizioni, zero leak/crash/ANR).
   - Test di caricamento/scaricamento modello (5 cicli completi).
3. **Comportamento termico e batteria:**
   - Sessione continua da 10 minuti: registrazione `thermalStatus` iniziale/finale, calo `tok/s` (throttling) e consumo `%` batteria.
4. **Qualità funzionale (set minimo riproducibile):**
   - Comprensione e produzione in italiano (5 prompt).
   - Logica/ragionamento base e matematica elementare (5 prompt).
   - Rispetto istruzioni e grounding su `<DATI_MEMORIA>` (5 prompt, zero allucinazione di fonti).
5. **Verifica offline reale:**
   - Disattivazione Wi-Fi e dati mobili → verifica riavvio app → caricamento modello locale → generazione risposta → persistenza in `J-MEM` e `J-OBS`.

---

## 9. Dipendenze, rischi principali e mitigazioni

### Nuove dipendenze previste per `0.2.0`
- **Build toolchain:** Android **NDK** (es. `r27c`/`r28b`), **CMake `3.22.1+`**, ABI target `arm64-v8a`.
- **Native:** sorgenti `llama.cpp` **pinnati a un commit verificato** (licenza `MIT`) + eventuale `KleidiAI` pinnato insieme.
- **Runtime Java/Kotlin:** nessuna libreria pesante obbligatoria (streaming HTTP via `HttpURLConnection` già presente, SHA-256 via `java.security.MessageDigest`).

### Rischi e mitigazioni
| Rischio | Impatto | Mitigazione |
|---|---|---|
| Crash `SIGILL` per flag CPU/SME errati | Alto | Pinnare commit `llama.cpp`+`KleidiAI` e validare subito con build `NEON/i8mm` baseline su S25 Ultra. |
| OOM / kill app Android | Alto | Pre-check `availMem`, `mmap`, un solo modello in RAM, `onTrimMemory()` + batch conservativi. |
| Thermal throttling prolungato | Medio | Monitor `PowerManager.thermalStatus`, limite thread dinamico e stop sicuro su `SEVERE`/`CRITICAL`. |
| Licenza modello non compatibile | Medio | Registro esplicito in `LocalModelManager` e `J-CGF`, accettazione utente prima del download. |
| Download corrotto o manomesso | Alto | Solo HTTPS, file `.part`, verifica SHA-256 obbligatoria prima della rename atomica. |
| Aumento dimensione APK / tempi build | Basso | Compilare solo `arm64-v8a` e **non** includere mai pesi modello nell'APK. |

---

## 10. Piano di implementazione proposto per `JANUS 0.2.0`

> **Gate obbligatorio Fase 0:** creare ed eseguire la verifica di un **backup completo ripristinabile delle 11 tabelle** prima di qualunque modifica strutturale al codice o allo schema DB.

1. **Fase 0 — Prerequisiti e Backup:** installazione `NDK` + `CMake` nell'ambiente di build, backup completo verificato e creazione branch di lavoro dedicato.
2. **Fase 1 — Contratto astratto & Gestore modelli:** aggiungere `NeuralCoreEngine`, `LocalModelManager` (catalogo, spazio disco, licenza, download HTTPS resumable, SHA-256, rimozione) e test unitari JVM completi.
3. **Fase 2 — Integrazione JNI `llama.cpp` (CPU baseline):** modulo nativo `arm64-v8a` con `loadModel`, `unloadModel`, `generateStream`, `cancelCurrent` e statistiche reali (`TTFT`, `tok/s`, RAM).
4. **Fase 3 — Guardrail runtime e UI:** integrazione controlli RAM/termici/batteria, pulsante Stop/Riprendi in `Interazione`, schermata gestione modelli locali in `Modelli` e integrazione con `J-GOV`/`J-OBS`.
5. **Fase 4 — Collaudo reale su Galaxy S25 Ultra:** esecuzione suite benchmark offline (modello 1.5B smoke test → 3B candidato), aggiornamento onesto di `J-CGF` con i soli punteggi realmente misurati, e pubblicazione `JANUS_AUDIT_0.2.0.md`.
6. **Fase 5 (opzionale/successiva):** valutazione backend GPU (`OpenCL`/`Vulkan`) o backend NPU (`LiteRT-LM` QNN/HTP) dietro la stessa interfaccia `NeuralCoreEngine`.
