# Rapporto di Audit Tecnico Indipendente — MAGJRN v0.2 Candidate

**Data audit:** 2026-12-21  
**Oggetto:** Consegna `MAGJRN_v0.2_consegna.zip` (6 file candidati)  
**Repository:** `otryno-sys/Magazzino-cobol` (`/home/antigravity/otryno-sys/Magazzino-cobol`)  
**Giudizio conclusivo:** **APPROVABILE CON CORREZIONI**

---

## 1. Ambiente di audit

### 1.1 Sistema e toolchain

| Componente | Versione / Valore |
|---|---|
| OS | Ubuntu 24.04.5 LTS (`Noble Numbat`) |
| Kernel | `Linux devbox 6.18.65 #1-DevBox SMP PREEMPT_DYNAMIC x86_64` |
| Compilatore C (host) | `gcc (Ubuntu 13.3.0-6ubuntu2~24.04.1) 13.3.0` |
| Cross-compilatore ARM64 | `aarch64-linux-gnu-gcc (Ubuntu 13.3.0-6ubuntu2~24.04.2) 13.3.0` (installato durante l'audit per verifica cross-compile) |
| Compilatore COBOL | `cobc (GnuCOBOL) 3.1.2.0` (non preinstallato nella VM; installato `gnucobol3` durante l'audit) |
| Strumenti | `strace`, `sha256sum`, `unzip`, `file`, `python3` (3.12.16) |
| Esecuzione binari ARM64 | Non eseguibile nativamente (`qemu-aarch64` non presente); verificata la cross-compilazione C ARM64 |

### 1.2 Stato del repository Git e isolamento

- **Repository:** `https://github.com/otryno-sys/Magazzino-cobol.git`
- **Branch / Commit:** `## No commits yet on main` (repository remoto e locale **completamente vuoti**, 0 commit, 0 branch remoti, 0 file tracciati).
- **Impatto diretto:** i quattro componenti indicati come "già approvati" (`copy/MAGDEF.cpy` v0.2, `copy/MAGJRNIF.cpy` v0.1, `src/MAGTIME.cob` v0.1, `src/MAGCHK.cob` v0.1) **non sono presenti nel repository**. Non è stato quindi possibile verificare la compatibilità binaria/sintattica reale contro tali file originali.
- **Isolamento operativo:** lo ZIP è stato estratto in una directory di audit isolata (`scratch/audit_magjrn`); i sei file originali non sono stati modificati, non è stato effettuato alcun `git commit` né `git push`. Per poter compilare ed eseguire `src/MAGJRN.cob` (invariato) in GnuCOBOL 3.1.2 sono stati creati **stub sintetici solo nella directory di audit** (`audit_stubs/`), chiaramente distinti dalle verifiche reali nel presente rapporto.

---

## 2. Integrità della consegna

### 2.1 Archivio ZIP

- **File:** `MAGJRN_v0.2_consegna.zip`
- **Dimensione:** 39.757 byte
- **SHA-256:** `f98b890378681bab457e3e7222366e783212547efed8f24ad728895cf476e437`
- **Test integrità (`unzip -t`):** `OK` — 0 errori di decompressione, esattamente i **6 file** attesi, nessun file extra o nascosto.

### 2.2 Metrica dei sei file consegnati

| File | Byte | Righe (LF) | CRLF / CR / NUL | Newline finale | Codifica | Non-ASCII | SHA-256 |
|---|---:|---:|---:|:---:|---|---:|---|
| `src/MAGJRN.cob` | 110.313 | 3.828 | 0 / 0 / 0 | Sì | ASCII / UTF-8 | 0 | `9882edf4f3ca6e07214d6c22435b8c6c6be884a8240e9284e5695e24c0e0f867` |
| `src/mag_posix.c` | 37.912 | 1.381 | 0 / 0 / 0 | Sì | ASCII / UTF-8 | 0 | `ac12578052856a96c13f25a88c5f7a88232e2ef8422546212eef0a57fbaba6ae` |
| `docs/MAGJRN_SPEC.md` | 19.117 | 214 | 0 / 0 / 0 | Sì | UTF-8 | 32 | `5fbd9235a5f14a815a4da87f1b3d1a966b1311ea882ee3080828cfe50675a546` |
| `docs/MAGJRN_TESTS.md` | 11.934 | 99 | 0 / 0 / 0 | Sì | UTF-8 | 3 | `e6da7a9068ab3141477be797bbe322ff5ce6ebd16413711be321333740d3bd19` |
| `docs/MAGJRN_CHANGELOG.md` | 3.864 | 30 | 0 / 0 / 0 | Sì | ASCII / UTF-8 | 0 | `b8199e00c0665eaa91671e8c3d142f512f5a8c88f644ca417c68bb9e55cdc92d` |
| `docs/MAGJRN_BUILD.md` | 3.468 | 80 | 0 / 0 / 0 | Sì | UTF-8 | 2 | `aa04b33a45dc490a6246aef3027a7117526857180ba9a0cab0f36d775faa541d` |

I sorgenti sono completi (nessun troncamento, terminano con `END PROGRAM MAGJRN.` e chiusura di `MAG_COMPARE_FILES`), con terminatori LF puri e codifica ASCII nei sorgenti.

---

## 3. Stato della compilazione

### 3.1 Modulo C (`src/mag_posix.c`)

| Build | Comando | Esito | Warning |
|---|---|---|---|
| x86-64 Produzione | `gcc -std=c11 -O2 -Wall -Wextra -Werror -pthread -fPIC -c src/mag_posix.c -o build/mag_posix.o` | **OK** (`exit 0`) | 0 |
| x86-64 Test Hooks | `gcc -std=c11 -O0 -g -Wall -Wextra -Werror -pthread -fPIC -DMAG_POSIX_TEST_HOOKS -c src/mag_posix.c -o build/mag_posix_test.o` | **OK** (`exit 0`) | 0 |
| x86-64 Extra Strict | `gcc -std=c11 -O2 -Wall -Wextra -Wpedantic -Wshadow -pthread -fPIC -c src/mag_posix.c -o build/mag_posix_strict.o` | **OK** (`exit 0`) | 0 |
| ARM64 Cross Produzione | `aarch64-linux-gnu-gcc -std=c11 -O2 -Wall -Wextra -Werror -pthread -fPIC -c src/mag_posix.c -o build/mag_posix_arm64.o` | **OK** (`exit 0`) | 0 |
| ARM64 Cross Test Hooks | `aarch64-linux-gnu-gcc -std=c11 -O0 -g -Wall -Wextra -Werror -pthread -fPIC -DMAG_POSIX_TEST_HOOKS -c src/mag_posix.c -o build/mag_posix_arm64_test.o` | **OK** (`exit 0`) | 0 |

Simboli esportati verificati via `nm -g --defined-only` (esattamente 11): `MAG_COMPARE_FILES`, `MAG_FILE_EXISTS`, `MAG_FSYNC_DIR`, `MAG_FSYNC_FILE`, `MAG_LOCK_ACQUIRE`, `MAG_LOCK_RELEASE`, `MAG_LOCK_SAME_TARGET`, `MAG_RENAME_NOREPLACE`, `MAG_RENAME_REPLACE`, `MAG_SHA256_FILE`, `MAG_UNLINK`.

### 3.2 Modulo COBOL (`src/MAGJRN.cob`)

- **Compilazione contro il repository reale:** **FALLITA / IMPOSSIBILE** — `MAGDEF.cpy` e `MAGJRNIF.cpy` non esistono nel repository (`copy/` assente).
- **Compilazione con stub sintetici di audit (`-I audit_stubs`):**
  - Produzione (`cobc -c -free -I audit_stubs -Wall -O2 src/MAGJRN.cob`): **OK** (`exit 0`), 0 warning COBOL (presenti solo warning GCC 13 `-Wstringop-overflow` e `_FORTIFY_SOURCE` nel C generato da GnuCOBOL 3.1.2 su `INITIALIZE JRS-BLOCK`).
  - Test (`cobc -c -free -I audit_stubs -Wall -g -fec=data -DTEST-HOOKS src/MAGJRN.cob`): **OK** (`exit 0`), 0 warning COBOL.
  - Verifica extra (`cobc -c -free -I audit_stubs -Wall -Wextra -Wno-terminator`): ha evidenziato **warning `-Wpossible-truncate`**, tra cui un **bug reale di troncamento** alla riga 3253 (`WS-LEN9 PIC 9(9)` -> `WS-DLEN PIC 9(6)` in `PARSE-ONE-BLOCK`, vedi `AUD-04`).

---

## 4. Risultati dell'audit COBOL (`src/MAGJRN.cob`)

### 4.1 Aspetti verificati positivamente

- **Reset dello stato (`DEF-01`):** `MAIN-PARA` (righe 311–330) azzera sistematicamente `JRS-BLOCK`, `WS-RC`, `WS-FAIL-RC`, `WS-DIAG`, `WS-DIAG-TXT`, `WS-ORIG-DIAG`, `WS-RESULT`, `WS-NUM9`, `WS-LOCK-LOCAL`, `WS-DUP`, `WS-JRN-ABSENT`, `WS-REQUIRE-FILE`, `WS-TX-PRESENT`, `WS-NREC`, `WS-TAIL-LEN`, `WS-LAST-CHK`, `WS-LAST-TS`, `STK-TABLE`. `CHECK-OPID-FORMAT` (righe 715–739) usa correttamente il flag locale `WS-OPID-OK`.
- **Canonizzazione OPID (`DEF-02`):** tutti gli OPID vengono normalizzati con `FUNCTION LOWER-CASE` in ingresso (`DO-QUERY` riga 539, `VALIDATE-REQUEST` riga 620), in scansione `movimenti.dat` (`PROCESS-UNIT` righe 1034, 1088) e in `soglie.dat` (`PROCESS-THR-UNIT` righe 1489, 1502), e scritti in minuscolo su `movimenti.dat`. Non è possibile creare duplicati variando maiuscole/minuscole.
- **Validazione numerica (`DEF-04`):** `DO-HISTORY` (righe 479–492) controlla `NOT NUMERIC` su `JRQ-FROM-SEQ` e `JRQ-COUNT` prima di qualsiasi conversione; confermato a runtime con `-fec=data`.
- **Soglie (`DEF-06`):** `SCAN-THRESHOLDS` e `PROCESS-THR-UNIT` (righe 1381–1506) validano terminatore LF, classi byte 1–77, progressivo consecutivo, data/ora calendario UTC (1999–2100 inclusi bisestili), materiale, unicità globale OPID e coda parziale (>= 9 byte con controllo progressivo) popolando `WS-TAIL-LEN` e `FILL-STATE`.
- **Percorsi e NUL (`DEF-09`):** `BUILD-PATHS` (righe 3646–3654) rifiuta `X"00"` in `JRQ-DIR` (`RC-USAGE`, `DIR_NON_VALIDA`). Con `JRQ-DIR PIC X(200)` e suffisso massimo 29 byte (`movimenti.dat.prerecupero.999`), il percorso totale massimo è 230 byte <= 255 byte (`MAG_PATH_MAX - 1`).
- **Interfaccia COBOL/C:** tutti i tipi passati alle 11 chiamate `CALL "MAG_..."` (`PIC S9(9) COMP-5` = `int32_t`, `PIC S9(18) COMP-5` = `int64_t`, `PIC X(256)` / `PIC X(64)`) corrispondono esattamente ai prototipi C in `src/mag_posix.c`.
- **File binari e record fissi:** `ORGANIZATION IS SEQUENTIAL` con record `PIC X(1)` / `PIC X(171)` in GnuCOBOL opera su stream binari grezzi senza prefissi né newline aggiuntivi; verificato sperimentalmente su 416 byte (manifest) e 171 byte (record).

### 4.2 Difetti rilevati nel codice COBOL

1. **`AUD-01` (CRITICO, dimostrato):** in `RECOVER-COMMITTED` (righe 1925–1936), se `ARCHIVE-FILE` fallisce, il codice chiama `PERFORM CLEANUP-TEMPS-AND-MANIFEST` **senza azzerare `WS-RC` a `RC-OK`**. Poiché `CLEANUP-TEMPS-AND-MANIFEST` esce immediatamente alla riga 2575 (`IF WS-RC NOT = RC-OK EXIT PARAGRAPH`), **`movimenti.dat.rec.tx` non viene rimosso**, ma la riga 1929 forza comunque `MOVE RC-OK TO WS-RC` e restituisce `RC 0` (`RECUPERATO`, `BACKUP_DA_ARCHIVIARE`). Le chiamate successive (`A`, `V`) restano bloccate con `RC 11` (`RECUPERO_IN_CORSO`).
2. **`AUD-02` (ALTO, dimostrato):** `BACKUP-WRITE` (righe 2341–2423) scrive direttamente su `movimenti.dat.prerecupero` anziché su un file temporaneo + rename atomico. Se un crash avviene durante la scrittura (`B03`/`B04`), il file `.prerecupero` resta troncato su disco; alla ripresa di `R`, `BACKUP-DECIDE-AND-WRITE` (righe 2306–2326) lo confronta con `movimenti.dat`, lo trova diverso e **lo archivia come backup storico immutabile `movimenti.dat.prerecupero.001`**, inquinando l'archivio storico e consumando uno slot non previsto da `PRECHECK-ARCHIVE-SLOTS` (che può portare al fallimento di `ARCHIVE-FILE` in `COMMITTED` e innescare `AUD-01`).
3. **`AUD-04` (ALTO, dimostrato):** in `PARSE-ONE-BLOCK` (righe 3251–3257), il parsing di `#PARZIALE LEN=<9>` esegue `MOVE WS-LEN9 TO WS-DLEN` (`PIC 9(9)` -> `PIC 9(6)`) **prima** del controllo `IF WS-DLEN < 1 OR WS-DLEN > 32000`. Le 3 cifre più significative vengono troncate silenziosamente: un header corrotto `#PARZIALE LEN=001000005` viene interpretato come `5` e accettato come valido.
4. **`AUD-05` (ALTO, statico):** in `RECOVER-COMMITTING` (righe 1792–1797), se `.nuovo` manca o è invalido e viene rigenerato da `.prerecupero`, `PERFORM SCAN-ALT` è seguito immediatamente da `MOVE RC-OK TO WS-RC` senza verificare che `SCAN-ALT` abbia restituito `RC-JOURNAL-PARTIAL` (a differenza di `RECOVER-PREPARED` righe 1724–1729). Se `.prerecupero` fallisce la lettura, `WRITE-NEW-JOURNAL` può scrivere dati stantii da `JT-TABLE` (poi intercettati da `VERIFY-NEW`, ma con mascheramento dell'errore I/O reale).
5. **`AUD-07` (MEDIO, dimostrato):** `CHECK-TRACES` (righe 3585–3613) non controlla `movimenti.dat.orfano.001..999` né `movimenti.dat.rec.tx.tmp`. Se `movimenti.dat` viene rimosso mentre esiste `.orfano.001`, `R` restituisce `RC 0` (`NESSUN_RECUPERO`) invece di `RC 10` (`GIORNALE_ASSENTE_CON_TRACCE`).
6. **`AUD-08` (MEDIO, statico):** contraddizione tra manifest e parser orfani: `TX-FRAG` ammette byte raw `0x00..0xFF` (`T-TX-04`), ma `PARSE-ONE-BLOCK` (righe 3260–3272) rifiuta come corrotti (`WS-PARSE-KIND = "X"`) tutti i byte non stampabili (`< 0x20` o `> 0x7E`) nel payload dei blocchi `#ORFANO`.
7. **`AUD-09` (BASSO, statico):** `TX-ORF-ROT` (byte 343–345 del manifest) viene scritto (riga 3091) e validato (righe 2875–2879), ma non viene mai letto né utilizzato in `LOAD-VARS-FROM-TX`.
8. **`AUD-10` (BASSO, statico):** `ARCHIVE-FILE` (riga 2713) imposta `WS-DIAG = "BACKUP=NNN"` anche quando `WS-ARC-KIND = "O"` (rotazione `.orfano`).

---

## 5. Risultati dell'audit C/POSIX (`src/mag_posix.c`)

### 5.1 Lock (`MAG_LOCK_ACQUIRE`, `MAG_LOCK_RELEASE`, `MAG_LOCK_SAME_TARGET`)

- **F_OFD_SETLK:** obbligatorio a compilazione (`#ifndef F_OFD_SETLK #error ...`) e a runtime (`EINVAL`/`ENOSYS` -> `ENOTSUP`); nessun fallback a `F_SETLK`. Verificato con `strace`: `fcntl(fd, F_OFD_SETLK, {l_type=F_WRLCK, l_whence=SEEK_SET, l_start=0, l_len=0})`.
- **Multi-processo e multi-thread:** `g_locks[16]` protetta da `pthread_mutex_t`, controllo `is_inode_locked_unlocked(dev, ino)` e `pthread_equal(owner, pthread_self())` in release e `SAME_TARGET`. Testato concretamente con thread concorrenti e processi figli (incluso `SIGKILL` con rilascio automatico da parte del kernel).
- **Anti-symlink / anti-swap:** `lstat` pre-open + `O_CREAT | O_RDWR | O_CLOEXEC | O_NOFOLLOW` (senza `O_TRUNC`) + `fstat` + `lstat` post-lock (`ESTALE` se inode/path mutato).
- **Slot zombie:** `MAG_LOCK_RELEASE` libera lo slot prima di `close(fd)` (testato con hook `CLOSE` -> `EIO`, slot riutilizzabile).
- **Serializzazione COBOL:** correttamente documentata in `MAGJRN_SPEC.md` §9 (`WORKING-STORAGE` statica non rientrante tra thread).

### 5.2 `MAG_FSYNC_FILE` e `MAG_FSYNC_DIR`

- `MAG_FSYNC_FILE` apre con `O_RDWR | O_CLOEXEC | O_NOFOLLOW` (senza `O_CREAT` né `O_TRUNC`), gestisce retry `EINTR` su `fsync`, controlla l'esito di `close`, rifiuta inode in tabella lock (`EBUSY`), rifiuta file `chmod 444` con `EACCES`. Verificato con `strace`.
- **`AUD-11` (MEDIO, statico):** `MAG_FSYNC_FILE` (righe 639–684) esegue `lstat(cpath, &st)` e poi `open` + `fstat(fd, &fst)`, ma **non confronta `fst.st_dev == st.st_dev && fst.st_ino == st.st_ino`** (né verifica `lstat` post-`fsync`). Una sostituzione atomica di `cpath` tra `lstat` e `open` non viene segnalata.

### 5.3 `MAG_RENAME_NOREPLACE`

- Percorso primario: `syscall(SYS_renameat2, AT_FDCWD, csrc, AT_FDCWD, cdst, RENAME_NOREPLACE)`, gestisce `EEXIST` -> `POSIX_RC_EXISTS` (6) ed `EXDEV` -> `POSIX_RC_IOERR` (`EXDEV`). Verificato via `strace`.
- **`AUD-03` (ALTO, dimostrato):** nel fallback `link(csrc, cdst) -> fsync(dir) -> unlink(csrc) -> fsync(dir)`, se il processo si interrompe dopo `link()` e prima di `unlink()` (`RENAME_NOREPLACE_FB_AFTER_LINK` o `AFTER_FSYNC1`), `csrc` e `cdst` diventano hardlink allo **stesso inode** (`st_nlink == 2`). Al tentativo successivo, `MAG_RENAME_NOREPLACE(csrc, cdst)` fallisce con `EEXIST` (`POSIX_RC_EXISTS=6`) invece di riconoscere l'identità `(st_dev, st_ino)` e completare `unlink(csrc)` + `fsync(dir)`. In `ARCHIVE-FILE`, ciò fa avanzare il contatore a `.002` creando un **duplicato** dell'archivio.
- **`AUD-06` (MEDIO, statico):** nel fallback (riga 889), `extract_parent_dir(cdst, ...)` sincronizza solo la directory padre di `cdst`. Se `csrc` e `cdst` risiedessero in directory diverse sullo stesso filesystem, `unlink(csrc)` non sarebbe reso durevole su `dirname(csrc)`. Inoltre, alla riga 880, alcuni filesystem Linux (FUSE/overlayfs) possono restituire `EOPNOTSUPP` su `renameat2(RENAME_NOREPLACE)`, ma il fallback scatta solo per `ENOSYS` e `EINVAL`.

### 5.4 SHA-256 e confronto (`MAG_SHA256_FILE`, `MAG_COMPARE_FILES`)

- Implementazione FIPS 180-4 interna verificata contro tutti i vettori NIST (`""`, `"abc"`, 56 byte, 1.000.000 `'a'`) e su dimensioni di confine (`0, 1, 55, 56, 63, 64, 65, 4095, 4096, 4097, 855.000` byte) con corrispondenza 100% rispetto a `sha256sum`.
- `MAG_COMPARE_FILES` verifica entrambi i file con `verify_not_mutated`.
- **Limiti reali delle garanzie anti-mutazione (rischio teorico/architetturale):** `verify_not_mutated` si basa su `st_size`, `st_mtim`, `st_ctim`, `st_dev`, `st_ino`. Su kernel Linux con clock timestamp coarse (~1–4 ms a seconda di `HZ`) o filesystem a bassa granularità temporale, una sovrascrittura in-place della stessa lunghezza avvenuta nello stesso tick potrebbe non alterare `st_mtim`/`st_ctim`. Inoltre resta il TOCTOU tra la fine della primitiva e l'uso successivo del file se un processo esterno viola il lock di directory.

---

## 6. Risultati della macchina transazionale

### 6.1 Layout del manifest (416 byte)

Verificata corrispondenza esatta byte-per-byte tra `TX-REC` (`MAGJRN.cob` righe 199–214) e `MAGJRN_SPEC.md` §7.1:
`8 (TX-MAGIC) + 12 (TX-STATE) + 9 (TX-REC-N) + 10 (TX-REC-CHK) + 3 (TX-TAIL-LEN) + 170 (TX-FRAG) + 64 (TX-ORIG-SHA256) + 64 (TX-VALID-SHA256) + 1 (TX-BAK-MODE) + 1 (TX-ORF-DONE) + 3 (TX-ORF-ROT) + 60 (TX-DIAG) + 10 (TX-CHK) + 1 (TX-END) = 416 byte`.
Checksum polinomiale (seme 5381, molt. 257, mod 4294967291) sui byte 1..405 verificato correttamente.

### 6.2 Analisi delle transizioni

| Transizione / Fase | Esito audit | Note |
|---|---|---|
| `IDLE -> PREPARING` | **OK** | Calcolo SHA-256 originale e parte valida, `ORPHAN-FIND-EXISTING`, `PRECHECK-ARCHIVE-SLOTS`, scrittura atomica manifest (`M01..M03` superati). |
| `PREPARING -> PREPARED` | **DIFETTO (`AUD-02`)** | Crash in `BACKUP-WRITE` (`B03`/`B04`) lascia `.prerecupero` troncato che al riavvio viene archiviato come `.prerecupero.001`. Orfani (`O01..O05`) e `.nuovo` (`N01..N03`) recuperano correttamente. |
| `PREPARED -> COMMITTING` | **OK** | Verifica `.prerecupero`, rigenera `.nuovo` se mancante, aggiorna manifest (`C01`, `C02` superati). |
| `COMMITTING -> COMMITTED` | **DIFETTO (`AUD-05`)** | Commit atomico e verifica post-commit (`COMPARE + SHA256 + SCAN-JOURNAL`) solidi (`C03`, `C04` superati); manca controllo esito `SCAN-ALT` in rigenerazione `.nuovo`. |
| `COMMITTED -> IDLE` | **CRITICO (`AUD-01`)** | Se `ARCHIVE-FILE` fallisce, `CLEANUP-TEMPS-AND-MANIFEST` non rimuove `.rec.tx` a causa di `WS-RC != RC-OK`, ma `R` ritorna `RC 0` (`RECUPERATO`). |
| `ROLLING_BACK -> ROLLED_BACK` | **OK** | Rollback non distruttivo tramite `.rollback.tmp` -> `fsync` -> `COMPARE + SHA256` -> `rename` -> verifica finale; `.prerecupero` resta intatto in tutti i punti `R01..R04`, ripresa idempotente senza duplicare `.orfano`. |

---

## 7. Risultati dei test

Tutti i test C sono stati eseguiti direttamente su `src/mag_posix.c` (invariato). Tutti i test COBOL sono stati eseguiti su `src/MAGJRN.cob` (invariato) collegato con `src/mag_posix.c` (invariato) e gli stub sintetici `audit_stubs/` (poiché i 4 file del repository sono assenti).

| Test / Gruppo | Comando / Driver | Esito | Evidenza sintetica |
|---|---|---|---|
| Compilazione C x86-64 (prod, test, strict) | `gcc -std=c11 -Wall -Wextra -Werror ...` | **PASS** | Exit 0, 0 warning |
| Cross-compilazione C ARM64 (prod, test) | `aarch64-linux-gnu-gcc -std=c11 -Wall -Wextra -Werror ...` | **PASS** | Exit 0, ELF `ARM aarch64` generato |
| Compilazione COBOL (prod, `-DTEST-HOOKS -fec=data`) | `cobc -c -free -I audit_stubs -Wall ... src/MAGJRN.cob` | **PASS (con stub)** | Exit 0, 0 warning COBOL (`-Wextra` rileva troncamento riga 3253) |
| Suite C POSIX (`T-SHA-01..06`, `T-POS-01..05`, `T-REN-FB`) | `./build/test_mag_posix` | **PASS (52/52)** | Tutti i 52 assert passati; retry `FB_AFTER_LINK` conferma `rc=6` (`AUD-03`) |
| Verifica `strace` syscall POSIX | `strace -f -e trace=openat,fcntl,fsync,renameat2,link,unlink ./build/test_mag_posix` | **PASS** | Confermati `F_OFD_SETLK`, `O_RDWR\|O_NOFOLLOW\|O_CLOEXEC`, `renameat2(RENAME_NOREPLACE)`, `link -> unlink` |
| `T-SHA-03/04` confini vs `sha256sum` | `./build/test_sha_bounds` su 11 dimensioni (`0..855000` B) | **PASS** | 11/11 hash identici a `sha256sum` |
| `T-REG-01` (`DEF-01` reset stato) | `run_audit_tests.py` (`testjrn_fi`) | **PASS** | `RC=[18, 0, 0]` nello stesso processo |
| `T-REG-02` (`DEF-02` OPID lowercase + `soglie.dat`) | `run_audit_tests.py` (`testjrn_fi`) | **PASS** | `RC=[0, 0, 6, 6]`, `DUPLICATO_IDENTICO`, scritto in minuscolo |
| `T-REG-03` (`DEF-03` `K`/`U` stessa dir vs altra dir) | `run_audit_tests.py` (`testjrn_fi`) | **PASS** | `RC=[0, 13, 13, 13, 0, 0]` (`LOCK_ALTRA_DIRECTORY` / `UNLOCK_ALTRA_DIRECTORY`) |
| `T-REG-04` (`DEF-04` `H` non numerico con `-fec=data`) | `./build/test_reg04` | **PASS** | `CASE1:01\|FROM_SEQ_NON_NUMERICO`, `CASE2:01\|COUNT_NON_NUMERICO`, 0 crash |
| `T-REG-05` (`DEF-06` `soglie.dat` UTC e coda) | `run_audit_tests.py` | **PASS** | `RC=[10, 10, 11]`, `TAIL-LEN=40`, `COUNT=3` |
| `T-REG-06` (`DEF-09` byte `0x00` in `JRQ-DIR`) | `run_audit_tests.py` | **PASS** | `RC 1` (`DIR_NON_VALIDA N=000000005`) |
| `T-REC-01` (recupero transazionale normale) | `run_audit_tests.py` (`testjrn_prod`) | **PASS** | `RC 0` (`RECUPERATO`), `movimenti.dat` esatto, `.prerecupero.001` intatto, 0 temp |
| `T-TX-02`, `T-TX-03`, `T-TX-04a` | `run_audit_tests.py` | **PASS** | Manifest 415B -> `RC 10` su tutte le func; `C03`+trunc -> `ROLLBACK_OK`, `.prerecupero` intatto; `0x0A`/`0x00` in `TX-FRAG` accettati da `MANIFEST-LOAD` |
| `T-FI-M01..M03`, `N01..N03`, `O01/02/05`, `C01..C04`, `R01..R04`, `T01..T02`, `T-FI-PROD` | `run_audit_tests.py` + script rollback | **PASS (20/20)** | Tutti i 20 punti di fault injection recuperano in stato coerente; build prod ignora `MAGJRN_ABORT_AT` |
| `T-ORF-01`, `T-ORF-02`, `T-ORF-04`, `T-ORF-05`, `T-ARC-04` | `run_audit_tests.py` | **PASS (5/5)** | Confronto byte-per-byte esatto su `.orfano` e `.orfano.001`; `chmod 000` -> `ARCHIVIO_NON_ACCESSIBILE` |
| `T-CONC` (4 processi paralleli x 20 append + `V`) | `run_audit_tests.py` (`testjrn_prod`) | **PASS (integrità)** | 80 record scritti senza corruzione (`V`=`RC 0`, stock esatto `+89`; 1 append su 80 ha esaurito i 50 retry di lock del driver) |
| **Test `AUD-01` (`RECOVER-COMMITTED` + fail `ARCHIVE-FILE`)** | `run_audit_tests.py` (`C04` + `RENAME_NOREPLACE`) | **FAIL (BUG DIMOSTRATO)** | `R` restituisce `RC 0 RECUPERATO / BACKUP_DA_ARCHIVIARE`, lascia `.rec.tx` su disco; `V` successivo -> `RC 11 RECUPERO_IN_CORSO` |
| **Test `AUD-02` (`T-FI-B03` troncamento `.prerecupero`)** | `run_audit_tests.py` (`B03`) | **FAIL (BUG DIMOSTRATO)** | `.prerecupero` troncato a 171 B viene archiviato come `.prerecupero.001` (171 B) e il backup reale finisce in `.002` (613 B) |
| **Test `AUD-04` (`#PARZIALE LEN=001000005`)** | `run_audit_tests.py` | **FAIL (BUG DIMOSTRATO)** | Accettato con `RC 0 RECUPERATO` anziché `RC 10 ORFANO_CORROTTO` |
| **Test `AUD-07` (`movimenti.dat` assente + `.orfano.001`)** | `run_audit_tests.py` | **FAIL (BUG DIMOSTRATO)** | Restituisce `RC 0 NESSUN_RECUPERO` anziché `RC 10 GIORNALE_ASSENTE_CON_TRACCE` |
| Esecuzione nativa ARM64 (`T-PERF`, `T-POS-05` ARM64) | N/A | **NON ESEGUIBILE** | Ambiente host x86-64 senza `qemu-aarch64` |

---

## 8. Incoerenze documentali

1. **Dipendenze repository assenti (`MAGJRN_BUILD.md` §2, `MAGJRN_SPEC.md`, `MAGJRN_CHANGELOG.md`):** tutta la documentazione presuppone la presenza di `copy/MAGDEF.cpy`, `copy/MAGJRNIF.cpy`, `src/MAGTIME.cob`, `src/MAGCHK.cob` nel repository, ma il repository `otryno-sys/Magazzino-cobol` è vuoto.
2. **Ordine di `MANIFEST-LOAD` (`MAGJRN_SPEC.md` §3.3 vs `MAGJRN.cob`):** la specifica richiede che un manifest corrotto produca `RC-INTEGRITY` (`MANIFEST_CORROTTO`) prima di eseguire `V`, `S`, `H`, `A`, `Q`; nel codice `DO-HISTORY` (righe 479–496) e `DO-QUERY` (righe 527–535) validano i parametri di input prima di chiamare `MANIFEST-LOAD`.
3. **Percorso `BACKUP_DA_ARCHIVIARE` non documentato (`MAGJRN_SPEC.md` §7.2):** `RECOVER-COMMITTED` contiene un ramo non documentato che restituisce `RC 0` con diagnostica `BACKUP_DA_ARCHIVIARE` in caso di fallimento di `ARCHIVE-FILE` (e soffre di `AUD-01`).
4. **Asimmetria `exp_len >= 0` in `MAG_COMPARE_FILES` (`MAGJRN_SPEC.md` §9):** la specifica non documenta che `path_a` deve avere dimensione esattamente uguale a `exp_len` mentre `path_b` deve avere dimensione `>= exp_len` (`mag_posix.c:1318`).
5. **Driver di test mancanti (`MAGJRN_TESTS.md` §1, §3):** la suite cita `tests/TESTJRN.cob`, `test_mag_posix.c` e le sezioni `3.1–3.8`, `3.10`, `3.11`, `3.13` di v0.1, nessuna delle quali è presente nella consegna o nel repository.

---

## 9. Elenco dei problemi classificati

| ID | Gravità | Stato | File e posizione | Descrizione | Scenario | Conseguenza | Evidenza | Correzione consigliata |
|---|---|---|---|---|---|---|---|---|
| **AUD-00** | **CRITICO (Blocco verifica)** | Verifica impossibile | Repository `otryno-sys/Magazzino-cobol` | Repository vuoto: mancano i 4 componenti approvati (`MAGDEF.cpy`, `MAGJRNIF.cpy`, `MAGTIME.cob`, `MAGCHK.cob`). | Compilazione di `MAGJRN.cob` con `cobc` contro il repo. | Impossibile certificare la compatibilità reale con i copybook e i moduli esistenti. | `git status` (`No commits yet on main`), `gh api .../branches` (`[]`). | Popolare il repository con la baseline approvata e ripetere build + test contro i 4 moduli reali. |
| **AUD-01** | **CRITICO** | Dimostrato | `src/MAGJRN.cob:1925-1936`, `2572-2576` | In `RECOVER-COMMITTED`, se `ARCHIVE-FILE` fallisce, `CLEANUP-TEMPS-AND-MANIFEST` viene chiamato con `WS-RC = 12`, esce subito alla riga 2575 senza rimuovere `.rec.tx`, ma la riga 1929 forza `WS-RC = RC-OK`. | Crash a `C04`, poi fallimento `MAG_RENAME_NOREPLACE` durante la ripresa di `R`. | `R` dichiara `RC 0 RECUPERATO` lasciando `.rec.tx` su disco; tutte le successive `A`/`V` restano bloccate con `RC 11 RECUPERO_IN_CORSO`. | Test `BUG-2 CHECK`: `R2=0/RECUPERATO/BACKUP_DA_ARCHIVIARE tx_left=True next_V=11/RECUPERO_IN_CORSO`. | Azzerare `WS-RC` prima di `CLEANUP-TEMPS-AND-MANIFEST` (e verificarne l'esito), oppure mantenere `RC-IO-ERROR` se l'archiviazione fallisce finché `.rec.tx` resta aperto. |
| **AUD-02** | **ALTO** | Dimostrato | `src/MAGJRN.cob:2306-2326`, `2341-2423` | `BACKUP-WRITE` scrive direttamente su `movimenti.dat.prerecupero` senza file temporaneo + rename atomico. | Interruzione durante `BACKUP-WRITE` (`B03`/`B04`) e successivo riavvio di `R`. | Il file `.prerecupero` troncato (171 B) viene archiviato come backup storico immutabile `.prerecupero.001`, consumando uno slot e inquinando le prove forensi. | Test `BUG-12 CHECK`: `.001=171B`, `.002=613B`. | Scrivere il backup su un temporaneo (`movimenti.dat.prerecupero.tmp`), eseguire `fsync` + verifica `SHA-256`, poi installarlo atomicamente su `.prerecupero` con `MAG_RENAME_NOREPLACE` + `fsync(dir)`. |
| **AUD-03** | **ALTO** | Dimostrato | `src/mag_posix.c:888-908` | Il fallback di `MAG_RENAME_NOREPLACE` (`link -> fsync -> unlink -> fsync`) non gestisce il caso in cui `csrc` e `cdst` puntino già allo stesso inode dopo un crash tra `link` e `unlink`. | Crash a `RENAME_NOREPLACE_FB_AFTER_LINK` o `AFTER_FSYNC1`, seguito da retry. | Il retry ritorna `POSIX_RC_EXISTS (6)` invece di completare `unlink(csrc)`; `ARCHIVE-FILE` salta `.001` e crea un secondo hardlink duplicato in `.002`. | `test_mag_posix`: `Retry MAG_RENAME_NOREPLACE after FB_AFTER_LINK (same inode): rc=6 errno=17`. | Su `EEXIST` da `link()` (o `renameat2()`), verificare con `lstat(csrc)` e `lstat(cdst)` se `(st_dev, st_ino)` coincidono (e `S_ISREG`): in tal caso completare `fsync(dir) -> unlink(csrc) -> fsync(dir)` e restituire `POSIX_RC_OK`. |
| **AUD-04** | **ALTO** | Dimostrato | `src/MAGJRN.cob:3251-3257` | `MOVE WS-LEN9 TO WS-DLEN` tronca `PIC 9(9)` in `PIC 9(6)` prima del controllo `WS-DLEN < 1 OR WS-DLEN > 32000`. | File `.orfano` con header `#PARZIALE LEN=001000005` seguito da 5 byte + `#FINE`. | Un blocco `#PARZIALE` con lunghezza dichiarata > 32.000 (1.000.005) supera la validazione come valido. | Warning `cobc -Wextra` riga 3253 + Test `BUG-5 CHECK`: `RC 0 RECUPERATO` anziché `RC 10`. | Verificare `IF WS-LEN9 < 1 OR WS-LEN9 > 32000` **prima** di spostare `WS-LEN9` in `WS-DLEN`. |
| **AUD-05** | **ALTO** | Statico | `src/MAGJRN.cob:1792-1797` | In `RECOVER-COMMITTING`, `PERFORM SCAN-ALT` su `.prerecupero` non controlla che `WS-RC = RC-JOURNAL-PARTIAL` prima di forzare `MOVE RC-OK TO WS-RC`. | Errore I/O su `.prerecupero` durante rigenerazione di `.nuovo` in `COMMITTING`. | `WRITE-NEW-JOURNAL` può scrivere dati stantii da `JT-TABLE` mascherando l'errore I/O reale (poi bloccato da `VERIFY-NEW`). | Lettura diretta righe 1794–1797 (confronto con righe 1724–1729). | Replicare il controllo `IF WS-RC NOT = RC-JOURNAL-PARTIAL` con fail esplicito come in `RECOVER-PREPARED`. |
| **AUD-06** | **MEDIO** | Statico | `src/mag_posix.c:880-895` | Nel fallback di `MAG_RENAME_NOREPLACE`, viene sincronizzata solo `dirname(cdst)` (non `dirname(csrc)` se diverse) e `EOPNOTSUPP` non attiva il fallback. | Uso di `MAG_RENAME_NOREPLACE` tra due directory diverse o su FS che restituisce `EOPNOTSUPP`. | `unlink(csrc)` non durevole su `dirname(csrc)`; fallback non invocato su FS con `EOPNOTSUPP`. | Lettura diretta righe 880 e 889–961. | Aggiungere `errno == EOPNOTSUPP` al trigger del fallback; se `dirname(csrc) != dirname(cdst)`, aprire e fare `fsync` anche su `dirname(csrc)`. |
| **AUD-07** | **MEDIO** | Dimostrato | `src/MAGJRN.cob:3585-3613` | `CHECK-TRACES` non controlla `movimenti.dat.orfano.001..999` né `movimenti.dat.rec.tx.tmp`. | `movimenti.dat` eliminato mentre esiste `movimenti.dat.orfano.001` (senza `.orfano` attivo). | `R` restituisce `RC 0 NESSUN_RECUPERO` invece di segnalare `RC 10 GIORNALE_ASSENTE_CON_TRACCE`. | Test `BUG-7 CHECK`: `00\|NESSUN_RECUPERO`. | Estendere `CHECK-TRACES` a `WS-TXT-PATH` e al ciclo `.orfano.001..999`. |
| **AUD-08** | **MEDIO** | Statico | `src/MAGJRN.cob:3260-3272` | `PARSE-ONE-BLOCK` impone ASCII stampabile (`0x20..0x7E`) sul payload dei blocchi `#ORFANO`, in contrasto con il supporto a `TX-FRAG` binario `0x00..0xFF` (`T-TX-04`). | Manifest con `TX-FRAG` contenente `0x0A` o `0x00` ripreso in `PREPARING`. | `ORPHAN-VERIFY-TEMP` rifiuta il blocco appena scritto con `ORFANO_TEMP_NON_VALIDO`. | Lettura diretta righe 3260–3272 vs `MAGJRN_SPEC.md` §7.1 e `T-TX-04`. | Rimuovere il vincolo ASCII stampabile sul payload `#ORFANO` in `PARSE-ONE-BLOCK` (il formato è già length-prefixed con `LEN=<3>` e terminatore `\n#FINE\n`), oppure documentare che `TX-FRAG` di `movimenti.dat` è solo ASCII stampabile. |
| **AUD-09** | **MEDIO** | Statico | `src/MAGJRN.cob:479-496`, `527-535` | `DO-HISTORY` e `DO-QUERY` validano i parametri prima di `MANIFEST-LOAD`. | Manifest corrotto + chiamata `H` con `FROM-SEQ` invalido o `Q` con OPID invalido. | Restituiscono `RC 1`/`RC 18` invece di `RC 10` (`MANIFEST_CORROTTO`) come prescritto da SPEC §3.3. | Lettura diretta righe 479–496 e 527–535. | Spostare `PERFORM MANIFEST-LOAD` in testa a `DO-HISTORY` e `DO-QUERY` (o aggiornare SPEC §3.3). |
| **AUD-10** | **MEDIO** | Statico | `src/mag_posix.c:639-684` | `MAG_FSYNC_FILE` non verifica `fst.st_dev == st.st_dev && fst.st_ino == st.st_ino` tra `lstat` pre-open e `fstat(fd)`. | Sostituzione concorrente di `cpath` tra `lstat` e `open`. | `fsync` eseguito su un inode diverso senza segnalare `ESTALE`. | Lettura diretta righe 639–684. | Aggiungere verifica `fst.st_dev == st.st_dev && fst.st_ino == st.st_ino` (e opzionalmente `lstat` post-`fsync`). |
| **AUD-11** | **BASSO** | Teorico | `src/mag_posix.c:161-186` | `verify_not_mutated` si basa su `st_mtim`/`st_ctim`/`st_size` (soggetto a granularità clock coarse Linux ~1–4 ms per sovrascritture in-place di pari dimensione). | Scrittore esterno non cooperante (che ignora il lock) sovrascrive in-place nello stesso tick. | Mutazione teoricamente non rilevabile da `stat()`. | Analisi implementazione `verify_not_mutated`. | Documentare esplicitamente il limite in `MAGJRN_SPEC.md` §9 (la protezione forte resta il lock `F_OFD_SETLK`). |
| **AUD-12** | **BASSO** | Statico | `src/MAGJRN.cob:211`, `2713`, `3091` | Campo `TX-ORF-ROT` mai letto in ripresa; `ARCHIVE-FILE` scrive `BACKUP=NNN` in `WS-DIAG` anche quando archivia `.orfano`. | Rotazione `.orfano` -> `.orfano.NNN`. | Campo morto nel manifest; diagnostica intermedia fuorviante. | Lettura diretta righe 1546–1556, 2713, 3091. | Utilizzare o rimuovere `TX-ORF-ROT`; differenziare prefisso `BACKUP=` / `ORFANO=` in `ARCHIVE-FILE`. |

---

## 10. Matrice dei requisiti verificati / non verificati

| Area / Requisito | Stato | Note |
|---|---|---|
| Integrità ZIP, 6 file esatti, codifica LF/ASCII | **Verificato (OK)** | SHA-256 registrati, 0 errori |
| Compatibilità con i 4 componenti reali del repo (`MAGDEF`, `MAGJRNIF`, `MAGTIME`, `MAGCHK`) | **NON VERIFICABILE** | Repository `otryno-sys/Magazzino-cobol` vuoto (`AUD-00`) |
| Compilazione C `gcc -Wall -Wextra -Werror` (x86-64 e ARM64) | **Verificato (OK)** | 0 warning su entrambe le architetture |
| Compilazione COBOL `cobc -Wall` (prod e `-DTEST-HOOKS -fec=data`) | **Verificato con stub (OK)** | 0 warning `-Wall`; `-Wextra` rileva `AUD-04` |
| Reset stato `WS-FAIL-RC` / `DEF-01` | **Verificato (OK)** | `T-REG-01` passato |
| Canonizzazione OPID (`LOWER-CASE`) / `DEF-02` | **Verificato (OK)** | `T-REG-02` passato |
| Lock `F_OFD_SETLK` multi-processo, multi-thread, 16 slot, symlink, `SIGKILL` | **Verificato (OK)** | `test_mag_posix` 52/52 + `strace` + `T-CONC` |
| `MAG_FSYNC_FILE` (`O_RDWR\|O_NOFOLLOW\|O_CLOEXEC`, `chmod 444`, lock check) | **Verificato con rilievo** | Comportamento OK via `strace`; manca check inode `lstat==fstat` (`AUD-10`) |
| `MAG_RENAME_NOREPLACE` (`renameat2` + fallback `link/unlink`) | **Verificato (FAIL)** | Fallback non idempotente dopo crash post-`link` (`AUD-03`); manca sync `dirname(csrc)` (`AUD-06`) |
| SHA-256 NIST + confini + anti-mutazione | **Verificato (OK)** | 100% conforme a `sha256sum` e vettori NIST |
| Macchina transazionale 416 byte e fault injection | **Verificato (FAIL)** | 20/20 hook `M/N/O/C/R/T` passati, ma falliscono `AUD-01` (`COMMITTED`+fail archivio) e `AUD-02` (`B03` inquina `.001`) |
| Rollback non distruttivo (`.rollback.tmp`, `.prerecupero` intatto) | **Verificato (OK)** | `T-TX-03` e `T-FI-R01..R04` passati |
| Orfani `.orfano` + `.orfano.001..999`, collisioni e parsing | **Verificato (FAIL)** | Confronto byte-per-byte OK (`T-ORF-01/02/04/05`), ma `AUD-04` (`LEN` troncato) e `AUD-07` (`CHECK-TRACES`) falliscono |
| Esecuzione nativa ARM64 / `T-PERF` ARM64 | **NON VERIFICABILE** | Host x86-64 senza emulatore ARM64 |

---

## 11. Piano di correzione ordinato per priorità

1. **[P0 — Bloccante integrazione]** Popolare il repository `otryno-sys/Magazzino-cobol` con la baseline approvata (`MAGDEF.cpy` v0.2, `MAGJRNIF.cpy` v0.1, `MAGTIME.cob` v0.1, `MAGCHK.cob` v0.1) per consentire la verifica reale di compilazione e collegamento (`AUD-00`).
2. **[P0 — Critico]** Correggere `RECOVER-COMMITTED` (`src/MAGJRN.cob:1925-1936`) resettando `WS-RC` prima di `CLEANUP-TEMPS-AND-MANIFEST` e verificandone l'esito, così da non restituire mai `RC 0` con `.rec.tx` residuo su disco (`AUD-01`).
3. **[P1 — Alto]** Rendere atomica la creazione di `.prerecupero` in `BACKUP-WRITE` (scrittura su `.prerecupero.tmp` -> `fsync` -> verifica `SHA-256` -> `MAG_RENAME_NOREPLACE` -> `fsync(dir)`) per eliminare l'inquinamento di `.prerecupero.001` dopo crash `B03`/`B04` (`AUD-02`).
4. **[P1 — Alto]** Rendere idempotente il fallback di `MAG_RENAME_NOREPLACE` su `EEXIST` controllando se `csrc` e `cdst` condividono `(st_dev, st_ino)` (`AUD-03`).
5. **[P1 — Alto]** Controllare `WS-LEN9 < 1 OR WS-LEN9 > 32000` **prima** di `MOVE WS-LEN9 TO WS-DLEN` in `PARSE-ONE-BLOCK` (`AUD-04`).
6. **[P1 — Alto]** Verificare `WS-RC = RC-JOURNAL-PARTIAL` dopo `SCAN-ALT` in `RECOVER-COMMITTING` (`AUD-05`).
7. **[P2 — Medio]** Estendere `CHECK-TRACES` a `.orfano.001..999` e `.rec.tx.tmp` (`AUD-07`); allineare `PARSE-ONE-BLOCK` con `TX-FRAG` binario (`AUD-08`); aggiungere `EOPNOTSUPP` e `fsync(dirname(csrc))` in `MAG_RENAME_NOREPLACE` (`AUD-06`); verificare `(st_dev, st_ino)` in `MAG_FSYNC_FILE` (`AUD-10`); allineare ordine `MANIFEST-LOAD` in `DO-HISTORY`/`DO-QUERY` (`AUD-09`).
8. **[P3 — Basso]** Pulire `TX-ORF-ROT` / diagnostica `ARCHIVE-FILE` (`AUD-12`), documentare asimmetria `MAG_COMPARE_FILES` e limiti anti-mutazione (`AUD-11`), includere i driver di test nella suite e ripetere la verifica completa su baseline reale (x86-64 e ARM64).

---

## 12. Giudizio conclusivo

**APPROVABILE CON CORREZIONI**

**Motivazione:** l'architettura di `MAGJRN` v0.2 e `mag_posix.c` è complessivamente ben progettata e risolve correttamente le regressioni principali della v0.1 (`DEF-01..04/06/09`, `F_OFD_SETLK`, SHA-256 FIPS 180-4, rollback non distruttivo, confronto byte-per-byte degli orfani). Tuttavia, l'integrazione in `main` **non è consentita allo stato attuale** per la presenza di:
1. un difetto **CRITICO dimostrato** (`AUD-01`, manifest residuo dopo `RC 0 RECUPERATO` in `RECOVER-COMMITTED`);
2. quattro difetti **ALTI** (`AUD-02`, `AUD-03`, `AUD-04`, `AUD-05`), di cui tre dimostrati sperimentalmente;
3. l'impossibilità di verificare la compatibilità reale con i quattro componenti approvati (`AUD-00`) perché il repository `otryno-sys/Magazzino-cobol` risulta vuoto.
