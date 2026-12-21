# MAGJRN: specifica tecnica (v0.2)

Componente: `src/MAGJRN.cob` (v0.2) + `src/mag_posix.c` (v0.2).
Interfaccia pubblica: `copy/MAGJRNIF.cpy` (v0.1, invariato).
Dipendenze invariate: `copy/MAGDEF.cpy` (v0.2), `src/MAGTIME.cob` (v0.1), `src/MAGCHK.cob` (v0.1).
Stato: **implementazione candidata v0.2**, non ancora compilata ne' eseguita in ambiente GnuCOBOL.

## 1. Perimetro

MAGJRN e' l'unico componente che legge e scrive `movimenti.dat`, fonte unica di verita' delle giacenze. Non contiene interfaccia utente e non usa SQLite. Le giacenze non sono mai salvate: si ricalcolano a ogni chiamata rileggendo e verificando tutto il giornale.

Non gestisce le soglie minime: legge `soglie.dat` solo per garantire l'unicita' globale degli OPID (sezione 8).

## 2. File gestiti

Tutti i file risiedono nella directory `JRQ-DIR` (vuota = directory corrente). Se `JRQ-DIR` non termina con `/`, viene aggiunta. Byte `0x00` in `JRQ-DIR` sono rifiutati con `RC-USAGE` (`DIR_NON_VALIDA`). Percorso totale massimo 255 caratteri.

| File | Contenuto | Mutabilita' / Regole |
|---|---|---|
| `movimenti.dat` | Giornale: unita' di 171 byte (record 170 + LF) | Solo append (`A`); sostituzione atomica in `R` dopo `fsync` |
| `soglie.dat` | Unita' di 78 byte (record 77 + LF) | Solo lettura da parte di MAGJRN |
| `magazzino.lock` | File di lock POSIX (`F_OFD_SETLK`) | Mai eliminato, mai sostituito, mai troncato (`O_TRUNC` vietato) |
| `movimenti.dat.rec.tx` | Manifest binario fisso di transazione (416 byte, no LF) | Aggiornato solo via `.rec.tx.tmp` -> `fsync` -> `rename` -> `fsync(dir)` |
| `movimenti.dat.rec.tx.tmp` | Temporaneo per scrittura atomica del manifest | Sovrascrivibile, rimosso a chiusura |
| `movimenti.dat.prerecupero` | Copia integrale dell'originale pre-recupero | Mai sovrascritto e mai consumato dal rollback; archiviato in `.NNN` |
| `movimenti.dat.prerecupero.NNN` | Archivi storici backup (`001`–`999`) | Immutabili (`MAG_RENAME_NOREPLACE`); mai sovrascritti |
| `movimenti.dat.nuovo` | Copia verificata dei soli record validi | Temporaneo, sovrascrivibile |
| `movimenti.dat.rollback.tmp` | Copia verificata da `.prerecupero` per rollback | Temporaneo, sovrascrivibile |
| `movimenti.dat.orfano` | Archivio attivo frammenti isolati (max 32.768 byte) | Aggiornato solo via `.orfano.nuovo` -> `fsync` -> `rename` -> `fsync(dir)` |
| `movimenti.dat.orfano.nuovo` | Temporaneo per aggiornamento atomico orfano | Sovrascrivibile |
| `movimenti.dat.orfano.NNN` | Archivi ruotati orfano (`001`–`999`) | Immutabili (`MAG_RENAME_NOREPLACE`), inclusi nella ricerca duplicati |

Un `movimenti.dat` inesistente e' trattato come giornale vuoto, salvo presenza di tracce di recuperi precedenti in `R` (`GIORNALE_ASSENTE_CON_TRACCE`).

## 3. Interfaccia pubblica (invariata)

```
CALL "MAGJRN" USING JRQ-BLOCK JRS-BLOCK
```

I blocchi sono definiti in `copy/MAGJRNIF.cpy` (v0.1, nessuna modifica).

### 3.1 Richiesta (`JRQ-BLOCK`)

| Campo | Formato | Uso |
|---|---|---|
| `JRQ-FUNC` | X(1) | Funzione: `V`, `S`, `H`, `A`, `Q`, `R`, `K`, `U` |
| `JRQ-DIR` | X(200) | Directory dati (nessun byte `0x00` ammesso) |
| `JRQ-OPID` | X(36) | UUID testuale (`A`, `Q`), normalizzato in minuscolo |
| `JRQ-TS-ISO` | X(25) | `AAAA-MM-GGThh:mm:ss±hh:mm` (`A`) |
| `JRQ-TYPE` | X(1) | `I`, `C`, `U`, `R` (`A`) |
| `JRQ-MAT` | X(10) | `NITRO`, `CARBOLINE`, `KITZINC` padded a spazi (`A`) |
| `JRQ-QTY` | S9(7) segno separato | `I`: >= 0; `C`/`U`: > 0; `R`: delta con segno != 0 |
| `JRQ-REF-SEQ` | 9(9) | Solo per `R`: progressivo rettificato (0 se nessuno) |
| `JRQ-REASON` | X(60) | Solo ASCII 32–126; obbligatorio non vuoto per `R` |
| `JRQ-FROM-SEQ` | 9(9) | `H`: primo progressivo (0 = 1); validato `NOT NUMERIC` |
| `JRQ-COUNT` | 9(2) | `H`: numero record (0 o > 20 = 20); validato `NOT NUMERIC` |

### 3.2 Risposta (`JRS-BLOCK`)

| Campo | Significato |
|---|---|
| `JRS-RC` | Codice di ritorno (sezione 10) |
| `JRS-RESULT` | `OK`, `VERIFICATO`, `SCRITTO`, `DUPLICATO_IDENTICO`, `RECUPERATO`, `NESSUN_RECUPERO`, `BACKUP_ARCHIVIATO`, `LOCK_ACQUISITO`, `LOCK_RILASCIATO`, `ERRORE` |
| `JRS-DIAG` | Diagnostica strutturata (`TESTO N=<n>`, opzionale `BYTE=<p>` o `ERR=<errno>`) |
| `JRS-SEQ` | `A`: progressivo scritto/duplicato; `Q`: progressivo trovato; altrimenti ultimo progressivo |
| `JRS-COUNT` | Numero movimenti validi |
| `JRS-LAST-CHK`, `JRS-LAST-TS` | Checksum e data/ora UTC dell'ultimo movimento valido |
| `JRS-STOCK(1..3)` | Giacenze di NITRO, CARBOLINE, KITZINC |
| `JRS-INIT(1..3)` | `S` se inventario iniziale presente |
| `JRS-FOUND` | `Q`: `S` o `N` |
| `JRS-TAIL-LEN` | Lunghezza coda incompleta (`movimenti.dat` o `soglie.dat`); con `R`, byte isolati |
| `JRS-PAGE-N`, `JRS-PAGE(1..20)` | `H`: record da 170 byte |

### 3.3 Interazione con transazione di recupero pendente

Prima di eseguire `V`, `S`, `H`, `A`, `Q` (sotto lock), MAGJRN carica `movimenti.dat.rec.tx`:
- manifest corrotto -> `RC-INTEGRITY` (`MANIFEST_CORROTTO`) su **tutte** le funzioni (inclusa `R`);
- manifest valido presente (transazione di recupero in corso):
  - `A` e `V` sono bloccate con `RC-JOURNAL-PARTIAL` (`RECUPERO_IN_CORSO`);
  - `S`, `H`, `Q` eseguono la lettura se il giornale e' leggibile, popolano `JRS-STOCK`/`JRS-COUNT` e restituiscono comunque `RC-JOURNAL-PARTIAL` (`RECUPERO_IN_CORSO`), oppure `RC-INTEGRITY`/`RC-IO-ERROR` se il giornale e' corrotto/illeggibile.

## 4. Scrittura (`A`) e canonizzazione OPID

Ordine dei controlli sotto lock:
1. Caricamento manifest: se presente o corrotto, blocco immediato.
2. Validazione richiesta: tipo, formato UUID (`CHECK-OPID-FORMAT` con flag locale), normalizzazione `FUNCTION LOWER-CASE(JRQ-OPID)`, materiale, `JRQ-QTY`/`JRQ-REF-SEQ` numerici, caratteri ASCII 32–126 del motivo, conversione `MAGTIME`, regole di quantita'.
3. Scansione e verifica completa di `movimenti.dat`. Qualunque esito != `RC-OK` blocca la scrittura (con `FILL-STATE` su `RC-JOURNAL-PARTIAL`).
4. Scansione completa di `soglie.dat` (inclusa validazione data/ora UTC e progressivo di eventuale coda). Qualunque esito != `RC-OK` blocca la scrittura (con `FILL-STATE` e `JRS-TAIL-LEN` su `RC-JOURNAL-PARTIAL`).
5. Controllo OPID globale (case-insensitive, sempre confrontato in minuscolo):
   - presente in `soglie.dat` -> `RC-OPID-CONFLICT` (`OPID_GIA_USATO_IN_SOGLIE`);
   - presente in `movimenti.dat` con contenuto identico (tipo, materiale, delta, rif, motivo, UTC) -> `RC-OK`, `DUPLICATO_IDENTICO`;
   - presente in `movimenti.dat` con contenuto diverso -> `RC-OPID-CONFLICT`.
6. Regole di business (sezione 5).
7. Costruzione record con OPID minuscolo canonico, calcolo checksum `MAGCHK`, `OPEN EXTEND` (o `OPEN OUTPUT` su stato `35`), singola `WRITE` da 171 byte, `CLOSE`, `MAG_FSYNC_FILE(movimenti.dat)` e (in caso di creazione) `MAG_FSYNC_DIR`.

## 5. Regole dei movimenti

| Tipo | Regole | Errore |
|---|---|---|
| `I` | `QTY >= 0` (0 ammesso), una sola per materiale | `RC-QTY-INVALID`, `RC-INIT-EXISTS` |
| `C` | `QTY > 0`, inventario iniziale presente | `RC-QTY-INVALID`, `RC-INIT-MISSING` |
| `U` | `QTY > 0`, inventario presente, `QTY <= giacenza` | `RC-QTY-INVALID`, `RC-INIT-MISSING`, `RC-INSUFFICIENT` |
| `R` | `delta != 0`, motivo non vuoto, inventario presente, giacenza finale >= 0 | `RC-ADJ-INVALID`, `RC-INIT-MISSING`, `RC-INSUFFICIENT` |
| `R` con rif. | `0 < REF <= ultimo progressivo`, stesso materiale del riferimento | `RC-ADJ-REF-NOTFOUND`, `RC-ADJ-REF-MATERIAL` |

Altre regole: UTC non decrescente (`RC-TS-ORDER`); giacenza massima 999.999.999 (`RC-QTY-INVALID`). Capacita' massima: 5.000 movimenti, 1.000 soglie, 6.000 OPID globali (`RC-IO-ERROR` con diagnostica `CAPACITA_*`).

## 6. Verifica del giornale e delle soglie

### 6.1 `movimenti.dat`
Letto byte per byte in unita' da 171 byte. Le prime `K` unita' complete devono soddisfare tutte le regole di classe, progressivo consecutivo, OPID unico (case-insensitive), materiale noto, UTC valida (1999–2100) e non decrescente, fuso entro ±840 minuti, checksum `MAGCHK`, regole semantiche. Una coda di `r` byte (1–170) e' incompleta (`RC-JOURNAL-PARTIAL`) se nessun byte e' LF, tutti i byte sono in classe per le posizioni `1..r` e, se `r >= 9`, i primi 9 byte sono uguali a `K + 1`. Ogni altra anomalia e' corruzione (`RC-INTEGRITY`).

### 6.2 `soglie.dat`
Letto byte per byte in unita' da 78 byte (77 + LF, senza checksum). Ogni unita' completa e' verificata su LF finale, classi byte 1–77, progressivo consecutivo, validita' calendario UTC (byte 46–59), materiale noto e unicita' globale OPID (case-insensitive). Una coda di `r` byte (1–77) verifica classi e, se `r >= 9`, progressivo atteso `NTHR + 1`; se valida restituisce `RC-JOURNAL-PARTIAL` con `JRS-TAIL-LEN = r`.

## 7. Recupero transazionale (`R`)

### 7.1 Manifest binario fisso (`movimenti.dat.rec.tx`, 416 byte esatti)
File binario a lunghezza fissa di 416 byte (nessun LF, nessuna lettura per righe testuali):

| Byte | Lunghezza | Campo | Vincolo |
|---|---|---|---|
| 1–8 | 8 | `TX-MAGIC` | `#MAGRTX2` |
| 9–20 | 12 | `TX-STATE` | `PREPARING`, `PREPARED`, `COMMITTING`, `COMMITTED`, `ROLLING_BACK`, `ROLLED_BACK` |
| 21–29 | 9 | `TX-REC-N` | Cifre `0–9` |
| 30–39 | 10 | `TX-REC-CHK` | Cifre `0–9` |
| 40–42 | 3 | `TX-TAIL-LEN` | Cifre `001–170` |
| 43–212 | 170 | `TX-FRAG` | Byte grezzi `0x00–0xFF` (`1..TX-TAIL-LEN`, `0x00` oltre) |
| 213–276 | 64 | `TX-ORIG-SHA256` | SHA-256 hex minuscolo dell'intero originale (`N*171 + TAIL`) |
| 277–340 | 64 | `TX-VALID-SHA256` | SHA-256 hex minuscolo della parte valida (`N*171`) |
| 341 | 1 | `TX-BAK-MODE` | `N` / `R` |
| 342 | 1 | `TX-ORF-DONE` | `N` / `S` |
| 343–345 | 3 | `TX-ORF-ROT` | Slot `.orfano.NNN` creato (`000–999`) |
| 346–405 | 60 | `TX-DIAG` | Diagnostica originale (ASCII 32–126) |
| 406–415 | 10 | `TX-CHK` | Checksum polinomiale (seme 5381, molt. 257, mod 4294967291) sui byte 1–405 |
| 416 | 1 | `TX-END` | `#` |

Aggiornamento atomico: scrittura `.rec.tx.tmp` -> `MAG_FSYNC_FILE` -> rilettura e verifica esatta 416 byte -> `MAG_RENAME_REPLACE` -> `MAG_FSYNC_DIR`.

### 7.2 Macchina a stati e verifiche byte-per-byte
1. **`IDLE`:** `SCAN-JOURNAL`. Se `RC-OK` -> `RECOVER-CLEAN-CASE` (controlla `CHECK-TRACES` su `.001–.999` se assente; archivia `.prerecupero` pendente). Se `RC-JOURNAL-PARTIAL`: calcola `TX-ORIG-SHA256` e `TX-VALID-SHA256`, esegue `ORPHAN-FIND-EXISTING` e pre-verifica slot liberi `.prerecupero.NNN` (1 o 2 slot) e `.orfano.NNN` (se serve rotazione). Se esauriti -> stop immediato (`ARCHIVI_BACKUP_ESAURITI` / `ARCHIVI_ORFANO_ESAURITI`) senza modificare nulla. Scrive `TX = PREPARING`.
2. **`PREPARING`:** verifica `SHA-256(M) == TX-ORIG-SHA256`; crea o riusa `.prerecupero` (confronto byte-per-byte `MAG_COMPARE_FILES` + `SHA-256`, `fsync` file e dir; vecchio backup diverso archiviato via `MAG_RENAME_NOREPLACE`); scrive `.nuovo`, `fsync`, verifica `MAG_COMPARE_FILES(.nuovo, .prerecupero, N*171)` + `TX-VALID-SHA256` + `SCAN-ALT`; aggiorna `.orfano` (vedi 7.3); aggiorna `TX = PREPARED`.
3. **`PREPARED`:** verifica `.prerecupero` e `.nuovo` (rigenera `.nuovo` da `.prerecupero` se mancante); aggiorna `TX = COMMITTING`.
4. **`COMMITTING`:** verifica `.prerecupero` (`TX-ORIG-SHA256`).
   - **Caso A (commit non avvenuto):** `MAG_COMPARE_FILES(M, .prerecupero, -1) == 1` e `SHA-256(M) == TX-ORIG-SHA256` -> esegue `MAG_RENAME_REPLACE(.nuovo -> M)` + `MAG_FSYNC_DIR`, poi valuta B/C.
   - **Caso B (commit valido):** `MAG_COMPARE_FILES(M, .prerecupero, N*171) == 1` e `SHA-256(M) == TX-VALID-SHA256` e `SCAN-JOURNAL(M) == RC-OK` -> aggiorna `TX = COMMITTED`.
   - **Caso C (anomalia):** salva diagnosi in `TX-DIAG`, aggiorna `TX = ROLLING_BACK` ed entra nel rollback.
5. **`COMMITTED`:** verifica coerenza `M`; archivia `.prerecupero` in `.prerecupero.NNN` via `MAG_RENAME_NOREPLACE` + `MAG_FSYNC_DIR`; rimuove temporanei e manifest (`MAG_UNLINK` + `MAG_FSYNC_DIR`); restituisce `RC-OK` (`RECUPERATO`).
6. **`ROLLING_BACK` -> `ROLLED_BACK` (rollback non distruttivo):** verifica `.prerecupero` (se corrotto -> `RC-INTEGRITY` `ROLLBACK_BACKUP_CORROTTO`, stop). Se `M` non coincide gia' byte-per-byte con `.prerecupero`, copia `.prerecupero` in `.rollback.tmp` -> `fsync` -> verifica `MAG_COMPARE_FILES` + `TX-ORIG-SHA256` -> `MAG_RENAME_REPLACE(.rollback.tmp -> M)` + `MAG_FSYNC_DIR` -> verifica finale su `M`. **`.prerecupero` rimane intatto.** Aggiorna `TX = ROLLED_BACK`, pulisce temporanei e manifest, restituisce `RC-IO-ERROR` (`ROLLBACK_OK:<TX-DIAG>`).

### 7.3 Archivio orfani e continuita' dopo rotazione
Formato blocchi:
- `#ORFANO SEQ-ATTESO=<9> OFFSET=<12> LEN=<3>` + LF + `<LEN byte>` + LF + `#FINE` + LF
- `#PARZIALE LEN=<9>` + LF + `<LEN byte>` + LF + `#FINE` + LF

`ORPHAN-FIND-EXISTING` cerca il blocco serializzato esatto (`WS-NEWBLK`, confronto byte-per-byte su intestazione + **tutti i byte del payload** + terminatore) prima in `movimenti.dat.orfano` e poi in tutti gli archivi `movimenti.dat.orfano.001`–`.999`. Il nuovo blocco viene accodato solo se assente da tutta la catena (`WS-O-HAVE = "N"`). Se `movimenti.dat.orfano` supererebbe 32.768 byte, viene ruotato atomicamente in `.orfano.NNN` tramite `MAG_RENAME_NOREPLACE` prima di installare `.orfano.nuovo`.

### 7.4 Procedura operativa di recupero manuale (manifest corrotto o backup non verificabile)
Su `MANIFEST_CORROTTO`, `ROLLBACK_BACKUP_CORROTTO` o `POST_COMMIT_ALTERATO`, MAGJRN restituisce `RC-INTEGRITY` (`10`), blocca tutte le operazioni e **non modifica ne' cancella alcun file**.

1. Fermare tutti i processi sulla directory dati e creare una copia forense immutabile (`cp -a <dir> <dir>_forensic_<timestamp>`), registrando `ls -la` e `sha256sum` di tutti i file.
2. Su una **copia di lavoro separata**, verificare l'integrita' e la coerenza mutua di **tutti** i file coinvolti: `movimenti.dat`, `soglie.dat`, `.prerecupero`, `.nuovo`, `.rollback.tmp`, `.orfano` e `.orfano.001`–`.999`.
3. **Gate decisionale (divieto di spostare `.rec.tx` e riavviare `R` senza prova completa):**
   - **Caso 1 (pre-commit dimostrato coerente):** `movimenti.dat` e' `RC 11`, `soglie.dat` integro, `.prerecupero` (se presente) identico byte-per-byte a `movimenti.dat`, tutti gli `.orfano*` validi, nessun temporaneo incoerente -> solo allora archiviare `.rec.tx` in quarantena esterna e avviare `R`, validando con `V` (`RC 0`).
   - **Caso 2 (post-commit dimostrato coerente):** `movimenti.dat` e' `RC 0`, `soglie.dat` integro, `movimenti.dat == prerecupero[1..N*171]` byte-per-byte, coda gia' presente in `.orfano*`, tutti gli `.orfano*` validi -> archiviare manualmente `.prerecupero` nel primo `.NNN` libero (senza sovrascrivere), spostare `.rec.tx` e temporanei in quarantena esterna, validare con `V` (`RC 0`).
   - **Stato non dimostrabile (qualsiasi incoerenza, hash non riconciliabile, `RC 10` su giornale o orfano):** **STOP.** Non spostare `.rec.tx`, non lanciare `R`. Procedere a ricostruzione manuale fuori linea dalla copia forense e dall'ultimo backup esterno certificato / `.prerecupero.NNN`.

## 8. Unicita' globale OPID e interazione con `soglie.dat`

Protocollo comune invariato (`K` -> `Q` -> check `soglie.dat` -> append -> `U`), rafforzato dalla normalizzazione `LOWER-CASE` degli OPID e dal controllo `MAG_LOCK_SAME_TARGET` su `K`/`U`.

## 9. Lock e modulo POSIX (`src/mag_posix.c`)

`src/mag_posix.c` espone 11 primitive POSIX pure (`PIC S9(9) COMP-5` / `PIC S9(18) COMP-5` / `PIC X(256)`):
- `MAG_LOCK_ACQUIRE`: `F_OFD_SETLK` **obbligatorio** (errore di compilazione se assente; `ENOTSUP` a runtime se non supportato; nessun fallback `F_SETLK`); tabella da 16 slot `(fd, dev, ino, owner)` protetta da `pthread_mutex_t`; `O_CREAT | O_RDWR | O_CLOEXEC | O_NOFOLLOW` (mai `O_TRUNC`); verifica post-lock `lstat(path) == fstat(fd)` (`ESTALE`). **Divieto assoluto** di rimuovere o sostituire `magazzino.lock` durante l'uso.
- `MAG_LOCK_RELEASE`: verifica `pthread_equal(owner, pthread_self())`; libera lo slot prima di restituire l'esito di `close(fd)` (nessuno slot zombie).
- `MAG_LOCK_SAME_TARGET`: confronta `(st_dev, st_ino)` per supportare percorsi equivalenti e symlink di directory genitore.
- `MAG_FSYNC_FILE`: apre `O_RDWR | O_CLOEXEC | O_NOFOLLOW` (compatibilita' Linux), verifica corrispondenza `(st_dev, st_ino)` pre-open e post-`fsync` (`ESTALE` se mutato), rifiuta inode in tabella lock, `fsync` (retry `EINTR`) + `close` verificato.
- `MAG_FSYNC_DIR`: `O_RDONLY | O_DIRECTORY | O_CLOEXEC`, `fsync` + `close` verificato.
- `MAG_RENAME_REPLACE`: `rename()` atomico con sostituzione (solo `movimenti.dat`, `.orfano`, `.rec.tx`).
- `MAG_RENAME_NOREPLACE`: `renameat2(..., RENAME_NOREPLACE)` (`EEXIST` -> `POSIX_RC_EXISTS=6` se inode diversi); fallback POSIX `link(src, dst)` -> `fsync(dst_dir)` -> `unlink(src)` -> `fsync(src_dir)` (anche su `EOPNOTSUPP`, sincronizzando entrambe le directory se distinte). Idempotente dopo crash post-`link`: se `src` e `dst` esistono entrambi come file regolari sullo stesso `(st_dev, st_ino)`, completa `fsync(dst_dir) -> unlink(src) -> fsync(src_dir)`; se `src` manca (`ENOENT`), non assume mai completamento.
- `MAG_UNLINK`, `MAG_FILE_EXISTS` (`lstat`).
- `MAG_SHA256_FILE` (FIPS 180-4 interno) e `MAG_COMPARE_FILES`: verifica pre- e post-lettura (`fstat` + `lstat` su `size`, `mtim`, `ctim`, `dev`, `ino`, `total_read`) -> `ESTALE` su qualsiasi mutazione concorrente. Quando `exp_len >= 0`, `MAG_COMPARE_FILES` richiede `size(path_a) == exp_len` e `size(path_b) >= exp_len`. Limite reale: la protezione da mutazioni in-place di pari dimensione dentro lo stesso tick coarse del kernel (~1–4 ms) resta garantita in via primaria dal lock `F_OFD_SETLK`.

Modello multi-thread: `MAGJRN.cob` usa `WORKING-STORAGE` statica e non e' rientrante tra thread; il chiamante (es. JNI) deve serializzare le chiamate nello stesso processo.

## 10. Codici di ritorno (da `MAGDEF.cpy` v0.2, invariati)

| Codice | Nome | Uso in MAGJRN v0.2 |
|---|---|---|
| 0 | `RC-OK` | Successo, `DUPLICATO_IDENTICO`, `NESSUN_RECUPERO`, `BACKUP_ARCHIVIATO` |
| 1 | `RC-USAGE` | Funzione/tipo non validi, `JRQ-DIR` con `0x00`, `FROM-SEQ`/`COUNT`/`REF-SEQ` non numerici, rif. su tipo != R, motivo con caratteri non ammessi |
| 2 | `RC-MAT-UNKNOWN` | Materiale non in tabella |
| 3 | `RC-QTY-INVALID` | Quantita' non numerica/non valida, giacenza oltre 999.999.999 |
| 4 | `RC-INSUFFICIENT` | Giacenza insufficiente (< 0) |
| 5 | `RC-TS-INVALID` | Timestamp ISO rifiutato da `MAGTIME` |
| 6 | `RC-OPID-CONFLICT` | OPID gia' usato (case-insensitive) con contenuto diverso o in `soglie.dat` |
| 7 | `RC-INIT-EXISTS` | Seconda `I` per stesso materiale |
| 8 | `RC-INIT-MISSING` | `C`/`U`/`R` senza `I` precedente |
| 9 | `RC-ADJ-INVALID` | Rettifica con delta 0, motivo vuoto o caratteri non ammessi |
| 10 | `RC-INTEGRITY` | Corruzione giornale, soglie, orfano, manifest (`MANIFEST_CORROTTO`), backup (`ROLLBACK_BACKUP_CORROTTO`), verifica post-commit |
| 11 | `RC-JOURNAL-PARTIAL` | Coda incompleta (`movimenti.dat` o `soglie.dat`) o transazione pendente (`RECUPERO_IN_CORSO`) |
| 12 | `RC-IO-ERROR` | Errori I/O, `fsync`, `close`, `rename`, `unlink`, archivi esauriti, capacita' superata, rollback eseguito (`ROLLBACK_OK:...`) |
| 13 | `RC-LOCKED` | Lock occupato o operazione su directory diversa con `K` attivo |
| 14 | `RC-THRESHOLD-BAD` | Non usato da MAGJRN |
| 15 | `RC-TS-ORDER` | Timestamp decrescente |
| 16 | `RC-ADJ-REF-NOTFOUND` | Riferimento inesistente |
| 17 | `RC-ADJ-REF-MATERIAL` | Riferimento di altro materiale |
| 18 | `RC-OPID-INVALID` | OPID non UUID testuale |

## 11. Verifiche obbligatorie in ambiente GnuCOBOL

Rimangono da verificare su compilazione ed esecuzione reale (x86-64 e ARM64): risoluzione `COPY "MAGDEF.cpy"` contro i 4 originali approvati, vettori `G6`/`R7` sul vero `MAGCHK.cob`, e misure `T-PERF-*` / runtime su ARM64.

Hardening aggiuntivo (branch `hardening/MAGJRN-v0.2-contract-compat`):
- **`HARD-01`:** ogni `OPEN` COBOL su file dati o temporanei e' preceduto da verifica `CHECK-EXISTS-POSIX` (`lstat` + rifiuto symlink/directory/errori).
- **`HARD-02`:** l'incapsulamento in `#PARZIALE` e' rifiutato con `RC-IO-ERROR` (`ORFANO_CAPACITA`) se i byte troncati superano `32.000` o il file totale supererebbe `32.768`.
- **Matrice contratti:** vedere `docs/MAGJRN_COMPATIBILITY_MATRIX.md` per la distinzione tra verifiche su originali, su `tests/contract_ref/`, su `tests/stubs/` e aspetti ancora non verificati.

