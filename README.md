# MAGJRN — Journal Transazionale di Magazzino (COBOL / GnuCOBOL / POSIX / Android)

> **Stato del progetto: ALPHA (in sviluppo attivo).**  
> MAGJRN non è ancora un prodotto definitivo per la produzione. Il motore COBOL/POSIX Linux è stato sottoposto ad audit indipendente, hardening e verifica avversaria; il porting Android ARM64 è alla fase sperimentale **Alpha 0.1 / Alpha 0.2**.

---

## 1. Cos'è MAGJRN e obiettivo

**MAGJRN** è il componente core di registrazione dei movimenti di magazzino basato su un principio architetturale rigoroso:

- **`movimenti.dat`** è la **fonte unica delle giacenze** (append-only, record fissi da 170 byte + `LF` = 171 byte, checksum concatenato e sentinella `#`).
- **Operazioni supportate:** `V` (verifica), `S` (stato/giacenze), `H` (storico paginato), `A` (append `I`/`C`/`U`/`R`), `Q` (query OPID idempotenza), `R` (recupero transazionale), `K` (acquisizione lock), `U` (rilascio lock).
- **Garanzie target:** integrità dei movimenti, transazioni recuperabili con manifest binario da 416 byte, backup atomico non distruttivo, archivi orfani `.orfano`/`.001..999`, lock `F_OFD_SETLK`, nessuna perdita silenziosa e nessuna falsa dichiarazione di successo.

---

## 2. Architettura

```
┌──────────────────────────────────────────────────────────┐
│  App Android (Java, pure framework API 26..35, arm64)    │
│   └─ UI Alpha 0.1 (tab)  |  UI Alpha 0.2 («1959» su      │
│      branch ui/MAGJRN-1959-console)                      │
├──────────────────────────────────────────────────────────┤
│  Core Java puro (zero import android.*)                  │
│   MagJrnCodec (361B JRQ / 3584B JRS) + MagJrnEngine      │
│   (single-thread executor "magjrn-engine")               │
├──────────────────────────────────────────────────────────┤
│  Bridge JNI minimale (magjrn_jni.c)                      │
│   mutex globale, TMPDIR -> cacheDir, zero logica biz     │
├──────────────────────────────────────────────────────────┤
│  Motore COBOL (src/MAGJRN.cob)                           │
│   cobc -C -free -fstatic-call + static libcob.a/libgmp.a │
├──────────────────────────────────────────────────────────┤
│  Primitive POSIX C (src/mag_posix.c)                     │
│   F_OFD_SETLK, O_NOFOLLOW|O_CLOEXEC, renameat2,          │
│   fallback link/unlink idempotente, SHA-256 FIPS 180-4   │
└──────────────────────────────────────────────────────────┘
```

Su Linux il motore gira direttamente compilato con GnuCOBOL 3.1.2 + GCC (x86-64 e cross ARM64). Su Android l'intero stack nativo è impacchettato in un'unica `libmagjrn_engine.so` (allineamento pagine **16 KB** `0x4000`, `DT_NEEDED` solo `{libm.so, libdl.so, liblog.so, libc.so}`).

---

## 3. Avviso importante: componenti originali vs `tests/contract_ref/`

I quattro componenti originali approvati citati nelle specifiche **non sono attualmente disponibili** nel repository:

- `copy/MAGDEF.cpy` (v0.2)
- `copy/MAGJRNIF.cpy` (v0.1)
- `src/MAGTIME.cob` (v0.1)
- `src/MAGCHK.cob` (v0.1)

Il repository include invece:
- **`tests/contract_ref/`** — implementazioni indipendenti del contratto ricostruito da specifica, usate per sviluppo, test differenziali e build sperimentali Android Alpha 0.1 / 0.2. **NON sono gli originali approvati.**
- **`tests/stubs/`** — stub minimali legacy mantenuti separati e fuori dalla build di produzione.
- La build rigorosa **`./scripts/build.sh --prod`** (e **`./scripts/build_android_apk.sh --prod`**) **rifiuta** di compilare se i quattro file originali non sono presenti in `copy/` e `src/`.

---

## 4. Struttura del repository e branch

| Directory | Contenuto |
|---|---|
| `src/` | Motore reale `MAGJRN.cob` e primitive POSIX `mag_posix.c` |
| `copy/` | Destinazione dei copybook originali approvati (attualmente solo `README.md`) |
| `android/` | Progetto Android ARM64 (Gradle, NDK/CMake, `magjrn_jni.c`, Java core e UI) |
| `tests/` | Suite C/POSIX, driver COBOL, oracoli differenziali Python, ABI layout, `contract_ref/`, `stubs/`, test JVM/JNI e selftest ARM64 |
| `scripts/` | Script di build e regressione Linux, cross-compile GMP/libcob, build APK, QEMU ARM64 e test ADB |
| `docs/` | Specifica, build, test, changelog, rapporti di audit, fix, validazione, matrice di compatibilità e report Android |

### Branch e checkpoint pubblicati

| Branch / Tag | Commit | Descrizione |
|---|---|---|
| `main` | *(HEAD)* | Baseline Linux (fasi 1–5) + Android Alpha 0.1 + questo `README.md` |
| `fix/MAGJRN-v0.2-audit` (`checkpoint/phase3-baseline`) | `fd02708` | Correzioni Fase 2 (AUD-01..AUD-12) e validazione Fase 3 |
| `hardening/MAGJRN-v0.2-contract-compat` (`checkpoint/phase4-hardening`) | `766abca` | Hardening `HARD-01`/`HARD-02`, `tests/contract_ref/`, `--prod` |
| `adversarial/MAGJRN-v0.2-compat-audit` (`checkpoint/phase5-adversarial`) | `057dea1` | Correzioni avversarie `ADV-01..ADV-04`, test ABI e differenziali |
| `android/MAGJRN-alpha-0.1` (`checkpoint/alpha-0.1`) | `8f7d717` | Porting Android ARM64 Alpha 0.1 |
| `ui/MAGJRN-1959-console` | `f22bfe6` | Restyling UI «Computer 1959» (Alpha 0.2), **tenuto separato da `main`** |

---

## 5. Versioni Android e artefatti di consegna

Gli APK binari e gli ZIP di consegna sono esclusi da Git (`.gitignore`: `android/dist/`, `*.apk`) e distribuiti tramite **GitHub Releases** del repository:

- **Android Alpha 0.1** (`versionCode 1`, `0.1-alpha`) — `MAGJRN-Android-Alpha-0.1-arm64-v8a.apk` (692 KB) + `MAGJRN-Android-Alpha-0.1-consegna.zip` (646 KB)
  - SHA-256 APK: `19dec3d8e332d6d837db1c2981bd7658175ec3a2ca89bce64876734cf7a83a11`
  - SHA-256 ZIP: `06373140f70df4f9019b7f495e7faa14e8d672b3c33bb970c3d8e57111687e48`
- **Android Alpha 0.2 — «Computer 1959»** (`versionCode 2`, `0.2-alpha-1959`, sul branch `ui/MAGJRN-1959-console`) — `MAGJRN-Android-Alpha-0.2-arm64-v8a.apk` (724 KB) + `MAGJRN-Android-Alpha-0.2-consegna.zip` (669 KB)
  - SHA-256 APK: `2b0c9a6d901591e6e5498706a24e4b3e3b2e0aa3f8ec8b6691969e29e8016dc1`
  - SHA-256 ZIP: `67a6daa3dcdd9fe951969b86fe8dd732a9c6aef13a9f43e309168dc37563fd86`

Entrambe le APK sono firmate con chiave **Android Debug** (`APK Signature Scheme v2`) esclusivamente per prove sperimentali. Nessuna chiave privata è inclusa nel repository.

---

## 6. Compilazione e test

### Linux x86-64
```bash
./scripts/build.sh --prod     # fallisce finché mancano i 4 originali
./scripts/build.sh --contract # build di sviluppo con tests/contract_ref/
./scripts/run_tests.sh        # esegue gli 8 stadi automatici di verifica
```

### Android ARM64 (API 26–35) & verifiche cross
Richiede Android SDK (platform 35, build-tools 35.0.0, NDK `27.2.12479018`, CMake `3.22.1`), Gradle 8.8, OpenJDK 21, GnuCOBOL 3.1.2, `aarch64-linux-gnu-gcc` e `qemu-user-static`:

```bash
./scripts/build_android_apk.sh       # compila GMP, libcob.a, COBOL->C e APK
./scripts/test_android_host_jni.sh   # suite integrazione JVM + JNI + GnuCOBOL
./scripts/test_arm64_qemu.sh         # test binari ELF AArch64 via qemu-aarch64-static
./scripts/android_device_test.sh     # installazione e selftest su smartphone ARM64 via ADB
```

Per i dettagli completi consultare `docs/MAGJRN_BUILD.md`, `docs/ANDROID_ALPHA_0.1_REPORT.md` e `docs/MAGJRN_COMPATIBILITY_MATRIX.md` (sul branch `ui/MAGJRN-1959-console`: `docs/ANDROID_ALPHA_0.2_UI_REPORT.md`).

---

## 7. Limitazioni note

1. **Quattro sorgenti originali approvati assenti:** la compatibilità drop-in con `MAGDEF.cpy`, `MAGJRNIF.cpy`, `MAGTIME.cob` e `MAGCHK.cob` originali (inclusi i vettori `G6`/`R7` di `MAGCHK.cob`) resta **non verificata**.
2. **Nessun test su emulatore Android né su smartphone ARM64 fisico** eseguito finora in ambiente CI/VM remoto (`/dev/kvm` non disponibile, nessun dispositivo USB collegato).
3. **Firma Debug:** le APK Alpha 0.1 e 0.2 sono firmate con chiave di debug per test sperimentali; prima di una eventuale distribuzione pubblica/Beta occorre un keystore release dedicato.
4. **SELinux Android 10+:** su filesystem ext4/f2fs interni `renameat2(RENAME_NOREPLACE)` è la via primaria; il fallback `link/unlink` può essere bloccato da SELinux su filesystem non standard (`EACCES`, fail-safe).
5. **Nessun test fisico di interruzione di alimentazione elettrica** (eseguiti invece crash del processo, `SIGKILL`, fault injection e `prlimit --fsize`).
