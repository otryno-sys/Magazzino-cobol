# MAGJRN: suite completa dei test (v0.2)

**Stato di tutti i test: NON ESEGUITI.** L'implementazione v0.2 e' candidata e non e' ancora stata compilata ne' eseguita in ambiente GnuCOBOL. Gli esiti indicati sono quelli attesi secondo `docs/MAGJRN_SPEC.md` v0.2.

Convenzioni: `RC n` = `JRS-RC`; `DIAG` = prefisso di `JRS-DIAG`.

## 1. Strumenti necessari

- Driver COBOL `TESTJRN` collegato con `MAGJRN`, `MAGTIME`, `MAGCHK` e `mag_posix.c` (due build: produzione e test con `-DTEST-HOOKS -DMAG_POSIX_TEST_HOOKS`).
- Driver C di test per le primitive POSIX (`test_mag_posix.c`, collegato con `mag_posix.c` e `-lpthread`) per `T-POS-*`, `T-SHA-*`, `T-REN-FB-*`.
- Script shell per directory temporanee, fixture, esecuzione parallela (`T-CONC-*`) e traccia `strace` (`T-POS-05`).

## 2. Fixture di riferimento

Invariati rispetto a v0.1 (`G6`, `R7`, `S1`, checksum polinomiale seme 5381, moltiplicatore 257, modulo 4294967291):
- `G6`: 6 record validi (`movimenti.dat`, 1026 byte), stato NITRO=10, CARBOLINE=0 (init=S), KITZINC=5, ultimo TS=`20261220100000`, ultimo CHK=`3471530898`.
- `R7`: record 7 valido (carico KITZINC 2, CHK=`0642283110`).
- `S1`: 1 record `soglie.dat` (77 byte + LF, OPID `...000000000101`, NITRO min 2).

## 3. Casi di test base (sezioni 3.1–3.13)

I casi delle sezioni `3.1`–`3.8`, `3.10`, `3.11` e `3.13` di v0.1 rimangono interamente validi. Di seguito gli aggiornamenti di allineamento su `3.9` e `3.12`:

### 3.9 Recupero (allineato a v0.2)
- **`T-REC-01`:** `G6 + R7[1..100]` -> `R`: `RC 0`, `RECUPERATO`, `TAIL-LEN 100`; `movimenti.dat == G6` byte-per-byte; `movimenti.dat.orfano` contiene `#ORFANO SEQ-ATTESO=000000007 OFFSET=000000001026 LEN=100` + LF + 100 byte + LF + `#FINE` + LF; `movimenti.dat.prerecupero.001` contiene `G6 + R7[1..100]` identico all'originale; nessun `.nuovo`, `.rec.tx`, `.rec.tx.tmp`, `.orfano.nuovo` residuo.
- **`T-REC-02..14`:** stessi scenari di v0.1 verificando il formato `#ORFANO...#FINE`, la conservazione dei backup archiviati `.prerecupero.NNN` e (in `T-REC-07`) la presenza di entrambi i blocchi completi.

### 3.12 Storico, capacita', soglie (correzione `T-THR-02`)
- **`T-HIST-01..05`, `T-CAP-01..03`, `T-THR-01`, `T-THR-03..05`:** invariati (in `T-THR-03` verificare inoltre che `JRS-COUNT`, `JRS-STOCK` e `JRS-TAIL-LEN = 40` siano valorizzati).
- **`T-THR-02` (corretto):** `G6 + S1` con **classe, sentinella `#` o terminatore LF errato** (rimosso il riferimento al checksum, inesistente in `soglie.dat`) -> `V`: `RC 10`; `A`: `RC 10`; `S`: `RC 0`.

## 3.14 Nuovi test di regressione, transazionalita', POSIX, SHA-256 e Fault Injection

### A. Regressioni difetti P0–P3

| ID | Difetto | Scenario | Atteso |
|---|---|---|---|
| `T-REG-01` | `DEF-01` | Stesso processo: `A` con OPID invalido (`RC 18`), poi subito `Q` e `A` con OPID validi | `RC 18`, poi `RC 0` e `RC 0` |
| `T-REG-02` | `DEF-02` | `A` con `...0000000000ab`; `A` identica con `...0000000000AB`; `A` con `...0000000000AB` e qty diversa; `A` con OPID di `S1` in maiuscolo | `RC 0` (`SCRITTO` minuscolo), `RC 0` (`DUPLICATO_IDENTICO`), `RC 6`, `RC 6` |
| `T-REG-03` | `DEF-03` | Stesso processo: `K` su `DIR-A`; `S`/`A`/`K`/`U` su `DIR-B`; `A` su `DIR-A/./` (stesso inode); `U` su `DIR-A` | `DIR-B`: `RC 13` (`LOCK_ALTRA_DIRECTORY` / `UNLOCK_ALTRA_DIRECTORY`), `DIR-B` invariata; `DIR-A/./`: `RC 0`; `U` su `DIR-A`: `RC 0` |
| `T-REG-04` | `DEF-04` | `H` con `JRQ-FROM-SEQ = SPACES` e `H` con `JRQ-COUNT = "AB"` (compilato con `-fec=data`) | `RC 1` (`RC-USAGE`), nessun crash |
| `T-REG-05` | `DEF-06` | `S1` con data `20261301070000` (`V`/`A`); `S1` + coda 20 byte con SEQ `000000099` (`V`/`A`); `T-THR-03` | Primi due `RC 10`; `T-THR-03`: `RC 11` con `JRS-COUNT`, `JRS-STOCK`, `JRS-TAIL-LEN` popolati |
| `T-REG-06` | `DEF-09`/`RISK-03` | `JRQ-DIR` con `0x00` interno; fallimento `MAG_RENAME_REPLACE` per permessi | `RC 1` (`DIR_NON_VALIDA`); `RC 12` con `ERR=<errno>` in `JRS-DIAG` |

### B. Manifest binario, verifica byte-per-byte e blocco operativo

| ID | Scenario | Atteso |
|---|---|---|
| `T-TX-01` | Manifest valido presente (`PREPARING`/`COMMITTING`/`ROLLING_BACK`) -> chiamate `A`, `V`, `S`, `H`, `Q` | Tutte `RC 11` (`RECUPERO_IN_CORSO`); `A` non scrive; `S`/`H`/`Q` popolano stato se `movimenti.dat` leggibile |
| `T-TX-02` | `movimenti.dat.rec.tx` troncato (es. 415 byte) o 1 byte alterato -> chiamate `R`, `A`, `V`, `S` | Tutte `RC 10` (`MANIFEST_CORROTTO`); nessun file modificato o rimosso |
| `T-TX-03` | Interruzione a `C03` (`TX=COMMITTING`), poi `movimenti.dat` troncato a 0 byte -> `R` | `R` rileva divergenza rispetto a `.prerecupero(1..N*171)` e `TX-VALID-SHA256`, esegue rollback non distruttivo da `.prerecupero`, ripristina `G6+R7[1..100]`, lascia `.prerecupero` intatto, ritorna `RC 12` (`ROLLBACK_OK:...`) |
| `T-TX-04` | Manifest con `TX-FRAG` contenente byte `0x0A` e `0x00` (416 byte fissi) | `MANIFEST-WRITE` + `MANIFEST-LOAD` preservano tutti i 416 byte e `TX-CHK` valido |
| `T-TX-05` | In `COMMITTING`, `movimenti.dat` alterato di 1 byte rispetto a `.prerecupero(1..N*171)` | `MAG_COMPARE_FILES` + `TX-VALID-SHA256` rilevano la divergenza e attivano rollback |

### C. Orfani, falsi positivi, rotazione e archivi immutabili

| ID | Scenario | Atteso |
|---|---|---|
| `T-ORF-01` | `G6 + R7[1..100]`; `.orfano` ha blocco con stessi `SEQ/OFFSET/LEN` ma **1 byte diverso** nel payload -> `R` | `RC 0`; `.orfano` contiene **entrambi** i blocchi (nessun falso riconoscimento) |
| `T-ORF-02` | `G6 + R7[1..100]`; `.orfano` ha blocco **identico byte-per-byte** -> `R` | `RC 0`; `.orfano` invariato (**1 solo** blocco) |
| `T-ORF-03` | `.orfano` termina con blocco `#ORFANO` troncato a meta' -> `R` | `RC 0`; byte troncati incapsulati in `#PARZIALE LEN=...` + `#FINE`, seguito dal nuovo blocco |
| `T-ORF-04` | `.orfano` ruotato in `.orfano.001` contiene blocco `X`; `.orfano` attivo vuoto; arriva coda identica a `X` -> `R` | `ORPHAN-FIND-EXISTING` trova `X` in `.orfano.001` (`WS-O-HAVE=S`); `RC 0`, nessuna duplicazione |
| `T-ORF-05` | Come `T-ORF-04`, ma coda con stessi `SEQ/OFFSET/LEN` e **1 byte diverso** rispetto a `X` in `.orfano.001` -> `R` | `WS-O-HAVE=N`; nuovo blocco aggiunto in `.orfano`, `X` intatto in `.orfano.001` |
| `T-ARC-01` | `.prerecupero.001`..`.999` tutti esistenti -> `R` | `RC 12` (`ARCHIVI_BACKUP_ESAURITI`); `movimenti.dat` e `.001..999` invariati |
| `T-ARC-02` | `.prerecupero.001`..`.998` occupati + `.prerecupero` preesistente diverso -> `R` | `RC 12` (`ARCHIVI_BACKUP_ESAURITI`); nessun file modificato |
| `T-ARC-03` | `.orfano` vicino a 32.768 byte + `.orfano.001`..`.999` tutti esistenti -> `R` | `RC 12` (`ARCHIVI_ORFANO_ESAURITI`); `movimenti.dat` e `.orfano` invariati |
| `T-ARC-04` | `.prerecupero.001` e' una directory `chmod 000` -> `R` | `RC 12` (`ARCHIVIO_NON_ACCESSIBILE`), non `ARCHIVI_BACKUP_ESAURITI` |
| `T-ARC-05` | Collisione `EEXIST` su `.001` (`MAG_POSIX_FAIL_OP=RENAME_NOREPLACE_EEXIST` o file creato concorrentemente) -> `R` | `.001` mai sovrascritto; `ARCHIVE-FILE` avanza a `.002` |

### D. Fault Injection (`-DTEST-HOOKS` e `-DMAG_POSIX_TEST_HOOKS`)

| ID | Hook / Errore | Verifica |
|---|---|---|
| `T-FI-M01..M03` | `M01` (troncamento `.rec.tx.tmp`), `M02` (prima di `fsync`), `M03` (tra `rename` manifest e `fsync(dir)`) | Prima `R`: `RC 12` (`INTERRUZIONE_SIMULATA`); `movimenti.dat` invariato; seconda `R`: `RC 0` (`RECUPERATO`), stato coerente |
| `T-FI-B02..B05` | `B02` (tra archiviazione backup e `fsync(dir)`), `B03` (troncamento `.prerecupero`), `B04` (prima di `fsync`), `B05` (dopo verifica backup) | Prima `R`: `RC 12`; seconda `R`: `RC 0`, nessun backup sovrascritto, `movimenti.dat == G6` |
| `T-FI-N01..N03` | `N01` (troncamento `.nuovo`), `N02` (prima di `fsync`), `N03` (dopo verifica `.nuovo`) | Prima `R`: `RC 12`; seconda `R`: `RC 0`, `movimenti.dat == G6` |
| `T-FI-O01..O05` | `O01` (troncamento `.orfano.nuovo`), `O02` (dopo verifica), `O03` (tra rotazione `.orfano -> .NNN` e `fsync(dir)`), `O04` (tra rotazione e commit `.orfano`), `O05` (tra commit `.orfano` e `fsync(dir)`) | Prima `R`: `RC 12`; seconda `R`: `RC 0`, zero perdite e **zero duplicati** su `.orfano` + `.orfano.001..999` |
| `T-FI-C01..C04` | `C01` (`PREPARED`), `C02` (`COMMITTING` pre-rename), `C03` (tra `rename(.nuovo->M)` e `fsync(dir)`), `C04` (`COMMITTED` pre-archiviazione) | Prima `R`: `RC 12`; seconda `R`: `RC 0` (`RECUPERATO`), backup archiviato in `.NNN`, manifest rimosso |
| `T-FI-R01..R04` | In `ROLLING_BACK`: `R01` (troncamento `.rollback.tmp`), `R02` (prima di `fsync`), `R03` (prima di `rename`), `R04` (tra `rename(.rollback.tmp->M)` e `fsync(dir)`) | `.prerecupero` **sempre intatto**; seconda `R` completa il rollback (`ROLLBACK_OK:...`); terza `R` recupera pulitamente senza duplicare `.orfano` |
| `T-FI-T01..T02` | `T01` (prima di `unlink(.rec.tx)`), `T02` (tra `unlink(.rec.tx)` e `fsync(dir)`) | Ripresa `R` idempotente, `movimenti.dat` intatto |
| `T-FI-PROD` | Build produzione (senza `-DTEST-HOOKS`) con `MAGJRN_ABORT_AT=C01` e `"abc"` | Variabile ignorata; `RC 0` (`RECUPERATO`) |
| `T-ERR-01..04` | `MAG_POSIX_FAIL_OP` = `FSYNC_FILE`, `FSYNC_DIR`, `CLOSE`, `RENAME_REPLACE`, `RENAME_NOREPLACE`, `UNLINK` | `RC 12` con `ERR=<errno>`, nessun dato perso, nessuno slot lock zombie, ripresa deterministica |
| `T-REN-FB-01..03` | `MAG_POSIX_FAIL_OP` = `RENAME_NOREPLACE_FB`, `RENAME_NOREPLACE_FB_AFTER_LINK`, `RENAME_NOREPLACE_FB_AFTER_FSYNC1`, `RENAME_NOREPLACE_FB_AFTER_UNLINK` | Verifica sequenza `link -> fsync(dir) -> unlink -> fsync(dir)` via `strace` e ripresa idempotente senza sovrascrittura di `.NNN` |

### E. Primitive POSIX, concorrenza e SHA-256

| ID | Area | Scenario | Atteso |
|---|---|---|---|
| `T-POS-01` | Multi-processo | `T-CONC-01..07` con `mag_posix.c` (incluso `kill -9` dopo `K`) | 100 scritture parallele integre, `V` -> `RC 0` |
| `T-POS-02` | Multi-thread + `F_OFD_SETLK` | T1 acquisisce lock; T2 tenta `MAG_LOCK_ACQUIRE` (stesso path e `dir/./`); T2 tenta `MAG_LOCK_RELEASE(fd_T1)`; processo P2 esterno tenta `MAG_LOCK_ACQUIRE`; T1 rilascia; T2 riacquisisce | T2 acquire -> `POSIX_RC_LOCKED`; T2 release -> `POSIX_RC_INVAL` (`EPERM`); P2 -> `POSIX_RC_LOCKED`; dopo T1 release, T2 -> `POSIX_RC_OK` |
| `T-POS-03` | Symlink / Inode | Symlink su dir genitore -> `MAG_LOCK_SAME_TARGET=1`; symlink su `magazzino.lock` -> `IOERR` (`ELOOP`); hardlink -> `LOCKED`; sostituzione concorrente -> `ESTALE` | Tutti conformi |
| `T-POS-04` | Tabella piena & `close` | 16 lock su 16 dir -> 17o `POSIX_RC_FULL`; rilascio 1 -> riesce; `close` fallito (`EBADF`) libera lo slot e consente riacquisizione | Nessuno slot zombie |
| `T-POS-05` | `MAG_FSYNC_FILE` | `strace` su `A` e `R`: conferma `open(O_RDWR\|O_CLOEXEC\|O_NOFOLLOW)` + `fsync()=0`; file `chmod 444` -> `IOERR` (`EACCES`, non `EBADF`); inode in tabella lock -> `INVAL` (`EBUSY`) | Tutti conformi su Linux x86-64 e ARM64 |
| `T-SHA-01` | SHA-256 vuoto | File 0 byte | `e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855` |
| `T-SHA-02` | SHA-256 NIST | `"abc"` (3 byte) e `"abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq"` (56 byte) | `ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad` e `248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1` |
| `T-SHA-03` | SHA-256 confini | Dimensioni 55, 56, 63, 64, 65, 4095, 4096, 4097 byte | Identico a `sha256sum` di sistema |
| `T-SHA-04` | SHA-256 grande | 1.000.000 di byte `'a'` e giornale da 5.000 record (855.000 byte) | `cdc76e5c9914fb9281a1c7e284d73e67f1809a48a497200e046d39ccc7112cd0` e `sha256sum` identico |
| `T-SHA-05` | SHA-256 prefisso | `exp_len` = 0, 3, 56, 171, 1026 su `G6 + R7[1..100]`; `exp_len > size` | Identico a `head -c N \| sha256sum`; `IOERR` (`ERANGE`) se `exp_len > size` |
| `T-SHA-06` | Anti-mutazione | Modifica/sostituzione concorrente durante `MAG_SHA256_FILE` e `MAG_COMPARE_FILES` (o `SHA256_MUTATE`/`COMPARE_MUTATE`) | Rifiuto immediato con `POSIX_RC_IOERR` (`ESTALE`) |
