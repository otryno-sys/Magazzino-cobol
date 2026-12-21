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
