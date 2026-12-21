# MAGJRN v0.2 — Matrice di Compatibilità dei Contratti e Verifica Avversaria

**Data:** 2026-12-21  
**Branch corrente:** `adversarial/MAGJRN-v0.2-compat-audit`  
**Baseline preservate:**  
- `fix/MAGJRN-v0.2-audit` — tag `checkpoint/phase3-baseline` (`fd02708`)  
- `hardening/MAGJRN-v0.2-contract-compat` — tag `checkpoint/phase4-hardening` (`766abca`)

Questo documento separa in modo rigoroso ciò che è stato verificato sui **sorgenti originali presenti** (`src/MAGJRN.cob`, `src/mag_posix.c`), ciò che è stato verificato **solo sul contratto ricostruito** (`tests/contract_ref/`), ciò che è stato verificato **con stub** (`tests/stubs/`), e ciò che resta **non verificato** in attesa dei quattro componenti approvati originali (`copy/MAGDEF.cpy` v0.2, `copy/MAGJRNIF.cpy` v0.1, `src/MAGTIME.cob` v0.1, `src/MAGCHK.cob` v0.1).

> **Dichiarazione esplicita:** né `tests/contract_ref/` né `tests/stubs/` sono gli originali approvati. La build rigorosa di produzione (`./scripts/build.sh --prod`) rifiuta di compilare con exit code `1` finché i quattro file originali non saranno collocati in `copy/` e `src/`.

---

## 1. Sintesi per livello e classificazione standard

Etichette ammesse (esatte):
- `verificata`
- `verificata solo sul contratto ricostruito`
- `verificata con stub`
- `non verificata`
- `non applicabile`

| Ambito / Proprietà | Stato | Evidenza / Note |
|---|---|---|
| Compilazione `src/mag_posix.c` x86-64 (`-std=c11 -Wall -Wextra -Werror`) | `verificata` | 0 warning; `C_POSIX_SUITE` `62/62 PASS` |
| Compilazione cross ARM64 `src/mag_posix.c` (`aarch64-linux-gnu-gcc`) | `verificata` | 0 warning (compilazione statica; runtime non eseguibile) |
| Esecuzione nativa Linux ARM64 | `non verificata` | Host x86-64 privo di `qemu-aarch64` o hardware ARM64 |
| Primitive POSIX `F_OFD_SETLK`, `O_NOFOLLOW\|O_CLOEXEC`, `renameat2`, fallback `link/unlink` | `verificata` | `strace` `4/4 PASS` + `C_POSIX_SUITE` `62/62 PASS` |
| Protezione self-rename / alias / symlink sorgente (`ADV-01`, `ADV-04`) | `verificata` | `ADV-01a..d` e `ADV-04` in `tests/test_mag_posix.c` |
| Rilevamento sostituzione concorrente tra `lstat` e `open` (`ADV-03`) | `verificata` | `ESTALE` reale rilevato 25 volte su 400 chiamate concorrenti (`other_err=0`) |
| Guardia anti-symlink `READ-FILE` su `.orfano` + reset `WHEN "35"` (`ADV-02`) | `verificata` | Test `ADV-02` (`RC 12 ORFANO_LETTURA`) + fix TOCTOU `MOVE "N" TO WS-EXISTS` |
| SHA-256 interno FIPS 180-4 vs `sha256sum` | `verificata` | `11/11` lunghezze di confine (`0..855000` B) |
| Rifiuto caratteri non-ASCII `0x7F`/`0x80`/`0xFF` in `JRQ-REASON` | `verificata` | `ADV-ASCII` (`RC 1` su tutti e 3 i casi) |
| Gestione directory mancante/ro, journal ro, errori `FSYNC`/`RENAME`/`UNLINK`/`CLOSE` | `verificata solo sul contratto ricostruito` | `T-ERR-01..05` e `ADV-ENV` in `tests/run_regression.py` (`78/78 PASS`) |
| Idempotenza `R` ripetuta (5x) e rollback `POST_COMMIT_ASSENTE` | `verificata solo sul contratto ricostruito` | `ADV-IDEMP` e `ADV-TX` in `tests/run_regression.py` |
| Layout binario campo-per-campo `MAGDEF` (`MOV-REC` 170B, `THR-REC` 77B) | `verificata solo sul contratto ricostruito` | `ABI_LAYOUT` (`ascii`/`ebcdic`/`sls`: `52/52 PASS` ciascuno) |
| Layout binario campo-per-campo `MAGJRNIF` (`JRQ-BLOCK` 361B, `JRS-BLOCK` 3584B/3587B) | `verificata solo sul contratto ricostruito` | `ABI_LAYOUT` (`ascii`/`ebcdic`: 3584B `SHIFT=0`; `sls`: 3587B `SHIFT=3`) |
| Compatibilità end-to-end `MAGJRN.cob` con `JRS-STOCK SIGN LEADING SEPARATE` (3587B) | `verificata solo sul contratto ricostruito` | Compilato ed eseguito in `build/alt_sls_copy/` (nessun offset fisso nascosto) |
| Warning GCC 13 `-Wstringop-overflow=` su `INITIALIZE JRS-BLOCK` | `verificata` | Codegen `cobc -C` ispezionato: `memset` esatti su `0..3583` (=3584B), falso positivo GCC 13 |
| Convenzione di chiamata ed encoding `MAGCHK` vs oracolo Python indipendente | `verificata solo sul contratto ricostruito` | `DIFF_MAGCHK`: `451/451 PASS` (tutti i byte `0x00..0xFF`, tamper, overflow, input anomali) |
| Vettori `G6` (`3471530898`) e `R7` (`0642283110`) sull'originale `src/MAGCHK.cob` v0.1 | `non verificata` | File originale `src/MAGCHK.cob` non presente nell'ambiente |
| Convenzione di chiamata, timezone, rollover e bisestili `MAGTIME` vs oracolo Python | `verificata solo sul contratto ricostruito` | `DIFF_MAGTIME`: `109/109 PASS` (Python `datetime.fromisoformat().astimezone(timezone.utc)`) |
| Compatibilità drop-in con i 4 sorgenti approvati originali | `non verificata` | 0/4 originali disponibili in workspace, upload, ZIP e Git (`origin` vuoto) |
| Compilazione ed esecuzione base con stub minimali legacy (`--stubs`) | `verificata con stub` | `./scripts/build.sh --stubs` + `T-REG-04` (`CASE1=01 CASE2=01`) |
| Test `T-REG-04` con `-fec=data` | `verificata solo sul contratto ricostruito` | `CASE1=01 CASE2=01`, 0 crash (verificato anche con `--stubs`) |
| Analisi interruzione `SIGKILL` su lock `F_OFD_SETLK` | `verificata` | Inclusa in `C_POSIX_SUITE` (`62/62 PASS`) |
| Validazione fisica su interruzione di alimentazione reale (power-loss hardware) | `non verificata` | Non eseguibile in VM Linux senza simulatore block-layer dedicato |
| Validazione UI grafica / temi / animazioni | `non applicabile` | Componente batch/libreria COBOL+C senza GUI |

---

## 2. Verifica campo-per-campo in memoria (`MAGDEF` e `MAGJRNIF`)

Eseguita tramite harness indipendente COBOL+C ([test_abi_cobol.cob](file:///home/antigravity/otryno-sys/Magazzino-cobol/tests/test_abi_cobol.cob) + [test_abi_layout.c](file:///home/antigravity/otryno-sys/Magazzino-cobol/tests/test_abi_layout.c)), con buffer pre-riempiti a `0xAA` per verificare assenza di overrun di anche 1 solo byte oltre la lunghezza dichiarata.

### 2.1 `copy/MAGDEF.cpy` (contratto ricostruito v0.2)

- **Costanti `RC-CODES` (`PIC 9(2)` DISPLAY):** `RC-OK=0` .. `RC-OPID-INVALID=18` (19 codici, 2 byte ciascuno).
- **Materiali `MAT-CONSTANTS` / `MAT-TABLE`:** `MAT-COUNT=3`, `MAT-CODE PIC X(10) OCCURS 3` (`"NITRO     "`, `"CARBOLINE "`, `"KITZINC   "`).
- **`STK-TABLE` (in memoria, mai persistita):** `STK-ENTRY OCCURS 3` con `STK-ON-HAND PIC S9(9)` (9 byte) + `STK-HAS-INIT PIC X(1)` (`88 STK-INIT-DONE VALUE "S"`).
- **`MOV-REC` (170 byte esatti + `LF` = 171 byte su `movimenti.dat`, sentinella `0xAA` al byte 170 confermata):**

| Campo | Offset (0-based) | Byte | `PIC` / `USAGE` | Segno / Encoding | Valore sentinella verificato |
|---|---:|---:|---|---|---|
| `MOV-SEQ` | 0..8 | 9 | `9(9)` DISPLAY | Unsigned ASCII | `"123456789"` |
| `MOV-OPID` | 9..44 | 36 | `X(36)` DISPLAY | ASCII UUID (trattini a 18,23,28,33 1-based) | `"aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"` |
| `MOV-TS-UTC` | 45..58 | 14 | `9(14)` DISPLAY | Unsigned ASCII `YYYYMMDDHHMMSS` | `"20261221123456"` |
| `MOV-TZ-MIN` | 59..63 | 5 | `S9(4) SIGN LEADING SEPARATE` | Segno ASCII separato (`+`/`-`) | `"-0330"` |
| `MOV-TYPE` | 64 | 1 | `X(1)` DISPLAY | ASCII (`I`/`C`/`U`/`R`) | `"R"` |
| `MOV-MAT` | 65..74 | 10 | `X(10)` DISPLAY | ASCII maiuscole/spazi | `"KITZINC   "` |
| `MOV-QTY` | 75..81 | 7 | `9(7)` DISPLAY | Unsigned ASCII | `"7654321"` |
| `MOV-DELTA` | 82..89 | 8 | `S9(7) SIGN LEADING SEPARATE` | Segno ASCII separato (`+`/`-`) | `"-0001234"` |
| `MOV-REF-SEQ` | 90..98 | 9 | `9(9)` DISPLAY | Unsigned ASCII | `"987654321"` |
| `MOV-REASON` | 99..158 | 60 | `X(60)` DISPLAY | ASCII stampabile `0x20..0x7E` | `"REASON_SENTINEL..."` |
| `MOV-CHK` | 159..168 | 10 | `9(10)` DISPLAY | Unsigned ASCII | `"3471530898"` |
| `MOV-END` | 169 | 1 | `X(1)` DISPLAY | Sentinella `#` | `"#"` |

- **`THR-REC` (77 byte esatti + `LF` = 78 byte su `soglie.dat`, sentinella `0xAA` al byte 77 confermata):**

| Campo | Offset (0-based) | Byte | `PIC` / `USAGE` | Segno / Encoding | Valore sentinella verificato |
|---|---:|---:|---|---|---|
| `THR-SEQ` | 0..8 | 9 | `9(9)` DISPLAY | Unsigned ASCII | `"111222333"` |
| `THR-OPID` | 9..44 | 36 | `X(36)` DISPLAY | ASCII UUID | `"11111111-2222-4333-8444-555555555555"` |
| `THR-TS-UTC` | 45..58 | 14 | `9(14)` DISPLAY | Unsigned ASCII `YYYYMMDDHHMMSS` | `"20260102030405"` |
| `THR-MAT` | 59..68 | 10 | `X(10)` DISPLAY | ASCII | `"NITRO     "` |
| `THR-MIN` | 69..75 | 7 | `9(7)` DISPLAY | Unsigned ASCII | `"0000420"` |
| `THR-END` | 76 | 1 | `X(1)` DISPLAY | Sentinella `#` | `"#"` |

### 2.2 `copy/MAGJRNIF.cpy` (contratto ricostruito v0.1)

Convenzione di chiamata `MAGJRN`: `CALL "MAGJRN" USING JRQ-BLOCK JRS-BLOCK` (`PROCEDURE DIVISION USING BY REFERENCE`).

- **`JRQ-BLOCK` (361 byte esatti, sentinella `0xAA` al byte 361 confermata):**

| Campo | Offset (0-based) | Byte | `PIC` / `USAGE` | Segno / Encoding | Valore sentinella verificato |
|---|---:|---:|---|---|---|
| `JRQ-FUNC` | 0 | 1 | `X(1)` DISPLAY | ASCII (`V/S/H/A/Q/R/K/U`) | `"A"` |
| `JRQ-DIR` | 1..200 | 200 | `X(200)` DISPLAY | ASCII (no `0x00`) | `"/data/dir..."` |
| `JRQ-OPID` | 201..236 | 36 | `X(36)` DISPLAY | ASCII UUID | `"ffffffff-1111-4222-8333-444444444444"` |
| `JRQ-TS-ISO` | 237..261 | 25 | `X(25)` DISPLAY | ASCII ISO-8601 | `"2026-12-21T10:20:30+01:00"` |
| `JRQ-TYPE` | 262 | 1 | `X(1)` DISPLAY | ASCII | `"C"` |
| `JRQ-MAT` | 263..272 | 10 | `X(10)` DISPLAY | ASCII | `"CARBOLINE "` |
| `JRQ-QTY` | 273..280 | 8 | `S9(7) SIGN LEADING SEPARATE` | Segno ASCII separato | `"-0000042"` |
| `JRQ-REF-SEQ` | 281..289 | 9 | `9(9)` DISPLAY | Unsigned ASCII | `"000000007"` |
| `JRQ-REASON` | 290..349 | 60 | `X(60)` DISPLAY | ASCII | `"JRQ_REASON..."` |
| `JRQ-FROM-SEQ` | 350..358 | 9 | `9(9)` DISPLAY | Unsigned ASCII | `"000000012"` |
| `JRQ-COUNT` | 359..360 | 2 | `9(2)` DISPLAY | Unsigned ASCII | `"15"` |

- **`JRS-BLOCK` (3584 byte standard / 3587 byte con `SIGN LEADING SEPARATE`):**

| Campo | Offset (3584B) | Offset (SLS 3587B) | Byte (3584 / 3587) | `PIC` / `USAGE` |
|---|---:|---:|---:|---|
| `JRS-RC` | 0..1 | 0..1 | 2 | `9(2)` DISPLAY |
| `JRS-RESULT` | 2..25 | 2..25 | 24 | `X(24)` DISPLAY |
| `JRS-DIAG` | 26..105 | 26..105 | 80 | `X(80)` DISPLAY |
| `JRS-SEQ` | 106..114 | 106..114 | 9 | `9(9)` DISPLAY |
| `JRS-COUNT` | 115..123 | 115..123 | 9 | `9(9)` DISPLAY |
| `JRS-LAST-CHK` | 124..133 | 124..133 | 10 | `9(10)` DISPLAY |
| `JRS-LAST-TS` | 134..147 | 134..147 | 14 | `9(14)` DISPLAY |
| `JRS-STOCK(1..3)` | 148..174 | 148..177 | **27 / 30** | `S9(9)` vs `S9(9) SIGN LEADING SEPARATE` `OCCURS 3` |
| `JRS-INIT(1..3)` | 175..177 | **178..180** (+3) | 3 | `X(1)` `OCCURS 3` |
| `JRS-FOUND` | 178 | **181** (+3) | 1 | `X(1)` |
| `JRS-TAIL-LEN` | 179..181 | **182..184** (+3) | 3 | `9(3)` |
| `JRS-PAGE-N` | 182..183 | **185..186** (+3) | 2 | `9(2)` |
| `JRS-PAGE(1..20)` | 184..3583 | **187..3586** (+3) | 3400 | `X(170)` `OCCURS 20` |

---

## 3. Prova risolutiva sulla questione `JRS-BLOCK` e signedness

Verificato sperimentalmente con [test_abi_layout.c](file:///home/antigravity/otryno-sys/Magazzino-cobol/tests/test_abi_layout.c) su GnuCOBOL 3.1.2.0 + GCC 13.3.0:

| Modalità compilazione | Dimensione `JRS-BLOCK` | Shift `JRS-INIT..JRS-PAGE` | `+123` (`S9(9)`) | `-123` (`S9(9)`) | `JRS-STOCK(1..3)` (101, 202, 303) | Esito |
|---|---:|---:|---|---|---|---|
| Default (`-fsign=ascii`), `S9(9)` | **3584 B** | `0` | `"000000123"` | `"00000012\x73"` (`'s'`) | `"000000101000000202000000303"` | `PASS 52/52` |
| `-fsign=ebcdic`, `S9(9)` | **3584 B** | `0` | `"00000012C"` | `"00000012L"` | `"00000010A00000020B00000030C"` | `PASS 52/52` |
| `S9(9) SIGN LEADING SEPARATE` | **3587 B** | **`+3`** | `"+000000123"` | `"-000000123"` | `"+000000101+000000202+000000303"` | `PASS 52/52` |

**Conclusioni tecniche:**
1. Con `PIC S9(9)` non separato, `-fsign=ebcdic` introduce **overpunch** (`+1→'A'`, `+2→'B'`, `+3→'C'`, `-3→'L'`), e `-fsign=ascii` codifica il segno negativo sull'ultimo byte (`-3→0x73 's'`). Qualsiasi consumer C/Python che legga `JRS-STOCK` come cifra ASCII subirebbe corruzione silenziosa su valori negativi o sotto `-fsign=ebcdic`.
2. Con `SIGN LEADING SEPARATE`, `JRS-BLOCK` cresce esattamente di **3 byte** (3584→3587) spostando `JRS-INIT..JRS-PAGE` di `+3`. Un mismatch tra chiamante e chiamato provoca uno slittamento di 3 byte su tutti i campi successivi.
3. **`MAGJRN.cob` non contiene assunzioni nascoste di offset fissi su `JRS-BLOCK`**: ricompilato ed eseguito end-to-end in `build/alt_sls_copy/` con `JRS-STOCK PIC S9(9) SIGN LEADING SEPARATE` (3587 B) ha superato l'esecuzione.
4. **Warning GCC 13 `-Wstringop-overflow=` su `INITIALIZE JRS-BLOCK`:** ispezionato il codice C generato da `cobc -C`. Le `memset` emesse coprono esattamente gli intervalli `0..1`, `2..105`, `106..174`, `175..178`, `179..183`, `184..3583` (= 3584 B). Il warning è un falso positivo noto di GCC 13 su puntatori `LINKAGE` non annotati emessi da GnuCOBOL 3.1.2.

---

## 4. Verifica differenziale indipendente (`MAGCHK` e `MAGTIME`)

Nessuna delle due verifiche riutilizza codice COBOL per calcolare l'oracolo.

### 4.1 `MAGCHK` — [harness_magchk.cob](file:///home/antigravity/otryno-sys/Magazzino-cobol/tests/harness_magchk.cob) + [test_diff_magchk.py](file:///home/antigravity/otryno-sys/Magazzino-cobol/tests/test_diff_magchk.py)
- **Provenienza oracolo:** implementazione Python pura derivata dalla specifica (`seed=5381`, `mult=257`, `mod=4294967291`, concatenazione `L-PCHK(1:10) || L-REC(1:159)`).
- **Copertura (451 vettori):** tutti i 256 valori di byte `0x00..0xFF`, confini di overflow (`4294967290`, `9999999999`, `0000000000` su `0xFF*159`), 200 record pseudo-casuali (seed fisso `20261221`, coppie `C`+`V`), catena di 20 record, tamper di 1 bit su ogni confine di campo e sentinella, input anomali (`L-FUNC` non valido, `L-PCHK`/`L-CHK` alfabetici, sentinella mancante) sotto `-fec=data`.
- **Risultato:** `DIFF_MAGCHK: TOTAL=451 PASS=451 FAIL=0`.
- **Limite residuo:** i vettori `G6` (`3471530898`) e `R7` (`0642283110`) restano `non verificata` finché non sarà disponibile l'originale `src/MAGCHK.cob` v0.1 per confermare ordine esatto di concatenazione e inclusione o meno di `#`.

### 4.2 `MAGTIME` — [harness_magtime.cob](file:///home/antigravity/otryno-sys/Magazzino-cobol/tests/harness_magtime.cob) + [test_diff_magtime.py](file:///home/antigravity/otryno-sys/Magazzino-cobol/tests/test_diff_magtime.py)
- **Provenienza oracolo:** libreria standard Python 3.12 (`datetime.fromisoformat().astimezone(timezone.utc)`) con i vincoli di dominio `MAGJRN_SPEC.md` (`AAAA-MM-GGThh:mm:ss±hh:mm`, offset `-840..+840`, anno UTC `1999..2100`).
- **Copertura (109 vettori):** fusi estremi (`+14:00`, `-14:00`, `-00:00`, `+05:45`, `+13:45`), cambi giorno/mese su tutti i 12 confini, anni bisestili e regole secolari (`2000-02-29` valido, `2100-02-29` invalido), confini anno UTC `1998→1999` e `2101→2100`, timestamp e offset malformati.
- **Risultato:** `DIFF_MAGTIME: TOTAL=109 PASS=109 FAIL=0`.

---

## 5. Difetti reali scoperti e corretti in verifica avversaria (`ADV-01..ADV-04` + TOCTOU)

| ID | Severità | File | Evidenza PRIMA della correzione | Causa & Correzione | Test DOPO la correzione |
|---|---|---|---|---|---|
| **ADV-01** | **CRITICO** | `src/mag_posix.c` | `BEFORE ADV-01a (self-rename p,p): rc=0 errno=0 exists_after=0` e `BEFORE ADV-01b (alias /dir/foo -> /dir/./foo): rc=0 errno=0 exists_after=0` | Il fallback `link/unlink` interpretava la stessa voce di directory come hardlink già creato e chiamava `unlink(csrc)`, **cancellando silenziosamente il file**. Aggiunti `split_parent_base`, `is_same_dirent` e `same_distinct_hardlink` (`st_nlink >= 2 && !is_same_dirent`); self-rename/alias/trailing-slash rifiutati con `POSIX_RC_INVAL`/`EINVAL`. | `ADV-01a..d` in `tests/test_mag_posix.c` (`PASS=62 FAIL=0`) |
| **ADV-02** | **ALTO** | `src/MAGJRN.cob` | `BEFORE ADV-02 (symlink movimenti.dat.orfano): 00\|RECUPERATO\|BACKUP=001\|...\|3598355033` | `READ-FILE` eseguiva `OPEN INPUT RDB-FILE` senza controllare `lstat`, seguendo un symlink verso un file esterno. Aggiunto `PERFORM CHECK-EXISTS-POSIX` prima di `OPEN INPUT RDB-FILE` (e `MOVE "N" TO WS-EXISTS` in `WHEN "35"` per chiudere anche il caso TOCTOU di sparizione tra `lstat` e `OPEN`). | `ADV-02` in `tests/run_regression.py` (`RC 12 ORFANO_LETTURA`, file esterno intatto) |
| **ADV-03** | **ALTO** | `src/mag_posix.c` | Revisione statica + race reale: `fstat` sovrascriveva lo struct popolato da `lstat` senza confrontare `(st_dev, st_ino)` | `MAG_SHA256_FILE` e `MAG_COMPARE_FILES` perdevano il rilevamento di sostituzione tra `lstat` e `open`. Separati `st_lstat`/`sta_lstat`/`stb_lstat` e verificato `(st_dev, st_ino)` contro `fstat` -> `ESTALE`. | Test concorrente reale senza hook in `tests/test_mag_posix.c`: `ESTALE` rilevato **25 volte** su 400 chiamate (`other_err=0`) |
| **ADV-04** | **MEDIO** | `src/mag_posix.c` | `BEFORE ADV-04 (symlink src): rc=0 errno=0 dst_created=1` | `MAG_RENAME_NOREPLACE` consentiva di rinominare un symlink come sorgente. Aggiunta verifica `lstat(csrc)`: `S_ISLNK` -> `ELOOP`, `!S_ISREG` -> `EINVAL`. | `ADV-04` in `tests/test_mag_posix.c` (`PASS=62 FAIL=0`) |

### Punti ciechi emersi nei test precedenti
- **Formattazione `ERR=` in `FAIL-POSIX`:** `WS-ERR-DISP` è `PIC -9(9)`, quindi `FUNCTION TRIM(WS-ERR-DISP)` emette zeri iniziali (`ERR=000000005`, `ERR=000000002`, `ERR=000000013`). Le asserzioni di `T-ERR-01..05` e `ADV-ENV` sono state allineate alla stringa esatta.
- **`T-ERR-03` (`MAG_POSIX_FAIL_OP=CLOSE`):** eseguendo un'operazione di scrittura `A`, il hook `CLOSE` veniva intercettato dentro `MAG_FSYNC_FILE` *prima* di raggiungere `MAG_LOCK_RELEASE`. Il test ora usa l'operazione di sola lettura `V` per esercitare realmente `LOCK_RILASCIO` e verificare l'assenza di slot zombie.
- **`READ-FILE` `WHEN "35"`:** dopo l'inserimento di `CHECK-EXISTS-POSIX` prima di `OPEN`, un file rimosso tra `lstat` e `OPEN` avrebbe lasciato `WS-EXISTS="S"` con `WS-IOLEN=0`. Aggiunto `MOVE "N" TO WS-EXISTS`.

---

## 6. Procedura di integrazione drop-in dei 4 originali

Quando i quattro componenti approvati saranno disponibili:
1. Verificare gli SHA-256 e copiarli immutati in `copy/MAGDEF.cpy`, `copy/MAGJRNIF.cpy`, `src/MAGTIME.cob`, `src/MAGCHK.cob`.
2. Eseguire `./scripts/build.sh --prod` (deve terminare con `[BUILD MODE: PROD]`).
3. Eseguire `./scripts/run_tests.sh` per ripetere tutte le 8 fasi contro i sorgenti reali (inclusi i vettori `G6`/`R7` su `src/MAGCHK.cob`).
4. Eseguire la validazione runtime su hardware o emulatore Linux ARM64 prima di autorizzare qualsiasi merge in `main`.
