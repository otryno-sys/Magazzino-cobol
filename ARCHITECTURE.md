# ARCHITECTURE — JANUS 0.1.0

## Pattern architetturale
JANUS `0.1.0` adotta un'architettura **modulare monolitica** in Kotlin su Android nativo, evitando microservizi prematuri e mantenendo netti i confini tra i sottosistemi.

## Struttura del repository
```text
/home/antigravity/janus
├── build.gradle.kts
├── settings.gradle.kts
├── gradle.properties
├── app/
│   ├── build.gradle.kts
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── res/
│       │   │   ├── drawable/ic_janus_logo.xml
│       │   │   └── values/{colors.xml, styles.xml}
│       │   └── java/com/janus/
│       │       ├── JanusApp.kt
│       │       ├── core/CognitiveCore.kt              # J-COR
│       │       ├── identity/IdentityManager.kt        # J-IDN
│       │       ├── gateway/ModelGateway.kt            # J-MOD
│       │       ├── thinking/ThinkingEngine.kt         # J-THK
│       │       ├── memory/MemoryEngine.kt             # J-MEM
│       │       ├── genome/CognitiveGenomeEngine.kt    # J-CGF
│       │       ├── research/ResearchEngine.kt         # J-RSH
│       │       ├── governance/GovernanceEngine.kt     # J-GOV
│       │       ├── evolution/EvolutionEngine.kt       # J-EVO
│       │       ├── network/NetworkManager.kt          # J-NET
│       │       ├── observability/ObservabilityEngine.kt # J-OBS
│       │       ├── security/CredentialVault.kt
│       │       ├── storage/JanusDatabase.kt
│       │       ├── model/JanusModels.kt
│       │       └── ui/{MainActivity.kt, UiKit.kt}
│       └── test/java/com/janus/JanusCoreUnitTest.kt
├── README.md
├── ARCHITECTURE.md
├── JANUS_COGNITIVE_GENOME.md
├── JANUS_GOVERNANCE.md
├── BUILD_AND_INSTALL.md
└── CHANGELOG.md
```

## Responsabilità dei moduli
| Modulo | Classe | Responsabilità |
|---|---|---|
| **J-COR** | `CognitiveCore` | Orchestrazione centrale, snapshot stato, routing interazioni |
| **J-IDN** | `IdentityManager` | Identità, principi, policy autonomia e versionamento |
| **J-MOD** | `ModelGateway` | Interfaccia `ModelAdapter` + adattatori (`LocalDiagnostic`, `Ollama`, `OpenAiCompatible`) |
| **J-THK** | `ThinkingEngine` | Costruzione prompt con separazione `<DATI_MEMORIA>` da istruzioni |
| **J-MEM** | `MemoryEngine` | Memorie tipizzate con provenienza, blocco `IDENTITY`, redazione segreti, export JSON |
| **J-CGF** | `CognitiveGenomeEngine` | Catalogo capacità, modelli sorgente, benchmark, dataset, distillazione, licenze |
| **J-RSH** | `ResearchEngine` | Ricerche, ipotesi, obiettivi, esperimenti e risultati |
| **J-GOV** | `GovernanceEngine` | Controllo indipendente di permessi, regole immutabili e approvazioni umane |
| **J-EVO** | `EvolutionEngine` | Proposte operative e strutturali (queste ultime inoltrate a `J-GOV`) |
| **J-NET** | `NetworkManager` | Registro nodi locali e predisposizione futura rete distribuita |
| **J-OBS** | `ObservabilityEngine` | Eventi strutturati, errori, latenze e audit con redazione automatica credenziali |

## Dipendenze
- **Runtime:** solo Kotlin stdlib e Android Framework API (`minSdk 26`). Zero dipendenze terze parti superflue.
- **Test:** `junit:junit:4.13.2`.

## Sicurezza e credenziali
- `android:allowBackup="false"` nel manifest per impedire l'estrazione non voluta di dati e chiavi.
- `CredentialVault` cifra le API key con `AES-256-GCM` tramite `AndroidKeyStore`.
- `CredentialVault.redactSecrets` maschera `Bearer`, `sk-`, `AIza` e coppie `api_key/token/secret` prima del salvataggio nei log (`J-OBS`) o nella memoria semantica/episodica (`J-MEM`).
