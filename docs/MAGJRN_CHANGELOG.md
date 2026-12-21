# MAGJRN Changelog (v0.1 -> v0.2)

Versione candidata v0.2: tutte le modifiche derivano dalla revisione tecnica indipendente di `MAGJRN` v0.1.
Moduli invariati: `copy/MAGDEF.cpy` (v0.2), `copy/MAGJRNIF.cpy` (v0.1), `src/MAGTIME.cob` (v0.1), `src/MAGCHK.cob` (v0.1).

## Correzioni difetti critici e alti (P0 / P1)

- **`DEF-01` (P0):** Azzerati esplicitamente `WS-FAIL-RC`, `WS-DIAG-TXT`, `WS-NUM9` in `MAIN-PARA`; introdotto flag locale `WS-OPID-OK` in `CHECK-OPID-FORMAT` per eliminare l'avvelenamento di stato tra chiamate dopo `RC-OPID-INVALID`.
- **`DEF-02` (P1):** Introdotta normalizzazione canonica `FUNCTION LOWER-CASE` su tutti gli OPID in ingresso (`A`, `Q`), prima della scrittura su `movimenti.dat` e in `OT-TABLE` (da `movimenti.dat` e `soglie.dat`), eliminando aggiramenti di idempotenza e unicita' globale tramite maiuscole/minuscole.
- **`DEF-03` (P1):** Stato persistente del lock legato all'inode tramite `WS-LOCK-FD` e `MAG_LOCK_SAME_TARGET`: bloccate con `RC-LOCKED` (`LOCK_ALTRA_DIRECTORY` / `UNLOCK_ALTRA_DIRECTORY`) le operazioni su directory diversa con `K` attivo, supportando percorsi equivalenti e symlink di directory genitore.
- **`DEF-04` (P1):** Aggiunti controlli `NOT NUMERIC` su `JRQ-FROM-SEQ` e `JRQ-COUNT` in `DO-HISTORY` (`RC-USAGE`).
- **`DEF-05` / `DEF-07` / `DEF-08` (P0/P1):** Sostituito il recupero v0.1 e integrata in `src/MAGJRN.cob` un'unica architettura transazionale completa:
  - manifest binario a lunghezza fissa di 416 byte (`movimenti.dat.rec.tx`, `TX-FRAG` raw `0x00..0xFF`, `TX-ORIG-SHA256`, `TX-VALID-SHA256`, `TX-CHK`);
  - macchina a stati deterministica (`IDLE`, `PREPARING`, `PREPARED`, `COMMITTING`, `COMMITTED`, `ROLLING_BACK`, `ROLLED_BACK`);
  - confronto esatto byte-per-byte (`MAG_COMPARE_FILES`) + `MAG_SHA256_FILE` in tutti gli stati;
  - rollback crash-safe non distruttivo tramite `movimenti.dat.rollback.tmp` (`.prerecupero` mai consumato);
  - identificazione esatta byte-per-byte dei blocchi orfani su `.orfano` + `.orfano.001..999` (zero falsi positivi, zero duplicati anche dopo rotazione o rollback);
  - rotazione automatica oltre 32.768 byte e archiviazione immutabile via `MAG_RENAME_NOREPLACE` (stop preventivo se `.001..999` esauriti, nessuna sovrascrittura);
  - ganci di fault injection confinati a compilazione condizionale `>>IF TEST-HOOKS IS DEFINED` (senza `FUNCTION NUMVAL`).
- **`RISK-01` / `RISK-02` (P0/P1):** Creato `src/mag_posix.c` con 11 primitive POSIX pure:
  - lock `F_OFD_SETLK` obbligatorio (errore di compilazione se assente, nessun fallback `F_SETLK`, nessuna quarantena descrittori, tabella 16 slot con `pthread_mutex_t` e `pthread_equal(owner)`, `O_CLOEXEC | O_NOFOLLOW`, verifica `ESTALE`);
  - `MAG_FSYNC_FILE` con `O_RDWR | O_CLOEXEC | O_NOFOLLOW` e `MAG_FSYNC_DIR`;
  - `MAG_RENAME_NOREPLACE` con `renameat2(..., RENAME_NOREPLACE)` e fallback `link -> fsync(dir) -> unlink -> fsync(dir)`;
  - `MAG_SHA256_FILE` (FIPS 180-4 interno) e `MAG_COMPARE_FILES` con verifica anti-mutazione (`fstat` + `lstat` -> `ESTALE`).

## Correzioni medie e basse (P2 / P3)

- **`DEF-06` (P2):** In `SCAN-THRESHOLDS`: aggiunta validazione UTC su `WS-UNIT(46:14)`, controllo progressivo su coda `soglie.dat` (>= 9 byte), valorizzazione `WS-TAIL-LEN` e `FILL-STATE` in `DO-APPEND`/`DO-VERIFY` su `RC-JOURNAL-PARTIAL`.
- **`DEF-09` / `RISK-03` (P2/P3):** Rifiuto di byte `0x00` in `JRQ-DIR` (`DIR_NON_VALIDA`); diagnostica POSIX con `ERR=<errno>` con segno; controllo `FILE STATUS` su `CLOSE` di `JRN-FILE` e `THR-FILE`; rimossa variabile inutilizzata `WS-EXP-SEQ`.
- **`SPEC-01` / `SPEC-04` (P2/P3):** Aggiornate `docs/MAGJRN_SPEC.md` (inclusa procedura di recupero manuale blindata) e `docs/MAGJRN_TESTS.md` (rimosso riferimento a checksum inesistente in `T-THR-02`, aggiunti `T-REG-*`, `T-TX-*`, `T-ORF-*`, `T-ARC-*`, `T-FI-*`, `T-ERR-*`, `T-POS-*`, `T-REN-FB-*`, `T-SHA-*`).

## Correzioni Fase 2 (post-audit `AUDIT_MAGJRN_v0.2.md`)

- **`AUD-01` (CRITICO):** In `RECOVER-COMMITTED`, rimosso il forzamento a `RC-OK` in caso di fallimento di `ARCHIVE-FILE`: il manifest `COMMITTED` e `.prerecupero` restano intatti e viene restituito l'errore reale (`RC-IO-ERROR`) per consentire un retry sicuro senza blocchi silenziosi.
- **`AUD-02` (ALTO):** Resa atomica `BACKUP-WRITE` tramite file temporaneo esclusivo `movimenti.dat.prerecupero.tmp` -> `fsync` -> confronto byte-per-byte e `SHA-256` -> `MAG_RENAME_NOREPLACE` -> `fsync(dir)` -> `VERIFY-BACKUP-EXACT`, con ganci FI `B03`, `B04`, `B04A`, `B04B`, `B05`.
- **`AUD-03` / `AUD-06` (ALTO/MEDIO):** In `MAG_RENAME_NOREPLACE`, resa idempotente la ripresa post-`link` solo quando `src` e `dst` esistono entrambi come file regolari sullo stesso `(st_dev, st_ino)`; sincronizzate entrambe le directory padre se distinte; aggiunto `EOPNOTSUPP` al trigger del fallback.
- **`AUD-04` / `AUD-08` (ALTO/MEDIO):** In `PARSE-ONE-BLOCK`, validati numericamente e nei limiti `WS-LEN3` (`1..170`) e `WS-LEN9` (`1..32000`) prima della conversione in `WS-DLEN`; abilitato payload binario length-prefixed anche nei blocchi `#ORFANO` in coerenza con `TX-FRAG`.
- **`AUD-05` (ALTO):** In `RECOVER-COMMITTING`, `RECOVER-PREPARED` e `RECOVER-ROLLING-BACK`, verificati esplicitamente `WS-RC = RC-JOURNAL-PARTIAL`, `WS-NREC`, `WS-TAIL-LEN` e `WS-LAST-CHK` dopo `SCAN-ALT`.
- **`AUD-07` / `AUD-09` / `AUD-10` / `AUD-12` (MEDIO/BASSO):** Esteso `CHECK-TRACES` a `.prerecupero.tmp`, `.rec.tx.tmp` e `.orfano.001..999`; anticipato `MANIFEST-LOAD` in `DO-HISTORY` e `DO-QUERY`; aggiunta verifica `(st_dev, st_ino)` pre/post-`fsync` in `MAG_FSYNC_FILE`; differenziati i prefissi `BACKUP=` / `ORFANO=` in `ARCHIVE-FILE`.

## Hardening avversariale e compatibilita' contratti (branch `hardening/MAGJRN-v0.2-contract-compat`)

- **`HARD-01` (ALTO):** Aggiunta guardia anti-symlink/directory (`CHECK-EXISTS-POSIX`) prima di ogni `OPEN` COBOL in `SCAN-JOURNAL`, `SCAN-THRESHOLDS`, `BUILD-AND-WRITE`, `BACKUP-WRITE`, `WRITE-NEW-JOURNAL`, `ROLLBACK-WRITE-TEMP`, `MANIFEST-WRITE` e `ORPHAN-WRITE-TEMP`.
- **`HARD-02` (MEDIO):** In `ORPHAN-FIND-EXISTING`, bloccato l'incapsulamento `#PARZIALE` con `WS-O-REMAIN > 32000 OR WS-NEED > 32768` restituendo `RC-IO-ERROR` (`ORFANO_CAPACITA`).
- **Compatibilita' indipendente (`tests/contract_ref/`):** Create implementazioni indipendenti del contratto (`MAGDEF.cpy`, `MAGJRNIF.cpy`, `MAGTIME.cob` con rollover UTC/bisestili/fusi, `MAGCHK.cob` con controlli stretti) e driver `tests/test_contract_compat.cob` (`31/31 PASS`), lasciando `tests/stubs/` intatto.
- **Separazione rigorosa build (`scripts/build.sh`):** Introdotte modalita' esplicite `--prod` (nessun fallback), `--contract`, `--stubs`; confinati i file intermedi di `cobc -g` in `build/`.
- **Suite estesa (`tests/run_regression.py`):** Portata a `64/64 PASS` (matrice operazioni `A/V/S/H/Q`, `T-TX-01`, duplicato idempotente cross-timezone, `HARD-01`/`HARD-02`, `WS-REC-N=0`, `JRQ-DIR=SPACES`, `T-ORF-03`, rotazione `.orfano` con `O03`/`O04`, `T-ARC-01/02/03/05`, stress concorrenza 6 processi x 25 append = 151 record).

## Verifica avversaria e compatibilita' indipendente (branch `adversarial/MAGJRN-v0.2-compat-audit`)

- **`ADV-01` (CRITICO, `src/mag_posix.c`):** In `MAG_RENAME_NOREPLACE`, aggiunti `split_parent_base`, `is_same_dirent` e `same_distinct_hardlink` (`st_nlink >= 2 && !is_same_dirent`): bloccato il self-rename/alias (es. `/dir/foo -> /dir/./foo`) che provocava la cancellazione silenziosa del file via `unlink(csrc)`.
- **`ADV-02` (ALTO, `src/MAGJRN.cob`):** Aggiunta guardia `CHECK-EXISTS-POSIX` prima di `OPEN INPUT RDB-FILE` in `READ-FILE` per impedire di seguire symlink su `movimenti.dat.orfano`, e aggiunto `MOVE "N" TO WS-EXISTS` in `WHEN "35"` per gestire il caso TOCTOU di sparizione tra `lstat` e `OPEN`.
- **`ADV-03` (ALTO, `src/mag_posix.c`):** Separati `st_lstat`/`sta_lstat`/`stb_lstat` da `fstat` in `MAG_SHA256_FILE` e `MAG_COMPARE_FILES`, rilevando sostituzioni concorrenti tra `lstat` e `open` con `ESTALE`.
- **`ADV-04` (MEDIO, `src/mag_posix.c`):** In `MAG_RENAME_NOREPLACE`, rifiutate sorgenti symlink (`ELOOP`) e non regolari (`EINVAL`).
- **Nuove verifiche ABI e differenziali (`scripts/build.sh`, `scripts/run_tests.sh`):**
  - `tests/test_abi_cobol.cob` + `tests/test_abi_layout.c`: verifica byte-per-byte di `MAGDEF`/`MAGJRNIF`, `JRS-BLOCK` 3584B (`-fsign=ascii`/`-fsign=ebcdic`) vs 3587B (`SIGN LEADING SEPARATE`), ed esecuzione end-to-end di `MAGJRN.cob` con 3587B.
  - `tests/harness_magchk.cob` + `tests/test_diff_magchk.py`: oracolo Python indipendente (`451/451 PASS`).
  - `tests/harness_magtime.cob` + `tests/test_diff_magtime.py`: oracolo Python `datetime.fromisoformat` (`109/109 PASS`).
  - `tests/test_mag_posix.c` (`62/62 PASS`, inclusi `ADV-01a..d`, `ADV-04` e race reale `ADV-03`) e `tests/run_regression.py` (`78/78 PASS`, inclusi `INDEP_VALIDATOR`, `ADV-02`, `T-ERR-01..05` con `T-ERR-03` su `V`/`LOCK_RILASCIO`, `T-FI-B02`, `ADV-ENV`, `ADV-TX`, `ADV-IDEMP`, `ADV-ASCII`).

## MAGJRN Android Alpha 0.1 (branch `android/MAGJRN-alpha-0.1`)

- **Cross-compilazione statica ARM64 (`scripts/build_android_deps.sh`, `scripts/build_android_native.sh`):** compilati GMP 6.3.0 e GnuCOBOL 3.1.2 (`libcob.a`) senza patch per `aarch64-linux-android26` e `aarch64-linux-gnu`; sorgenti COBOL transpilati con `cobc -C -free -fstatic-call`. `src/MAGJRN.cob` e `src/mag_posix.c` invariati byte-per-byte rispetto a `057dea1` (0 warning su Android Bionic API 26 con `-Wall -Wextra -Werror`).
- **Bridge JNI & Core Java puro:** `android/app/src/main/cpp/magjrn_jni.c` (mutex globale, `TMPDIR` su `getCacheDir()`, nessuna logica business) e classi `com.otryno.magjrn.{nativebridge,core}.*` con thread singolo `"magjrn-engine"` per serializzazione e coerenza `pthread_self()` su `K`/`U`.
- **App Android Alpha 0.1 (`android/`):** UI minimale framework puro (`MainActivity.java`) con tab `Giacenze`, `Movimento`, `Storico`, `Integrità`, barra diagnostica verde/rossa, log tecnico, `allowBackup=false`, allineamento pagine 16 KB (`LOAD 0x4000`). APK prodotta: `android/dist/MAGJRN-Android-Alpha-0.1-arm64-v8a.apk` (692 KB, firmata v2, `zipalign` OK).
- **Verifiche e kit dispositivo:** `scripts/test_android_host_jni.sh` (`27/27 PASS` inclusi `SIGKILL`, 10/10 hook FI e `prlimit --fsize=100`), `scripts/test_arm64_qemu.sh` (`62/62` C/POSIX + `15/15` selftest COBOL AArch64), `scripts/android_device_test.sh` + `magjrn_android_selftest_arm64` pronti per smartphone fisico. Dettagli in `docs/ANDROID_ALPHA_0.1_REPORT.md`.

## MAGJRN Android Alpha 0.2 — Restyling «Computer 1959» (branch `ui/MAGJRN-1959-console`)

- **Motore invariato byte-per-byte:** nessuna modifica a `src/MAGJRN.cob`, `src/mag_posix.c`, `tests/contract_ref/`, `tests/stubs/`, `android/app/src/main/cpp/`, `core/` o `nativebridge/` rispetto ad Alpha 0.1 (`checkpoint/alpha-0.1` su `8f7d717`).
- **Componenti hardware custom (`ui/console/`):** introdotti `ConsolePalette`, `LampIndicatorView` (spie circolari `Canvas` con alone tenue e animazione discreta), `RegisterStripView` (bit reali `JRS-SEQ` e `JRS-RC`), `ConsolePanelView` (pannelli con rivetti e targhetta incisa), `PhysicalKeyButton` (tasti fisici `>= 48dp`) e `ConsoleSwitchRow`.
- **Nuova console `MainActivity.java` e risorse:** tema scuro IBM 7090 (`styles.xml`, `strings.xml`, `ic_launcher.xml`), edge-to-edge con `WindowInsets` (`systemBars`/`displayCutout`/`ime`), tastiera moduli 2×3, 6 schermate (`QUADRO`, `GIACENZE`, `MOVIMENTI`, `STORICO`, `INTEGRITA`, `DIAGNOSTICA`), conferme esplicite per operazioni `A` e `R`.
- **Versionamento e consegna:** `versionCode 2` (`0.2-alpha-1959`), `scripts/build_android_apk.sh` aggiornato per produrre `MAGJRN-Android-Alpha-0.2-arm64-v8a.apk` (724 KB, v2 signed, 16 KB aligned) senza sovrascrivere gli artefatti Alpha 0.1. Dettagli in `docs/ANDROID_ALPHA_0.2_UI_REPORT.md`.





