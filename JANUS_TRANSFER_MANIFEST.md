# JANUS — Transfer Manifest (`transfer/janus-0.2.0-phase2b-complete`)

- **Data preparazione:** 2026-12-24
- **Repository ufficiale di destinazione:** `https://github.com/otryno-sys/Janus` *(nessun dato ancora trasferito lì)*
- **Repository sorgente di staging (branch di trasferimento):** `https://github.com/otryno-sys/Magazzino-cobol` *(solo come branch isolato `transfer/janus-0.2.0-phase2b-complete`, senza modificare `main` né alcun file di `Magazzino-cobol`)*
- **Branch originale di sviluppo:** `feature/janus-0.2.0-mobile-neural-core`
- **Commit di partenza (baseline `0.1.1`):** `4b6b6639fc8340fb3868ece741b4895f42670dca` (`4b6b663`)
- **Ultimo commit di sviluppo Phase 2B (prima del packaging di trasferimento):** `a60d8f3`
- **Commit finale del branch di trasferimento:** vedere `git rev-parse HEAD` sul branch `transfer/janus-0.2.0-phase2b-complete` (commit che aggiunge il manifest, i documenti di piano/audit, l'APK e `SHA256SUMS`)

---

## 1. Metadati Android e APK incluso

| Parametro | Valore |
|---|---|
| `applicationId` | `com.janus.core` (`com.janus.core.debug` per build debug) |
| `compileSdk` | `35` (Android 15) |
| `minSdk` | `26` (Android 8.0) |
| `targetSdk` | `35` (Android 15) |
| `versionCode` | `2` |
| `versionName` | `0.1.1` *(da aggiornare a `0.2.0` solo al termine del collaudo su dispositivo)* |
| ABI nativa | `arm64-v8a` |
| Allineamento 16 KB | Verificato (`zipalign -c -P 16`: OK; ELF `LOAD`: `0x4000`) |
| APK incluso | `JANUS-Android-0.2.0-phase2b-debug.apk` (`31 MB`) |
| **SHA-256 APK** | `d224346a321362fef10ccb8cfde7cb470e35a59290c94d4f46fd13101273143d` |
| Firma APK | `Verifies` — APK Signature Scheme v2 (`Android Debug`, RSA 2048-bit) |

---

## 2. Componenti inclusi nel pacchetto

### Moduli architetturali JANUS (11)
- **J-COR** — `app/src/main/java/com/janus/core/CognitiveCore.kt`
- **J-IDN** — `app/src/main/java/com/janus/identity/IdentityManager.kt`
- **J-MOD** — `app/src/main/java/com/janus/gateway/ModelGateway.kt` (`LocalDiagnosticAdapter`, `OllamaAdapter`, `OpenAiCompatibleAdapter`, `EndpointPolicy`)
- **J-THK** — `app/src/main/java/com/janus/thinking/ThinkingEngine.kt`
- **J-MEM** — `app/src/main/java/com/janus/memory/MemoryEngine.kt`
- **J-CGF** — `app/src/main/java/com/janus/genome/CognitiveGenomeEngine.kt`
- **J-RSH** — `app/src/main/java/com/janus/research/ResearchEngine.kt`
- **J-GOV** — `app/src/main/java/com/janus/governance/GovernanceEngine.kt`
- **J-EVO** — `app/src/main/java/com/janus/evolution/EvolutionEngine.kt`
- **J-NET** — `app/src/main/java/com/janus/network/NetworkManager.kt`
- **J-OBS** — `app/src/main/java/com/janus/observability/ObservabilityEngine.kt`

### Sicurezza, persistenza e UI
- `app/src/main/java/com/janus/security/CredentialVault.kt` (`AndroidKeyStore` AES-256-GCM + redazione segreti)
- `app/src/main/res/xml/network_security_config.xml` (HTTP consentito solo a `localhost`, `127.0.0.1`, `10.0.2.2`)
- `app/src/main/java/com/janus/storage/JanusDatabase.kt` (SQLite v2, 11 tabelle, backup/ripristino atomico)
- `app/src/main/java/com/janus/storage/BackupCodec.kt`
- `app/src/main/java/com/janus/model/JanusModels.kt`
- `app/src/main/java/com/janus/ui/MainActivity.kt` e `UiKit.kt` (8 schermate + `WindowInsets` API 35 + logo originale `ic_janus_logo.xml`)

### Mobile Neural Core (Fase 1, Fase 2A, Fase 2B)
- `app/src/main/java/com/janus/neural/NeuralCoreEngine.kt`
- `app/src/main/java/com/janus/neural/LlamaCppEngine.kt`
- `app/src/main/java/com/janus/neural/StubNeuralCoreEngine.kt`
- `app/src/main/java/com/janus/neural/ModelRepository.kt`
- `app/src/main/java/com/janus/neural/LocalModelManager.kt` (download HTTPS resumable `.part` + verifica SHA-256 + promozione atomica)
- `app/src/main/java/com/janus/neural/LocalNeuralModelAdapter.kt` (overload streaming `generateStream`)
- `app/src/main/cpp/CMakeLists.txt` e `app/src/main/cpp/janus_llama_jni.cpp` (7 simboli JNI esportati, incluso `nativeGenerateStream` con buffer UTF-8 per caratteri accentati italiani)
- `third_party/LLAMA_CPP_PIN.txt` e `third_party/LLAMA_CPP_LICENSE.txt`

### Test e documentazione
- Unit test JVM: `JanusCoreUnitTest.kt`, `ModelGatewayHttpTest.kt`, `NeuralCoreContractTest.kt`, `LocalModelManagerTest.kt`
- Test strumentale Android ARM64 isolato: `app/src/androidTest/java/com/janus/neural/LlamaCppRuntimeInstrumentation.kt` + `app/src/androidTest/AndroidManifest.xml`
- Documenti: `README.md`, `ARCHITECTURE.md`, `JANUS_COGNITIVE_GENOME.md`, `JANUS_GOVERNANCE.md`, `BUILD_AND_INSTALL.md`, `CHANGELOG.md`, `JANUS_AUDIT_0.1.0.md`, `JANUS_AUDIT_0.1.1.md`, `JANUS_MOBILE_NEURAL_CORE_PLAN.md`, `JANUS_MOBILE_NEURAL_CORE_FEASIBILITY.md`, `JANUS_0.2.0_IMPLEMENTATION_PLAN.md`, `JANUS_PHASE1_JNI_REPORT.md`, `JANUS_PHASE1_RUNTIME_VALIDATION.md`, `JANUS_PHASE1_PRE_PHASE2_AUDIT.md`, `JANUS_PHASE2A_REPORT.md`, `JANUS_PHASE2A_STATUS.md`, `JANUS_PHASE2B_IMPLEMENTATION_PLAN.md`, `JANUS_PHASE2B_REPORT.md`

---

## 3. Dipendenze e versioni

| Componente | Versione / Commit | Licenza |
|---|---|---|
| Kotlin | `1.9.22` | Apache 2.0 |
| Android Gradle Plugin (AGP) | `8.5.2` | Apache 2.0 |
| Gradle | `8.8` | Apache 2.0 |
| OpenJDK | `21.0.13` | GPLv2 w/ CE |
| Android NDK | `28.2.13676358` | Android SDK License |
| CMake (SDK) | `3.22.1` | BSD 3-Clause |
| **`llama.cpp`** *(pinnato)* | **`5f85959287ca8e7e9bdeff2b03508be33e384010`** (`2026-12-24`) | **MIT** |
| `junit:junit` *(solo test)* | `4.13.2` | EPL-1.0 |
| `org.json:json` *(solo test)* | `20240303` | Public Domain |

> **Nota:** la directory `third_party/llama.cpp/` (5.331 file upstream) **non** è inclusa nel repository Git (ignorata in `.gitignore`). Per ricompilare `libjanus_llama.so` basta clonare quel commit esatto.

---

## 4. Stato dei test

### Test eseguiti e superati (`21/21`, `0` falliti, `0` errori)
- `JanusCoreUnitTest`: **`7/7`** (`0.071s`)
- `LocalModelManagerTest`: **`4/4`** (`0.046s`)
- `ModelGatewayHttpTest`: **`6/6`** (`0.064s`) — server HTTP mock `ServerSocket` su `127.0.0.1`
- `NeuralCoreContractTest`: **`4/4`** (`0.009s`)
- Build nativa `libjanus_llama.so` (`arm64-v8a`), 7 simboli JNI esportati, allineamento 16 KB (`zipalign -c -P 16`), firma APK v2 (`apksigner`).

### Test NON ancora eseguiti su dispositivo reale (`adb devices` vuoto)
- Installazione e avvio su **Samsung Galaxy S25 Ultra**.
- Esecuzione `LlamaCppRuntimeInstrumentation` (`T1`–`T17`).
- Download/import locale e verifica `SHA-256` on-device del modello GGUF.
- Prima inferenza reale in italiano in modalità aereo e metriche `RAM`/`PSS`/temperatura/batteria/`TTFT`/`tok/s`.
- Verifica runtime `AndroidKeyStore`, `WindowInsets` Android 15 e transazioni SQLite reali.

---

## 5. Stato effettivo del primo modello GGUF

- **Modello:** `Qwen2.5-1.5B-Instruct (Q4_K_M)` (`qwen2.5-1.5b-instruct-q4_k_m.gguf`)
- **Stato:** **NON SCARICATO** (né nel repo né nell'APK).
- **Fonte ufficiale verificata:** `https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf`
- **Dimensione esatta:** `1.117.320.736` byte (~`1.04 GiB`)
- **SHA-256 ufficiale (`lfs.oid`):** `6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e`
- **Licenza:** **`apache-2.0`**
- **`Qwen2.5-3B-Instruct Q4_K_M`:** lasciato in `PENDING_VERIFICATION`, non scaricato.

---

## 6. Istruzioni per riprendere lo sviluppo nel repository ufficiale `otryno-sys/Janus`

1. Nella nuova sessione collegata a `https://github.com/otryno-sys/Janus`, recuperare il branch `transfer/janus-0.2.0-phase2b-complete` da `https://github.com/otryno-sys/Magazzino-cobol.git`.
2. Verificare `sha256sum -c SHA256SUMS` (incluso `JANUS-Android-0.2.0-phase2b-debug.apk`).
3. Verificare la cronologia Git completa (`git log --oneline`).
4. Per ricompilare l'APK nativo, clonare il commit esatto di `llama.cpp`:
   ```bash
   mkdir -p third_party
   git clone https://github.com/ggml-org/llama.cpp.git third_party/llama.cpp
   git -C third_party/llama.cpp checkout 5f85959287ca8e7e9bdeff2b03508be33e384010
   ```
5. Eseguire `gradle testDebugUnitTest assembleDebug --no-daemon` con Android NDK `28.2.13676358` e CMake `3.22.1`.
6. **Non** dichiarare l'inferenza completata finché non viene verificata realmente in modalità aereo sul Samsung Galaxy S25 Ultra.
7. Eseguire la trascrizione verso `otryno-sys/Janus` (privato) e successivamente rimuovere il branch temporaneo di trasferimento da `Magazzino-cobol` quando confermato.
