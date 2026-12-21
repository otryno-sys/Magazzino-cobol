# MAGJRN Android Alpha 0.2 — Restyling «Computer 1959» (IBM 7090 Console)

**Data:** 2026-12-21  
**Branch:** `ui/MAGJRN-1959-console` (baseline Alpha 0.1 protetta con tag `checkpoint/alpha-0.1` su `8f7d717`; nessun push, nessun merge su `main`)  
**Versione app:** `versionCode 2` · `versionName "0.2-alpha-1959"` · `application-label "MAGJRN 1959"`

> **Immutabilità del motore:** questa revisione riguarda esclusivamente il livello grafico Android (`ui/` e `res/`). `src/MAGJRN.cob`, `src/mag_posix.c`, `tests/contract_ref/`, `tests/stubs/`, `android/app/src/main/cpp/`, `core/` e `nativebridge/` risultano **identici byte-per-byte** rispetto ad Alpha 0.1 (`git diff android/MAGJRN-alpha-0.1 -- ...` vuoto, exit `0`). Resta valida la nota sui 4 originali mancanti (`CONTRACT_REF`).

---

## 1. Direzione artistica e componenti hardware personalizzati

Il restyling reinterpreta per touchscreen smartphone la console di un calcolatore IBM 7090 del 1959 — niente terminale anni '80, niente neon né gradienti moderni.

### Palette (`ConsolePalette.java`)
- **Telaio e pannelli:** nero antracite opaco `#0B0D0C`, pannelli `#141816` / `#0F1211`, smussi spazzolati `#313B36` / `#060707`, targhetta anodizzata `#252C28`.
- **Spie luminose:** verde fosforo tenue `#6FD18C` (alone discreto `#446FD18C`), ambra tungsteno `#D9A14A`, rosso allarme controllato `#D45B54`.
- **Testo ad alto contrasto:** primario `#DCE5DC`, valori/registri `#9CE0AE`, etichette tecniche `#8B9990`, secondario `#66736B`.

### Nuovi componenti custom (`android/app/src/main/java/com/otryno/magjrn/ui/console/`)
| Componente | Ruolo |
|---|---|
| `ConsolePalette.java` | Palette storica, conversione `dp()`, sfondi smussati e campi incassati (`makeRecessedField`). |
| `LampIndicatorView.java` | Spia circolare `Canvas` con ghiera metallica scura, cupola in vetro con riflesso, alone radiale tenue, 4 stati (`OFF/GREEN/AMBER/RED`), pulsazione discreta (`ValueAnimator` 1100 ms cancellata su detach) ed etichetta incisa. |
| `RegisterStripView.java` | Barra registri binari in stile IBM 7090 pilotata da valori COBOL **reali**: 8 bit bassi di `JRS-SEQ` (fosforo verde) + 4 bit di `JRS-RC` (ambra/rosso). |
| `ConsolePanelView.java` | Modulo/baia chassis con cornice smussata, 4 rivetti d'angolo e targhetta metallica (`MOD. XX · TITOLO` / tag unità). |
| `PhysicalKeyButton.java` | Tasto fisico smussato (altezza minima `48dp` touchscreen) con barra superiore di stato (`NEUTRAL/GREEN/AMBER/RED`) e prefisso codice operativo (`[V]`, `[A]`, `[R]`, `[K]`, `[U]`). |
| `ConsoleSwitchRow.java` | Selettore hardware segmentato incassato (usato per tipo `I/C/U/R` e materiale `NITRO/CARBOLINE/KITZINC`). |

### Risorse aggiornate
- `styles.xml`: tema scuro `@android:style/Theme.Material.NoActionBar`, barre di sistema `#0B0D0C`, `ConsoleDialogTheme` coerente per le finestre di conferma.
- `strings.xml`: `MAGJRN 1959`.
- `ic_launcher.xml`: icona console 1959 (telaio carbone, banca spie, registri e tasti fisici).

---

## 2. Schermate ed ergonomia smartphone

**Cornice persistente superiore + tastiera inferiore 2×3 (`>= 44dp` per tasto):**
- Intestazione incisa `MAGJRN // CONSOLE 1959` + badge `ALPHA 0.2` + avviso ambra `MODE: CONTRACT_REF · NON ORIGINALI APPROVATI`.
- `RegisterStripView` live (`REG. SEQ` + `RC`).
- Banca 5 spie di sistema: `MOTORE`, `INTEGRITA`, `BLOCCO K`, `ATTIVITA` (impulso durante chiamate COBOL), `ANOMALIA`.
- Barra diagnostica compatta (`OK` verde, `NON VERIFICATO` ambra, `ERRORE` rosso).
- Gestione completa **edge-to-edge** tramite `WindowInsets` (`systemBars`, `displayCutout`, `ime` su API 30+, fallback API 26–29) per evitare tagli su notch, gesture bar e tastiera.

**6 moduli dedicati (ZERO logica di magazzino in UI):**
1. **`MOD. 01 · QUADRO DI SISTEMA`** — stato generale, contatori (`ARTICOLI`, `INIT X/3`, `GIACENZA TOT.`, `RECORD JOURNAL`, `SEQ`, `BLOCCO K`, `LAST_CHK`), sintesi 3 articoli con spie e tasti rapidi (`[C]`, `[U]`, `[V]`, `[H]`, `[R]`).
2. **`MOD. 02 · REGISTRO GIACENZE`** — tabella tecnica leggibile (codice, descrizione, quantità monospaziata fosforo, unità `UN`, stato `ATTIVO/NO INIT/ZERO/ANOMALIA`), shortcut tocco su riga verso `MOVIMENTI`, tasti `[S] AGGIORNA` e `[V] VERIFICA`.
3. **`MOD. 03 · REGISTRAZIONE MOVIMENTI`** — selettori hardware tipo `I/C/U/R` e materiale, campi incassati `48dp` (Quantità, SEQ Rif., Causale, OPID con `NUOVO UUID`/`RIUSA ULTIMO`), **dialog di conferma esplicito prima di ogni `A` irreversibile**, pannello consultazione live *Ultime registrazioni* da `H`.
4. **`MOD. 04 · REGISTRO STORICO`** — log cronologico a schede tecniche (`#SEQ`, tipo, delta, UTC, causale, OPID, checksum) con paginazione (`Da SEQ`, `CARICA`, `<< -20`, `+20 >>`, `VAI AGLI ULTIMI 20 RECORD`).
5. **`MOD. 05 · INTEGRITA E RECUPERO`** — 3 spie inequivocabili (`OK VERIF.`, `NON VER.`, `FALLITA`), stato journal/lock/coda/checksum, comandi `[V] VERIFICA`, `[R] RECUPERO` (**con dialog di conferma**), `[Q] INTERROGA OPID` (+ spia esito), `[K] ACQUIS. LOCK`, `[U] RILASC. LOCK`.
6. **`MOD. 06 · DIAGNOSTICA MOTORE`** — metadati JNI reali (`nativeGetEngineInfo()`), directory archivio + budget byte (`XX/200 B`), dettaglio ultima operazione senza false indicazioni di successo, registro eventi console con pulizia della sola vista schermo.

---

## 3. Artefatti e hash SHA-256 (Alpha 0.1 preservata)

| Artefatto | Versione | Dimensione | SHA-256 |
|---|---|---:|---|
| `android/dist/MAGJRN-Android-Alpha-0.2-arm64-v8a.apk` | **Alpha 0.2** | **724 KB** | `2b0c9a6d901591e6e5498706a24e4b3e3b2e0aa3f8ec8b6691969e29e8016dc1` |
| `lib/arm64-v8a/libmagjrn_engine.so` (in APK 0.2) | Alpha 0.2 | 653 KB | `b8ec660713ee1fe39e96de38207915e33b243bc092131736d8126f56d3f00750` |
| `android/dist/MAGJRN-Android-Alpha-0.1-arm64-v8a.apk` | Alpha 0.1 (intatta) | 692 KB | `19dec3d8e332d6d837db1c2981bd7658175ec3a2ca89bce64876734cf7a83a11` |
| `android/dist/MAGJRN-Android-Alpha-0.1-consegna.zip` | Alpha 0.1 (intatta) | 646 KB | `06373140f70df4f9019b7f495e7faa14e8d672b3c33bb970c3d8e57111687e48` |

> *Nota tecnica su `libmagjrn_engine.so`:* l'hash binario cambia rispetto ad Alpha 0.1 esclusivamente perché `magjrn_build_meta.h` incorpora il `git_sha` del commit di build (`8f7d717` vs `057dea1`). I sorgenti `src/MAGJRN.cob`, `src/mag_posix.c`, `magjrn_jni.c`, `CMakeLists.txt`, `core/` e `nativebridge/` sono invariati byte-per-byte.

**Verifiche APK Alpha 0.2:**
- `zipalign -c -v 4`: **Verification succesful** (`libmagjrn_engine.so` non compressa a offset `65536 = 0x10000`, allineamento 16 KB).
- `apksigner verify --verbose`: **Verified using v2 scheme (APK Signature Scheme v2): true** (chiave Android Debug).
- `aapt2 dump badging`: `package='com.otryno.magjrn'`, `versionCode='2'`, `versionName='0.2-alpha-1959'`, `application-label:'MAGJRN 1959'`, `minSdkVersion='26'`, `targetSdkVersion='35'`, `native-code='arm64-v8a'`.
- `llvm-readelf`: `ELF64`, `AArch64`, `LOAD` align **`0x4000` (16 KB)**, `GNU_RELRO`, `GNU_STACK RW`, zero `TEXTREL`, `DT_NEEDED` solo `[libm.so, libdl.so, liblog.so, libc.so]`.

---

## 4. Test effettivamente eseguiti e limitazioni

| Categoria | Esito | Note |
|---|---|---|
| **Immutabilità motore (`git diff`)** | **PASS** | 0 righe modificate in `src/`, `tests/contract_ref/`, `tests/stubs/`, `cpp/`, `core/`, `nativebridge/`. |
| **Build & verifica APK Alpha 0.2** | **PASS** | `BUILD SUCCESSFUL`, `zipalign`, `apksigner` v2, `aapt2`, `llvm-readelf` OK. |
| **Test Linux ARM64 (QEMU user-mode)** | **PASS** | `C_POSIX_SUITE 62/62` (31 `ESTALE` / `other_err=0`) + `ANDROID_SELFTEST 15/15`. |
| **Test Host JVM + JNI + GnuCOBOL** | **PASS (`27/27`)** | `ANDROID_HOST_JNI SUMMARY: PASS=27 FAIL=0` (inclusi `SIGKILL`, 10/10 hook FI, `prlimit --fsize=100`). |
| **Test Linux x86-64 (`./scripts/run_tests.sh`)** | **PASS** | 8/8 stadi (0 regressioni, esito confermato prima della consegna). |
| **Verifica visiva/interattiva su emulatore Android** | **NON ESEGUITO** | `/dev/kvm` non disponibile in questa VM. |
| **Installazione e verifica visiva su smartphone reale** | **NON ESEGUITO** | Nessun dispositivo fisico collegato via ADB; APK Alpha 0.2 e pacchetto ZIP pronti per il test reale. |
