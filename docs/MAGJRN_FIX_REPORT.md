# MAGJRN v0.2 — Rapporto di Correzione e Validazione (Fase 2)

**Data:** 2026-12-21  
**Branch Git:** `fix/MAGJRN-v0.2-audit` (nessun push su `main`, nessuna integrazione in `main`)  
**Riferimento audit:** `docs/AUDIT_MAGJRN_v0.2.md`  
**Esito validazione Fase 2:** **TUTTI I DIFETTI CRITICI E ALTI RISOLTI E VERIFICATI** (resta la verifica finale contro i 4 componenti approvati reali quando saranno caricati in `copy/` e `src/`).

---

## 1. Difetti corretti

| ID | Gravità | File modificati | Sintesi della correzione e motivazione |
|---|---|---|---|
| **AUD-01** | **CRITICO** | `src/MAGJRN.cob` (`RECOVER-COMMITTED`) | Rimosso il ramo che chiamava `CLEANUP-TEMPS-AND-MANIFEST` con `WS-RC = 12` e forzava poi `RC-OK` (`BACKUP_DA_ARCHIVIARE`). In caso di fallimento di `ARCHIVE-FILE`, `RECOVER-COMMITTED` ora esce restituendo `RC-IO-ERROR` (12), preservando intatti sia `movimenti.dat.prerecupero` sia il manifest `COMMITTED`. Un successivo retry `R` completa l'archiviazione in `.001` senza duplicazioni, rimuove `.rec.tx` e sblocca le operazioni. |
| **AUD-02** | **ALTO** | `src/MAGJRN.cob` (`WS-BKT-PATH`, `BUILD-PATHS`, `BACKUP-WRITE`, `CLEANUP-TEMPS-AND-MANIFEST`) | Resa atomica `BACKUP-WRITE` in 7 passi tramite file temporaneo esclusivo `movimenti.dat.prerecupero.tmp`: scrittura -> chiusura -> `fsync` file -> confronto byte-per-byte (`MAG_COMPARE_FILES`) + `SHA-256` (`MAG_SHA256_FILE`) -> installazione atomica `MAG_RENAME_NOREPLACE` -> `fsync(dir)` -> `VERIFY-BACKUP-EXACT`. Aggiunti ganci FI `B03`, `B04`, `B04A`, `B04B`, `B05`. Nessun backup troncato può mai essere visibile come `.prerecupero` o archiviato come `.prerecupero.001`. |
| **AUD-03** | **ALTO** | `src/mag_posix.c` (`same_regular_inode`, `MAG_RENAME_NOREPLACE`) | Reso idempotente il fallback `link/unlink` (e la ripresa dopo crash post-`link` anche tramite `renameat2`): su `EEXIST`, verifica tramite `lstat` che sorgente e destinazione siano entrambi file regolari con identico `(st_dev, st_ino)`. Solo in tal caso completa `fsync(dst_dir) -> unlink(csrc) -> fsync(src_dir)` e ritorna `POSIX_RC_OK`. Se inode diversi, restituisce `POSIX_RC_EXISTS` (`EEXIST`) senza sovrascrivere; se sorgente assente, restituisce `POSIX_RC_IOERR` (`ENOENT`) senza assumere completamento. |
| **AUD-04** | **ALTO** | `src/MAGJRN.cob` (`PARSE-ONE-BLOCK`) | Validati `NOT NUMERIC` e i limiti (`1..170` su `WS-LEN3`, `1..32000` su `WS-LEN9`) **prima** del `MOVE` verso `WS-DLEN` (`PIC 9(6)`), eliminando il troncamento delle 3 cifre più significative (`001000005` -> `000005`). |
| **AUD-05** | **ALTO** | `src/MAGJRN.cob` (`RECOVER-COMMITTING`, `RECOVER-PREPARED`, `RECOVER-ROLLING-BACK`) | Dopo `PERFORM SCAN-ALT` su `.prerecupero`, aggiunta verifica esplicita di `WS-RC = RC-JOURNAL-PARTIAL`, `WS-NREC = WS-REC-N`, `WS-TAIL-LEN = WS-REC-TAIL` e `WS-LAST-CHK = WS-REC-CHK`. Un backup incompleto, corrotto, con checksum errato o illeggibile produce sempre `RC-INTEGRITY` (`ROLLBACK_BACKUP_CORROTTO`) senza mai forzare `RC-OK`. |
| **AUD-06** | **MEDIO** | `src/mag_posix.c` (`MAG_RENAME_NOREPLACE`) | Sincronizzate entrambe le directory padre (`dirname(cdst)` e `dirname(csrc)`) quando distinte nel fallback `link/unlink`; aggiunto `errno == EOPNOTSUPP` tra le condizioni di fallback di `renameat2`. |
| **AUD-07** | **MEDIO** | `src/MAGJRN.cob` (`CHECK-TRACES`) | Esteso il controllo tracce a `movimenti.dat.prerecupero.tmp`, `movimenti.dat.rec.tx.tmp` e `movimenti.dat.orfano.001..999`. |
| **AUD-08** | **MEDIO** | `src/MAGJRN.cob` (`PARSE-ONE-BLOCK`) | Rimossa la restrizione ASCII stampabile sul payload dei blocchi `#ORFANO` (già delimitati da `LEN=<3>` e `\n#FINE\n`), rendendo il parser coerente con `TX-FRAG` binario `0x00..0xFF`. |
| **AUD-09** | **MEDIO** | `src/MAGJRN.cob` (`DO-HISTORY`, `DO-QUERY`) | Spostato `PERFORM MANIFEST-LOAD` in testa a `DO-HISTORY` e `DO-QUERY` per rispettare `MAGJRN_SPEC.md` §3.3 (`MANIFEST_CORROTTO` prioritario). |
| **AUD-10** | **MEDIO** | `src/mag_posix.c` (`MAG_FSYNC_FILE`) | Aggiunta verifica di corrispondenza `(st_dev, st_ino)` tra `lstat` pre-open e `fstat(fd)`, e ri-verifica `lstat` post-`fsync` (`ESTALE` in caso di sostituzione concorrente). |
| **AUD-11** | **BASSO** | `docs/MAGJRN_SPEC.md` | Documentati i limiti reali di `verify_not_mutated` (granularità tick coarse Linux) e l'asimmetria di `MAG_COMPARE_FILES` per `exp_len >= 0`. |
| **AUD-12** | **BASSO** | `src/MAGJRN.cob` (`ARCHIVE-FILE`) | Differenziato il prefisso diagnostico `ORFANO=NNN` rispetto a `BACKUP=NNN`. |

---

## 2. Struttura del repository e separazione stub

- `src/MAGJRN.cob`, `src/mag_posix.c`: sorgenti di produzione corretti.
- `copy/README.md`: documenta i 4 componenti approvati attesi (`copy/MAGDEF.cpy` v0.2, `copy/MAGJRNIF.cpy` v0.1, `src/MAGTIME.cob` v0.1, `src/MAGCHK.cob` v0.1), non modificati e da inserire nelle rispettive posizioni.
- `tests/stubs/`: stub sintetici **separati** e marcati `SYNTHETIC TEST STUB — NOT APPROVED PRODUCTION MODULE`, usati solo quando i 4 componenti reali non sono presenti.
- `tests/test_mag_posix.c`, `tests/TESTJRN.cob`, `tests/test_reg04.cob`, `tests/run_regression.py`: suite automatica completa.
- `scripts/build.sh`, `scripts/run_tests.sh`: script automatici di compilazione e regressione.
- `docs/`: specifica, changelog, guida build, piano test, rapporto di audit (`AUDIT_MAGJRN_v0.2.md`) e presente rapporto (`MAGJRN_FIX_REPORT.md`).

---

## 3. Risultati della validazione (`./scripts/run_tests.sh`)

### 3.1 Compilazione

| Target | Compilatore / Flag | Esito | Warning |
|---|---|---|---|
| `src/mag_posix.c` (x86-64 prod) | `gcc 13.3.0 -std=c11 -O2 -Wall -Wextra -Werror -pthread -fPIC` | **PASS** | 0 |
| `src/mag_posix.c` (x86-64 test) | `gcc 13.3.0 -std=c11 -O0 -g -Wall -Wextra -Werror -DMAG_POSIX_TEST_HOOKS` | **PASS** | 0 |
| `src/mag_posix.c` (ARM64 prod) | `aarch64-linux-gnu-gcc 13.3.0 -std=c11 -O2 -Wall -Wextra -Werror` | **PASS** | 0 |
| `src/mag_posix.c` (ARM64 test) | `aarch64-linux-gnu-gcc 13.3.0 -std=c11 -O0 -g -Wall -Wextra -Werror -DMAG_POSIX_TEST_HOOKS` | **PASS** | 0 |
| `src/MAGJRN.cob` (prod, con `tests/stubs/`) | `cobc 3.1.2.0 -c -free -Wall -O2` | **PASS** | 0 warning COBOL |
| `src/MAGJRN.cob` (FI + `-fec=data`, con `tests/stubs/`) | `cobc 3.1.2.0 -c -free -Wall -g -fec=data -DTEST-HOOKS` | **PASS** | 0 warning COBOL |

### 3.2 Test eseguiti e superati

| Suite / Categoria | Eseguiti | Superati | Falliti | Note |
|---|---:|---:|---:|---|
| C/POSIX (`tests/test_mag_posix.c`: SHA-256 NIST, `F_OFD_SETLK` multi-thread/multi-processo/`SIGKILL`, 16 slot, symlink, `MAG_FSYNC_FILE`, `AUD-03` tutti i casi, `AUD-06` cross-dir, `AUD-10`, `MAG_COMPARE_FILES`) | 56 | **56** | 0 | Exit 0 |
| Verifica `strace` (`F_OFD_SETLK`, `O_RDWR\|O_NOFOLLOW\|O_CLOEXEC`, `renameat2(RENAME_NOREPLACE)`, fallback cross-dir `link/unlink`) | 4 | **4** | 0 | Tutte le syscall confermate |
| `T-REG-04` (`tests/test_reg04.cob` compilato con `-fec=data`) | 2 | **2** | 0 | `CASE1=01`, `CASE2=01`, 0 crash |
| Regressione COBOL (`tests/run_regression.py`: `T-REG-01/02/03/05/06`, `AUD-01`, `AUD-02` `B03/B04/B04A/B04B/B05`, `AUD-04` 10 casi, `AUD-05` 5 casi backup, `AUD-07/08/09`, `T-FI-M/N/O/C/R/T`, `T-FI-PROD`, `T-SHA-03/04` 11 confini vs `sha256sum`, `T-CONC` 4 processi x 25 append = 101 record) | 51 | **51** | 0 | Exit 0, `TOTAL=51 PASS=51 FAIL=0` |

### 3.3 Test non eseguibili in questo ambiente

- **Integrazione con i 4 componenti approvati reali** (`copy/MAGDEF.cpy` v0.2, `copy/MAGJRNIF.cpy` v0.1, `src/MAGTIME.cob` v0.1, `src/MAGCHK.cob` v0.1): i file non sono ancora presenti nel repository. Non appena verranno caricati, `./scripts/run_tests.sh` li selezionerà automaticamente senza modifiche agli script.
- **Esecuzione nativa ARM64 (`T-POS-05` runtime ARM64, `T-PERF` ARM64):** host x86-64 senza `qemu-aarch64` o hardware ARM64 (verificata comunque la cross-compilazione C ARM64 con 0 warning).

---

## 4. Rischi residui

1. **Verifica finale sui 4 moduli approvati reali:** finché `MAGDEF.cpy`, `MAGJRNIF.cpy`, `MAGTIME.cob` e `MAGCHK.cob` reali non vengono inseriti nel repository e ricompilati insieme a `MAGJRN.cob`, resta da confermare l'assenza di divergenze di nomi/PIC rispetto agli stub sintetici.
2. **Granularità timestamp coarse in `verify_not_mutated`:** documentata in `MAGJRN_SPEC.md` §9; mitigata dal lock obbligatorio `F_OFD_SETLK`.
3. **Esecuzione su target ARM64/Android reale:** da confermare su dispositivo target prima del rilascio finale.

---

## 5. Hash SHA-256 dei sorgenti finali

| File | SHA-256 |
|---|---|
| `src/MAGJRN.cob` | `a131c6af57ff640f3266eb388ea7df363baa75640f08207497c66df522ffd589` |
| `src/mag_posix.c` | `7dd603a454ca908881cb2aae77d19b4f99918ff361a2c99473be1897326c2dba` |

---

## 6. Commit Git risultanti (`fix/MAGJRN-v0.2-audit`)

- `7a8a369` — `chore: import MAGJRN v0.2 baseline delivery and Phase 1 audit report`
- `c10af3f` — `fix(posix): resolve AUD-03, AUD-06, AUD-10 in mag_posix.c`
- `c540652` — `fix(cobol): resolve AUD-01, AUD-02, AUD-04, AUD-05 and related audit findings in MAGJRN.cob`
- `d6fe747` — `test: add automated C/POSIX, COBOL, fault-injection, and build/regression scripts`
- *(commit successivo)* — `docs: update SPEC/CHANGELOG/BUILD and add MAGJRN_FIX_REPORT.md`
