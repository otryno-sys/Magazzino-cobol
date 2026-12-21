# MAGJRN v0.2 — Matrice di Compatibilità dei Contratti

**Data:** 2026-12-21  
**Branch:** `hardening/MAGJRN-v0.2-contract-compat` (baseline protetta: tag `checkpoint/phase3-baseline` su `fix/MAGJRN-v0.2-audit` `fd02708`)

Questo documento separa in modo esplicito ciò che è stato verificato con **sorgenti originali**, con **implementazioni indipendenti del contratto**, con **stub minimali legacy**, e ciò che resta **non verificato** finché i quattro file originali approvati non verranno caricati nel repository.

---

## 1. Modello di verifica a 4 livelli

| Livello | Descrizione | Componenti coperti | Stato |
|---|---|---|---|
| **Livello 1** | Compatibilità verificata con **sorgenti originali approvati** | `src/mag_posix.c` (x86-64 + ARM64 cross), `src/MAGJRN.cob` (analisi statica, guardie hardening) | **VERIFICATO** (`56/56` C/POSIX, `4/4` `strace`, `11/11` SHA-256 confini) |
| **Livello 2** | Compatibilità verificata con **implementazioni indipendenti del contratto** (`tests/contract_ref/`) | `MAGDEF.cpy` v0.2, `MAGJRNIF.cpy` v0.1, `MAGTIME.cob` v0.1 (ISO-8601 + UTC + rollover), `MAGCHK.cob` v0.1 (polinomiale + validazioni strette) | **VERIFICATO** (`31/31` `CONTRACT_COMPAT`, `64/64` regressione/FI/adversarial/stress, `T-REG-04` `-fec=data`) |
| **Livello 3** | Compatibilità verificata con **stub minimali legacy** (`tests/stubs/`) | `tests/stubs/*` (conservati invariati) | **VERIFICATO** (`scripts/build.sh --stubs` + `T-REG-04` PASS) |
| **Livello 4** | Aspetti **ancora non verificati** | Compatibilità drop-in con i 4 originali autentici (`copy/MAGDEF.cpy`, `copy/MAGJRNIF.cpy`, `src/MAGTIME.cob`, `src/MAGCHK.cob`), vettori `G6`/`R7` reali in `MAGCHK.cob`, esecuzione nativa ARM64 | **NON VERIFICATO** (in attesa dei 4 file originali / target ARM64) |

> **Dichiarazione esplicita:** i file in `tests/contract_ref/` e `tests/stubs/` **NON sono gli originali approvati**. La build di produzione rigorosa (`./scripts/build.sh --prod`) rifiuta di compilare con codice di uscita `1` finché tutti e quattro i file autentici non sono presenti in `copy/` e `src/`.

---

## 2. Contratti binari e di interfaccia ricostruiti

### 2.1 `copy/MAGDEF.cpy` (v0.2)

- **Costanti `RC-*` (0..18):** `RC-OK=0`, `RC-USAGE=1`, `RC-MAT-UNKNOWN=2`, `RC-QTY-INVALID=3`, `RC-INSUFFICIENT=4`, `RC-TS-INVALID=5`, `RC-OPID-CONFLICT=6`, `RC-INIT-EXISTS=7`, `RC-INIT-MISSING=8`, `RC-ADJ-INVALID=9`, `RC-INTEGRITY=10`, `RC-JOURNAL-PARTIAL=11`, `RC-IO-ERROR=12`, `RC-LOCKED=13`, `RC-THRESHOLD-BAD=14`, `RC-TS-ORDER=15`, `RC-ADJ-REF-NOTFOUND=16`, `RC-ADJ-REF-MATERIAL=17`, `RC-OPID-INVALID=18`.
- **Materiali (`MAT-COUNT = 3`):** `NITRO     `, `CARBOLINE `, `KITZINC   `.
- **Stato giacenze (`STK-TABLE`):** `STK-ON-HAND PIC S9(9)`, `STK-HAS-INIT PIC X(1)` (`88 STK-INIT-DONE VALUE "S"`), `OCCURS 3 TIMES`.
- **`MOV-REC` (170 byte esatti + LF = 171 byte su `movimenti.dat`):**

| Offset | Lunghezza | Campo | Formato / Vincolo |
|---|---:|---|---|
| 1..9 | 9 | `MOV-SEQ` | `PIC 9(9)` |
| 10..45 | 36 | `MOV-OPID` | `PIC X(36)` UUID (trattini a 18, 23, 28, 33) |
| 46..59 | 14 | `MOV-TS-UTC` | `PIC 9(14)` `YYYYMMDDHHMMSS` UTC |
| 60..64 | 5 | `MOV-TZ-MIN` | `PIC S9(4) SIGN LEADING SEPARATE` (`-0840..+0840`) |
| 65 | 1 | `MOV-TYPE` | `I` / `C` / `U` / `R` |
| 66..75 | 10 | `MOV-MAT` | `PIC X(10)` maiuscole o spazio |
| 76..82 | 7 | `MOV-QTY` | `PIC 9(7)` |
| 83..90 | 8 | `MOV-DELTA` | `PIC S9(7) SIGN LEADING SEPARATE` |
| 91..99 | 9 | `MOV-REF-SEQ` | `PIC 9(9)` |
| 100..159 | 60 | `MOV-REASON` | `PIC X(60)` ASCII `32..126` |
| 160..169 | 10 | `MOV-CHK` | `PIC 9(10)` |
| 170 | 1 | `MOV-END` | `#` |

- **`THR-REC` (77 byte esatti + LF = 78 byte su `soglie.dat`):** `THR-SEQ(9)` + `THR-OPID(36)` + `THR-TS-UTC(14)` + `THR-MAT(10)` + `THR-MIN(7)` + `THR-END("#")`.

### 2.2 `copy/MAGJRNIF.cpy` (v0.1)

- **`JRQ-BLOCK` (361 byte):** `JRQ-FUNC(1)` + `JRQ-DIR(200)` + `JRQ-OPID(36)` + `JRQ-TS-ISO(25)` + `JRQ-TYPE(1)` + `JRQ-MAT(10)` + `JRQ-QTY(8, S9(7) SIGN LEADING SEPARATE)` + `JRQ-REF-SEQ(9)` + `JRQ-REASON(60)` + `JRQ-FROM-SEQ(9)` + `JRQ-COUNT(2)`.
- **`JRS-BLOCK` (3584 byte):** `JRS-RC(2)` + `JRS-RESULT(24)` + `JRS-DIAG(80)` + `JRS-SEQ(9)` + `JRS-COUNT(9)` + `JRS-LAST-CHK(10)` + `JRS-LAST-TS(14)` + `JRS-STOCK(3 x 9 = 27)` + `JRS-INIT(3 x 1 = 3)` + `JRS-FOUND(1)` + `JRS-TAIL-LEN(3)` + `JRS-PAGE-N(2)` + `JRS-PAGE(20 x 170 = 3400)`.
  - *Nota da verificare sugli originali:* se il vero `MAGJRNIF.cpy` usasse `SIGN LEADING SEPARATE` su `JRS-STOCK`, la lunghezza di `JRS-BLOCK` sarebbe `3587` byte (non `3584`). `test_contract_compat.cob` rileverà immediatamente qualsiasi differenza.

### 2.3 `src/MAGTIME.cob` (v0.1)

- Convenzione di chiamata: `CALL "MAGTIME" USING L-ISO L-UTC L-TZ L-RC` (`X(25)`, `9(14)`, `S9(4) SIGN LEADING SEPARATE`, `9(2)`).
- Comportamento verificato in `tests/contract_ref/MAGTIME.cob`: validazione separatori ISO-8601, campi strettamente numerici, calendario gregoriano (bisestili), range offset `-840..+840`, conversione esatta `UTC = local - tz_min` con rollover avanti/indietro su giorno/mese/29 febbraio/anno, controllo anno UTC in `1999..2100`.

### 2.4 `src/MAGCHK.cob` (v0.1)

- Convenzione di chiamata: `CALL "MAGCHK" USING L-FUNC L-REC L-PCHK L-OUT L-RC` (`X(1)`, `X(170)`, `9(10)`, `9(10)`, `9(2)`).
- Polinomiale `seed=5381, mult=257, mod=4294967291` su `L-PCHK(1:10)` seguito da `L-REC(1:159)`, con verifica rigorosa di `L-FUNC` (`C`/`V`), `L-PCHK` numerico e sentinella `L-REC(170:1) = "#"`.
- *Punto da verificare sull'originale:* l'ordine esatto di concatenazione (se `MAGCHK.cob` v0.1 autentico applica `L-PCHK` come stringa ASCII o intero numerico, e se include la sentinella `#` nel checksum). Il controllo immediato sarà eseguito sui vettori `G6` (`3471530898`) e `R7` (`0642283110`) indicati in `MAGJRN_TESTS.md`.

---

## 3. Hardening applicato durante la dimostrazione di compatibilità

| ID | File | Modifica | Test di verifica |
|---|---|---|---|
| **HARD-01** | `src/MAGJRN.cob` | Guardia anti-symlink/directory (`CHECK-EXISTS-POSIX`) **prima** di ogni `OPEN` COBOL (`SCAN-JOURNAL`, `SCAN-THRESHOLDS`, `BUILD-AND-WRITE`, `BACKUP-WRITE`, `WRITE-NEW-JOURNAL`, `ROLLBACK-WRITE-TEMP`, `MANIFEST-WRITE`, `ORPHAN-WRITE-TEMP`). | `HARD-01` in `tests/run_regression.py` (`rcs=[12,12,12,12,12]`, `victim_ok=True`) |
| **HARD-02** | `src/MAGJRN.cob` | Controllo esplicito `WS-O-KIND = "P" AND (WS-O-REMAIN > 32000 OR WS-NEED > 32768)` in `ORPHAN-FIND-EXISTING` -> `RC-IO-ERROR` (`ORFANO_CAPACITA`). | `HARD-02` in `tests/run_regression.py` (`#PARZIALE LEN=000032000` troncato a 32005B -> `RC 12 ORFANO_CAPACITA`) |

---

## 4. Procedura di integrazione drop-in quando saranno disponibili i 4 originali

1. Verificare gli SHA-256 e copiare gli originali (invariati) in:
   - `copy/MAGDEF.cpy`
   - `copy/MAGJRNIF.cpy`
   - `src/MAGTIME.cob`
   - `src/MAGCHK.cob`
2. Eseguire la build rigorosa di produzione:
   ```bash
   ./scripts/build.sh --prod
   ```
3. Eseguire l'intera suite di validazione (escluderà automaticamente sia `tests/contract_ref/` che `tests/stubs/`):
   ```bash
   ./scripts/run_tests.sh
   ```
4. Controllare in particolare il banner `[BUILD MODE: PROD]`, l'esito di `build/test_contract_compat` e i vettori `G6`/`R7` contro il vero `MAGCHK.cob`.
