# MAGJRN Android Alpha 0.1 — Rapporto Tecnico e Guida di Verifica

**Data:** 2026-12-21  
**Branch:** `android/MAGJRN-alpha-0.1` (baseline preservata: tag `checkpoint/phase5-adversarial` su `057dea1`; branch `fix/MAGJRN-v0.2-audit`, `hardening/MAGJRN-v0.2-contract-compat`, `adversarial/MAGJRN-v0.2-compat-audit` invariati)  
**Motore COBOL & POSIX:** `src/MAGJRN.cob` e `src/mag_posix.c` **identici byte-per-byte** alla baseline Linux `057dea1` (nessun fork divergente).

> **Dichiarazione esplicita sui contratti mancanti:** i quattro componenti originali approvati (`copy/MAGDEF.cpy` v0.2, `copy/MAGJRNIF.cpy` v0.1, `src/MAGTIME.cob` v0.1, `src/MAGCHK.cob` v0.1) **non sono disponibili** nell'ambiente. Questa APK Alpha 0.1 è costruita usando le implementazioni indipendenti del contratto in `tests/contract_ref/`, dichiarate esplicitamente sia nell'intestazione dell'app che nel JSON restituito da `nativeGetEngineInfo()`. **Non viene dichiarata compatibilità drop-in con gli originali non verificati.**

---

## 1. Decisioni architetturali

| Scelta | Soluzione adottata | Motivazione |
|---|---|---|
| **Runtime COBOL su Android** | `cobc -C -free -fstatic-call` → sorgenti C collegati staticamente con `libcob.a` (GnuCOBOL 3.1.2) e `libgmp.a` (GMP 6.3.0) in un'unica `libmagjrn_engine.so` | Zero processi figli, zero `dlsym(RTLD_DEFAULT, ...)` problematici su Android, zero dipendenze esterne, dimensione totale APK **692 KB**. |
| **Bridge Android ↔ COBOL** | JNI minimale (`android/app/src/main/cpp/magjrn_jni.c`) con `pthread_mutex_t` e passaggio diretto `JRQ-BLOCK` (361 B) → `JRS-BLOCK` (3584 B) | Nessuna logica di magazzino in C; imposta `TMPDIR` sulla cache privata dell'app (`getCacheDir()`) così `libcob` non tocca `/tmp` inesistente su Android. |
| **Serializzazione e proprietà lock** | `MagJrnEngine` usa un singolo thread dedicato `"magjrn-engine"` (`Executors.newSingleThreadExecutor`) | Garantisce sia l'accesso serializzato alla `WORKING-STORAGE` statica non rientrante sia la coerenza di `pthread_self()` richiesta da `mag_posix.c` tra `K` (lock) e `U` (unlock). |
| **Livello Java puro** | `com.otryno.magjrn.core.*` e `nativebridge.*` senza alcun import `android.*` | Riutilizzabile verbatim sia su Android (API 26+) che su OpenJDK 21 per test reali JVM+JNI con `Process.destroyForcibly()` (`SIGKILL`) e `prlimit`. |
| **UI Android** | Framework puro Android (`android.app.Activity`, zero dipendenze AndroidX/terze parti) in `MainActivity.java` | APK snella, nessuna logica duplicata di magazzino: 4 tab (`Giacenze`, `Movimento`, `Storico`, `Integrità`), barra diagnostica verde/rossa e log tecnico. |
| **Storage e backup** | Directory privata interna `getFilesDir()/magjrn` (ext4/f2fs), `android:allowBackup="false"`, `android:fullBackupContent="false"` | Evita corruzioni da restore asincroni del journal e problemi di storage condiviso/SAF che non supportano `F_OFD_SETLK` né `fsync(dir)`. |
| **Allineamento pagine** | `-Wl,-z,max-page-size=16384`, `useLegacyPackaging = false`, `extractNativeLibs="false"` | Compatibile con dispositivi Android 15/16 con pagine da 16 KB (`LOAD` align `0x4000`, offset `.so` in APK `32768 = 0x8000`). |

---

## 2. Analisi di compatibilità Android / Bionic / SELinux

- **`F_OFD_SETLK` (kernel ≥ 3.15):** supportato da tutti i dispositivi Android moderni (API 26+ / arm64-v8a). `src/mag_posix.c` è compilato con **0 warning** sotto `aarch64-linux-android26-clang -std=c11 -O2 -Wall -Wextra -Werror -fPIC`.
- **`renameat2(RENAME_NOREPLACE)`:** primario e supportato su kernel Linux ARM64 con ext4/f2fs.
  - *Nota SELinux Android 10+:* su Android 10+, il dominio `untrusted_app` limita la syscall `link()` hardlink. Finché `renameat2(RENAME_NOREPLACE)` è supportato dal filesystem (normale su ext4/f2fs interni), il fallback `link/unlink` non viene invocato; su filesystem esotici/FUSE che restituiscano `ENOSYS`/`EOPNOTSUPP`, `MAG_RENAME_NOREPLACE` restituirà errore `EACCES` (fail-safe: nessuna sovrascrittura silenziosa). **Da verificare sullo smartphone reale** tramite `magjrn_android_selftest_arm64`.
- **`TMPDIR`:** configurato via `setenv("TMPDIR", getCacheDir(), 1)` prima di `cob_init(0, NULL)` per evitare accessi a `/tmp`.
- **Budget percorso `JRQ-DIR`:** `200` byte. Il percorso interno tipico `/data/user/0/com.otryno.magjrn/files/magjrn` è di **41 byte** (ampio margine).
- **Encoding numerico `JRS-STOCK`:** `MagJrnCodec.parseCobolSignedDisplay()` decodifica sia la codifica segno ASCII di default di GnuCOBOL (`'p'..'y'` = `-0..-9`) sia eventuale overpunch EBCDIC.
- **Note sul compilatore NDK:** nella compilazione di `generated/MAGJRN.c` con Clang 18 (NDK r27c) compaiono 16 warning `-Wdeprecated-non-prototype` (codice C generato da `cobc -C` 3.1.2 per chiamate `-fstatic-call` senza prototipo completo). Non riguardano `src/mag_posix.c` né `magjrn_jni.c` (entrambi compilati con **0 warning** sotto `-Werror`).
- **Dipendenza `libgmp.a` e `libcob.a` per Android API 26:** compilate senza alcuna patch dai tarball ufficiali GNU:
  - `gmp-6.3.0.tar.xz`: SHA-256 `a3c2b80201b89e68616f4ad30bc66aee4927c3ce50e33929ca819d5c43538898` (`libgmp.a` 1.3 MB)
  - `gnucobol-3.1.2.tar.xz`: SHA-256 `597005d71fd7d65b90cbe42bbfecd5a9ec0445388639404662e70d53ddf22574` (`libcob.a` 634 KB, `--without-db --without-curses --without-xml2 --without-json --disable-nls`)

---

## 3. Artefatti prodotti e verifica binaria

| Artefatto | Dimensione | SHA-256 |
|---|---:|---|
| `android/dist/MAGJRN-Android-Alpha-0.1-arm64-v8a.apk` | **692 KB** | `19dec3d8e332d6d837db1c2981bd7658175ec3a2ca89bce64876734cf7a83a11` |
| `lib/arm64-v8a/libmagjrn_engine.so` (dentro APK) | **653 KB** | `d73cba7c2e4b8a7db3d7cb68231b2125710c763ca3dcab542c16e37e1066a4d1` |
| `android/dist/magjrn_android_selftest_arm64` | **698 KB** | `c64551cbca26b2d208da7c86ea48f7c327bb67c68bd8f5df69e2e6c14e9271fa` |
| `src/MAGJRN.cob` (invariato da `057dea1`) | 115 KB | `a1c032b6160ad3e91a3d729fbef3d438eef5944b56549a22fed67a11ce95238b` |
| `src/mag_posix.c` (invariato da `057dea1`) | 44 KB | `2d0dd8ced92d0ebbc260c2f11b09c201fc570f7afa7a829766045c7503543933` |
| `android/app/src/main/cpp/magjrn_jni.c` | — | `ee61255d7e58a0bd1b8190d3f075f14802dc660c49e0ee2281537ed5ee60530b` |
| `android/app/src/main/java/com/otryno/magjrn/core/MagJrnCodec.java` | — | `1f96cef002a2160033c00ff8bf4b10ea6cd0bfd795d8b5b1941c311921abc69e` |
| `android/app/src/main/java/com/otryno/magjrn/core/MagJrnEngine.java` | — | `f15f476f8a360ac46d6a911ed7a12ecd83df43b0388fa6fe01c3209b59af6479` |
| `android/app/src/main/java/com/otryno/magjrn/ui/MainActivity.java` | — | `26239706bcade318cb4e71743b3b5de20d386fa49ab27de9ad61035baecedea5` |

**Controlli verificati sull'APK:**
- `zipalign -c -v 4`: **Verification succesful** (`lib/arm64-v8a/libmagjrn_engine.so` a offset `32768 = 0x8000`, non compressa).
- `apksigner verify --verbose`: **Verified using v2 scheme (APK Signature Scheme v2): true** (chiave Android Debug SHA-256 `fc51edabd52f4a5b9b18134e6eeae948f2425d001606c9f276e317e17e8655a5`).
- `aapt2 dump badging`: `package='com.otryno.magjrn'`, `versionName='0.1-alpha'`, `minSdkVersion='26'`, `targetSdkVersion='35'`, `native-code='arm64-v8a'`, `launchable-activity='com.otryno.magjrn.ui.MainActivity'`.
- `llvm-readelf`: `ELF64`, `little endian`, `AArch64`, `LOAD` align **`0x4000` (16 KB)**, `GNU_RELRO`, `GNU_STACK RW`, zero `TEXTREL`.
- `DT_NEEDED`: **solo** `[libm.so, libdl.so, liblog.so, libc.so]`.
- `llvm-nm -D`: esportati `Java_com_otryno_magjrn_nativebridge_MagJrnNative_{nativeInit,nativeCall,nativeGetEngineInfo}`, `MAGJRN`, `MAGTIME`, `MAGCHK`, `MAG_LOCK_ACQUIRE`, `cob_init`.

---

## 4. Matrice rigorosa dei test (5 categorie distinte)

### 4.1 Test Linux x86-64 (baseline invariata)
- Comando: `./scripts/run_tests.sh`
- Stato: **ESEGUITO — PASS (8/8 stadi, 0 regressioni)**
  - `CHECK 0/8` guardia `--prod`: **PASS**
  - `TEST 1/8` `C_POSIX_SUITE`: **`PASS=62 FAIL=0`** (`ADV-03`: 3 `ESTALE` reali / `other_err=0`)
  - `TEST 2/8` `strace`: **4/4 PASS**
  - `TEST 3/8` `ABI_LAYOUT`: `ascii` (`3584B`, `52/52`), `ebcdic` (`3584B`, `52/52`), `sls` (`3587B`, `52/52`), `MAGJRN.cob` end-to-end `3587B` **PASS**
  - `TEST 4/8` Oracoli differenziali: `DIFF_MAGCHK` **`451/451 PASS`**, `DIFF_MAGTIME` **`109/109 PASS`**
  - `TEST 5/8` `CONTRACT_COMPAT`: **`PASS=0031 FAIL=0000`**
  - `TEST 6/8` `T-REG-04 (-fec=data)`: **PASS**
  - `TEST 7/8` `run_regression.py`: **`TOTAL=78 PASS=78 FAIL=0`**
  - `TEST 8/8` `--stubs` + `T-REG-04`: **PASS**

### 4.2 Test Linux ARM64 via `qemu-aarch64-static`
- Comando: `./scripts/test_arm64_qemu.sh`
- Stato: **ESEGUITO — PASS**
  - `C_POSIX_SUITE` (binario ELF AArch64): **`PASS=62 FAIL=0`** (`ADV-03` ha rilevato **68 `ESTALE`** reali su 400 chiamate concorrenti, `other_err=0`).
  - `ANDROID_SELFTEST` (binario ELF AArch64 con `libcob.a` + `libgmp.a` statiche): **`PASS=15 FAIL=0`** (`V, A I/C/U/R, duplicate, S stock=110, H, Q, K, U, coda parziale RC 11 -> R -> V RC 00`).

### 4.3 Test di compilazione Android ARM64 + integrazione reale Host JVM/JNI
- Compilazione NDK/Gradle: `./scripts/build_android_apk.sh` — **ESEGUITO — PASS** (APK firmata e verificata, `mag_posix.c` 0 warning su Bionic API 26, `magjrn_android_selftest_arm64` compilato).
- Suite integrazione JVM + JNI + GnuCOBOL: `./scripts/test_android_host_jni.sh` — **ESEGUITO — `PASS=27 FAIL=0`**
  - Tutte le 8 operazioni (`V`, `S`, `H`, `A` con `I/C/U/R`, `Q`, `K`, `U`), idempotenza cross-TZ + uppercase, conflitto OPID (`RC 6`), giacenza insufficiente (`RC 4`), paginazione `H` (`20 + 5 = 25`).
  - Concorrenza: 8 thread Java su un singolo `MagJrnEngine` (serializzati, 33 record integri) e contesa cross-JVM (`RC 13 LOCK_OCCUPATO`).
  - Persistenza tra 2 processi JVM distinti.
  - Force-stop `SIGKILL` (`Process.destroyForcibly()`) con lock `K` attivo (rilascio automatico da kernel) e durante raffica di append (`cnt=13`, coerente).
  - Crash + riavvio su **10/10 hook FI** (`P01, P02, B01, B03, B04, C01, C02, C04, R01, R02`).
  - Corruzione bitflip (`RC 10`), coda parziale reale (`V=11 -> R=0 -> V=0`), spazzatura non numerica in coda (`RC 10 CODA_NON_VALIDA`).
  - Permessi: directory read-only (`RC 12 ERR=000000013`), `movimenti.dat` read-only (`V=0`, `A=12`).
  - Errori scrittura / storage pieno: `FSYNC_FILE` (`RC 12`), `FSYNC_DIR` (`RC 12`), `RENAME_REPLACE` (`RC 12`), e **limite OS reale `prlimit --fsize=100`** (`RC 12 SCRITTURA_FALLITA`, mai falso `OK`).

### 4.4 Test su emulatore Android
- Stato: **NON ESEGUITI** — questo ambiente VM non espone `/dev/kvm` (`ls: cannot access '/dev/kvm': No such file or directory`), quindi un emulatore Android accelerato non è avviabile.

### 4.5 Test su smartphone Android ARM64 reale
- Stato: **NON ESEGUITI** — nessun dispositivo fisico collegato via USB/ADB a questa VM remota.
- Kit pronto per esecuzione immediata: `android/dist/MAGJRN-Android-Alpha-0.1-arm64-v8a.apk`, `android/dist/magjrn_android_selftest_arm64`, e `scripts/android_device_test.sh`.

---

## 5. Come riprodurre la build

```bash
# Requisiti: Android SDK (platform 35, build-tools 35.0.0, NDK 27.2.12479018, CMake 3.22.1),
#            Gradle 8.8, OpenJDK 21, GnuCOBOL 3.1.2 (host), gcc/aarch64-linux-gnu-gcc, qemu-user-static
./scripts/build_android_apk.sh            # usa tests/contract_ref/ se mancano i 4 originali
./scripts/build_android_apk.sh --prod     # rifiuta se mancano i 4 originali in copy/ e src/
./scripts/test_android_host_jni.sh        # suite reale JVM + JNI + GnuCOBOL (27 test)
./scripts/test_arm64_qemu.sh              # suite Linux ARM64 via qemu-aarch64-static
./scripts/run_tests.sh                    # regressione Linux x86-64 (8 stadi)
```

---

## 6. Guida di installazione e checklist test manuale su smartphone ARM64

Collegare lo smartphone Android (API 26+, `arm64-v8a`) con Debug USB attivo ed eseguire:

```bash
./scripts/android_device_test.sh
```

Checklist manuale sull'app **MAGJRN Alpha 0.1**:
1. **Avvio:** verificare banner giallo `CONTRACT_REF (non originali approvati)`, barra verde `RC=00 (OK)` e log `ENGINE INIT OK` con `abi: android-arm64-v8a`.
2. **Inizializza (`I`):** tab *Movimento* → `Init (I)` → `NITRO`, quantità `100` → eseguire (`RC=00 SCRITTO`).
3. **Carico (`C`) e Scarico (`U`):** caricare `25`, scaricare `10`, verificare in *Giacenze* `NITRO = 115`.
4. **Rettifica (`R`):** rettificare `-5` con `SEQ riferimento = 2`, verificare `NITRO = 110`.
5. **Idempotenza:** premere `Riusa ultimo` → eseguire nuovamente (`RC=00 DUPLICATO_IDENTICO`, giacenza invariata).
6. **Conflitto OPID:** cambiare tipo/quantità mantenendo lo stesso OPID → verificare barra rossa `RC=06 OPID_CONFLICT`.
7. **Storico (`H`):** verificare elenco paginato dei movimenti con timestamp UTC, delta e checksum.
8. **Lock (`K`/`U`):** tab *Integrità* → `Acquisisci Lock (K)` → `Rilascia Lock (U)`.
9. **Persistenza & force-stop:** forzare arresto (`adb shell am force-stop com.otryno.magjrn` o dalle impostazioni Android), riaprire l'app e verificare `NITRO = 110` e `Verifica (V)` = `RC=00`.
10. **Verifica `adb shell`:** controllare l'output di `magjrn_android_selftest_arm64` (`PASS=15 FAIL=0`) e assenza di errori SELinux (`adb logcat -d | grep avc`).

---

## 7. Limiti residui e prossimi passi consigliati

1. Integrare i 4 componenti originali approvati (`copy/MAGDEF.cpy`, `copy/MAGJRNIF.cpy`, `src/MAGTIME.cob`, `src/MAGCHK.cob`) e ricostruire con `./scripts/build_android_apk.sh --prod`.
2. Eseguire `./scripts/android_device_test.sh` e la checklist manuale su almeno uno smartphone ARM64 reale (preferibilmente Android 14/15/16) verificando `renameat2(RENAME_NOREPLACE)`, SELinux e `fsync`.
3. Per una eventuale Beta: firmare con keystore release dedicato, aggiungere test strumentati Espresso/AndroidJUnit su dispositivo reale e silenziare i warning `-Wdeprecated-non-prototype` sui file C generati da `cobc -C` (o passare a GnuCOBOL 3.2+).
