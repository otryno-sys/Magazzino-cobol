# MAGJRN v0.2 — Rapporto di Validazione Finale (Fase 3)

**Data:** 2026-12-21  
**Branch Git:** `fix/MAGJRN-v0.2-audit` (nessun push, nessun merge in `main`)  
**Stato effettivo della validazione finale:** **NON COMPLETATA / BLOCCATA DA COMPONENTI APPROVATI ASSENTI**

> **Dichiarazione di conformità:** i test COBOL di seguito riportati sono stati eseguiti con gli stub sintetici in `tests/stubs/` perché i quattro componenti originali approvati non sono presenti nell'ambiente locale. Pertanto **la validazione finale di produzione NON è dichiarata superata**.

---

## 1. Ricerca locale e elenco dei file recuperati

È stata eseguita una ricerca esaustiva nell'ambiente locale accessibile:
- directory di lavoro e repository (`/home/antigravity/otryno-sys/Magazzino-cobol`);
- directory upload (`/home/antigravity/upload/`);
- directory di audit/scratch (`/home/antigravity/.gemini/jetski/brain/.../scratch/audit_magjrn/`);
- archivi ZIP locali (`find /home/antigravity /tmp -iname "*.zip"`);
- path di sistema (`/tmp`, `/var`, `/opt`, `/mnt`, `/srv`);
- cronologia Git locale e remota (`git branch -a`, `git tag -l`, `git stash list`, `git reflog --all`, `git rev-list --objects --all`, `git ls-remote origin`).

### 1.1 Componenti originali approvati recuperati: **0 su 4**

| Componente richiesto | Versione attesa | Esito ricerca | Provenienza / Note |
|---|---|---|---|
| `copy/MAGDEF.cpy` | v0.2 | **MANCANTE** | Non presente in upload, ZIP, filesystem locale né Git (`origin` vuoto). |
| `copy/MAGJRNIF.cpy` | v0.1 | **MANCANTE** | Non presente in upload, ZIP, filesystem locale né Git (`origin` vuoto). |
| `src/MAGTIME.cob` | v0.1 | **MANCANTE** | Non presente in upload, ZIP, filesystem locale né Git (`origin` vuoto). |
| `src/MAGCHK.cob` | v0.1 | **MANCANTE** | Non presente in upload, ZIP, filesystem locale né Git (`origin` vuoto). |

### 1.2 File omonimi presenti localmente (NON autentici — esclusi dalla produzione)

Gli unici file con tali nomi presenti nella VM sono gli **stub sintetici** creati durante la Fase 1 (`scratch/audit_magjrn/audit_stubs/`) e la Fase 2 (`tests/stubs/`), entrambi marcati esplicitamente `SYNTHETIC TEST STUB — NOT APPROVED PRODUCTION MODULE`. In conformità ai vincoli della Fase 3:
- **non sono stati copiati** in `copy/` o `src/`;
- **non sono stati dichiarati autentici**;
- **sono stati conservati** in `tests/stubs/`.

Nessuna alternativa autentica è risultata presente nell'ambiente locale. L'unico archivio ZIP presente (`/home/antigravity/upload/6d81ad3d-b30f-4058-a12c-bd577643189f/MAGJRN_v0.2_consegna.zip`) contiene esclusivamente i 6 file candidati MAGJRN v0.2.

---

## 2. Hash SHA-256

### 2.1 Sorgenti reali MAGJRN v0.2 (corretti in Fase 2) e archivio originale

| File | Tipo | SHA-256 |
|---|---|---|
| `src/MAGJRN.cob` | Sorgente reale (corretto Fase 2) | `a131c6af57ff640f3266eb388ea7df363baa75640f08207497c66df522ffd589` |
| `src/mag_posix.c` | Sorgente reale (corretto Fase 2) | `7dd603a454ca908881cb2aae77d19b4f99918ff361a2c99473be1897326c2dba` |
| `MAGJRN_v0.2_consegna.zip` | Consegna originale (immutata) | `f98b890378681bab457e3e7222366e783212547efed8f24ad728895cf476e437` |

### 2.2 Stub sintetici separati (`tests/stubs/` — NON di produzione)

| File | Tipo | SHA-256 |
|---|---|---|
| `tests/stubs/MAGDEF.cpy` | Stub sintetico | `83962e6e4876a817cb0b6b5462678a0f4a720690d2e9082ad4f85356e022eef0` |
| `tests/stubs/MAGJRNIF.cpy` | Stub sintetico | `2d0014e5e2a8ec25e88c718dcdbdddc809c6295c9edd0ddc6acab5884a19678d` |
| `tests/stubs/MAGTIME.cob` | Stub sintetico | `9aaf33cdb2d3c88e1c878bf67eb84dd7514e02b60bdd7ebaefc0dcc0ae856bf2` |
| `tests/stubs/MAGCHK.cob` | Stub sintetico | `8de67c82a9d46cfdaff3c617a40c10fba2d6b50f3bb411f6c997ee6e3c56b7bb` |

---

## 3. Risultati delle compilazioni

### 3.1 Compilazione su sorgenti reali (ZERO stub)

| Target | Comando | Esito | Note |
|---|---|---|---|
| `src/mag_posix.c` (x86-64 prod) | `gcc -std=c11 -O2 -Wall -Wextra -Werror -pthread -fPIC -c src/mag_posix.c` | **PASS** | 0 warning, 100% reale |
| `src/mag_posix.c` (x86-64 test) | `gcc -std=c11 -O0 -g -Wall -Wextra -Werror -DMAG_POSIX_TEST_HOOKS -c src/mag_posix.c` | **PASS** | 0 warning, 100% reale |
| `src/mag_posix.c` (ARM64 prod) | `aarch64-linux-gnu-gcc -std=c11 -O2 -Wall -Wextra -Werror -pthread -fPIC -c src/mag_posix.c` | **PASS** | 0 warning, 100% reale |
| `src/mag_posix.c` (ARM64 test) | `aarch64-linux-gnu-gcc -std=c11 -O0 -g -Wall -Wextra -Werror -DMAG_POSIX_TEST_HOOKS -c src/mag_posix.c` | **PASS** | 0 warning, 100% reale |
| `src/MAGJRN.cob` solo produzione (`-I copy`) | `cobc -c -free -I copy -Wall -O2 src/MAGJRN.cob` | **BLOCCATA (atteso)** | Fallisce per assenza di `copy/MAGDEF.cpy` — conferma che `tests/stubs/` non entra nella build di produzione |

### 3.2 Compilazione COBOL con stub sintetici (`-I tests/stubs`)

| Target | Comando | Esito | Note |
|---|---|---|---|
| `src/MAGJRN.cob` (prod, con stub) | `cobc -c -free -I tests/stubs -Wall -O2 src/MAGJRN.cob` | **PASS (con stub)** | 0 warning COBOL; non sostituisce la build con i 4 moduli reali |
| `src/MAGJRN.cob` (`-DTEST-HOOKS -fec=data`, con stub) | `cobc -c -free -I tests/stubs -Wall -g -fec=data -DTEST-HOOKS src/MAGJRN.cob` | **PASS (con stub)** | 0 warning COBOL; non sostituisce la build con i 4 moduli reali |

---

## 4. Risultati dei test

### 4.1 Test eseguiti su sorgenti REALI (zero stub)

| Suite | Esito | Dettaglio |
|---|---|---|
| C/POSIX (`tests/test_mag_posix.c` su `src/mag_posix.c`) | **56/56 PASS** | SHA-256 NIST, `F_OFD_SETLK` multi-thread/multi-processo/`SIGKILL`, 16 slot, symlink/hardlink, `MAG_FSYNC_FILE` (`AUD-10`), `MAG_RENAME_NOREPLACE` idempotenza e cross-dir (`AUD-03`/`AUD-06`), `MAG_COMPARE_FILES` |
| Verifica `strace` (`src/mag_posix.c`) | **4/4 PASS** | Confermate `F_OFD_SETLK`, `O_RDWR\|O_NOFOLLOW\|O_CLOEXEC`, `renameat2(RENAME_NOREPLACE)`, fallback cross-dir `link/unlink` |
| `T-SHA-03/04` (`src/mag_posix.c` vs `sha256sum`) | **11/11 PASS** | Dimensioni `0, 1, 55, 56, 63, 64, 65, 4095, 4096, 4097, 855000` byte |

### 4.2 Test eseguiti su `src/MAGJRN.cob` reale collegato a STUB SINTETICI (`tests/stubs/`)

> Questi test verificano la logica interna di `src/MAGJRN.cob` e le correzioni `AUD-01..AUD-12`, ma **NON certificano** l'integrazione con i 4 moduli approvati reali.

| Suite | Esito | Dettaglio |
|---|---|---|
| `T-REG-04` (`tests/test_reg04.cob`, `-fec=data`) | **PASS (con stub)** | `CASE1=01`, `CASE2=01`, 0 crash |
| `tests/run_regression.py` (`T-REG-*`, `AUD-01..05`, `AUD-07..09`, `T-FI-*`, `T-CONC`) | **51/51 PASS (con stub)** | Tutti i test di recupero, backup atomico (`B03..B05`), `PARSE-ONE-BLOCK`, `SCAN-ALT`, rollback (`R01..R04`) e concorrenza (4 processi x 25 append = 101 record) superati |

### 4.3 Test NON eseguibili in questo ambiente

1. **Compilazione, link ed esecuzione con i 4 componenti approvati reali** (`MAGDEF.cpy` v0.2, `MAGJRNIF.cpy` v0.1, `MAGTIME.cob` v0.1, `MAGCHK.cob` v0.1): bloccati per assenza dei file autentici.
2. **Verifica reale dei checksum `MAGCHK.cob` v0.1** (inclusi vettori `G6`=`3471530898` e `R7`=`0642283110` di `MAGJRN_TESTS.md`) e del parsing fusi orari in `MAGTIME.cob` v0.1.
3. **Esecuzione nativa ARM64** (`T-POS-05` runtime ARM64, `T-PERF` ARM64): host x86-64 senza `qemu-aarch64` o hardware ARM64.

---

## 5. Incompatibilità rilevate

Nessuna incompatibilità accertabile allo stato attuale per assenza dei 4 sorgenti approvati. Eventuali divergenze di nomi campi, clausole `PIC`/`USAGE`, parametri `CALL "MAGTIME"` / `CALL "MAGCHK"` o algoritmo di checksum potranno essere verificate solo dopo la consegna dei 4 file originali.

---

## 6. Cosa manca per completare la validazione finale

1. Fornire o caricare nel repository i quattro file originali approvati (immutati):
   - `copy/MAGDEF.cpy` (v0.2)
   - `copy/MAGJRNIF.cpy` (v0.1)
   - `src/MAGTIME.cob` (v0.1)
   - `src/MAGCHK.cob` (v0.1)
2. Rieseguire `./scripts/run_tests.sh` verificando il banner `[BUILD] Moduli approvati reali rilevati in copy/ e src/` (esclusione totale di `tests/stubs/`).
3. Verificare i vettori di checksum `G6`/`R7` contro il vero `src/MAGCHK.cob` e le conversioni timezone contro il vero `src/MAGTIME.cob`.
4. Eseguire la verifica runtime su target Linux ARM64 prima dell'eventuale merge in `main`.

---

## 7. Commit Git sul branch `fix/MAGJRN-v0.2-audit`

- `7a8a369` — `chore: import MAGJRN v0.2 baseline delivery and Phase 1 audit report`
- `c10af3f` — `fix(posix): resolve AUD-03, AUD-06, AUD-10 in mag_posix.c`
- `c540652` — `fix(cobol): resolve AUD-01, AUD-02, AUD-04, AUD-05 and related audit findings in MAGJRN.cob`
- `d6fe747` — `test: add automated C/POSIX, COBOL, fault-injection, and build/regression scripts`
- `a06b6d1` — `docs: update SPEC/CHANGELOG/BUILD and add MAGJRN_FIX_REPORT.md`
- *(commit corrente)* — `docs: add Phase 3 MAGJRN_FINAL_VALIDATION.md (blocked on missing approved components)`

---

## 8. Integrazione successiva — Hardening e dimostrazione di compatibilita' contratti

Sul branch `hardening/MAGJRN-v0.2-contract-compat` (baseline `fix/MAGJRN-v0.2-audit` preservata con tag `checkpoint/phase3-baseline` su `fd02708`):

- **Hardening applicato:** `HARD-01` (guardie anti-symlink/directory prima di ogni `OPEN` COBOL) e `HARD-02` (limite esplicito `32.000` byte su incapsulamento `#PARZIALE`).
- **Compatibilita' contratti (Livello 2 — NON originali approvati):** aggiunte implementazioni indipendenti del contratto in `tests/contract_ref/` (`MAGDEF.cpy`, `MAGJRNIF.cpy`, `MAGTIME.cob` ISO-8601/UTC/rollover, `MAGCHK.cob` stretto) e driver `tests/test_contract_compat.cob` (`31/31 PASS`). Gli stub minimali in `tests/stubs/` sono rimasti intatti.
- **Separazione build:** `./scripts/build.sh --prod` fallisce con exit `1` se mancano i 4 originali (nessun fallback silenzioso).
- **Risultati eseguiti (`./scripts/run_tests.sh`):**
  - `CHECK 0/6` (guardia `--prod`): **PASS** (rifiuto confermato senza originali)
  - `C_POSIX_SUITE` (sorgente reale): **56/56 PASS**
  - `strace` syscall POSIX (sorgente reale): **4/4 PASS**
  - `CONTRACT_COMPAT` (`tests/contract_ref/`): **31/31 PASS**
  - `T-REG-04` (`-fec=data`): **PASS**
  - `run_regression.py` (`MATRIX`, `T-TX-01`, `AUD-01..09`, `HARD-01/02`, `WS-REC-N=0`, `JRQ-DIR=SPACES`, `T-ORF-03`, `O03/O04`, `T-ARC-01..05`, `M/N/O/B/C/R/T`, `T-FI-PROD`, `T-SHA-03/04`, `STRESS` 6 processi x 25 append = 151 record): **64/64 PASS**
  - Build legacy `--stubs` + `T-REG-04`: **PASS**
- **SHA-256 finali:**
  - `src/MAGJRN.cob`: `4185acdf774e0b2f033fa1ed36923842af68e3015c18e26ee95b3ff8d7b76b26`
  - `src/mag_posix.c`: `7dd603a454ca908881cb2aae77d19b4f99918ff361a2c99473be1897326c2dba`
  - `tests/contract_ref/MAGDEF.cpy`: `89fbfe829fe8652f6e953c12e83be6420448c9546191f04736cc97939506892f`
  - `tests/contract_ref/MAGJRNIF.cpy`: `bc656e69795faa8bd4b65c574ba71bba53f68f120d6b39cc4d2e827dec787eff`
  - `tests/contract_ref/MAGTIME.cob`: `1793573866b3c94501c379fc5705eda1a7430094e72d54567371b8e22fb7c794`
  - `tests/contract_ref/MAGCHK.cob`: `c56b0bfbed8b2f99edf3a55fb2b728511f5de54a3f2993654f7289a4b337ad43`
- **Dettaglio completo:** vedere `docs/MAGJRN_COMPATIBILITY_MATRIX.md`.
- **Stato finale produzione:** ancora in attesa dei quattro file originali approvati per eseguire la validazione di Livello 1 (`./scripts/build.sh --prod && ./scripts/run_tests.sh`) e del target Linux ARM64 per la validazione runtime nativa.

---

## 9. Verifica avversaria e compatibilita' indipendente (`adversarial/MAGJRN-v0.2-compat-audit`)

Sul branch `adversarial/MAGJRN-v0.2-compat-audit` (tag preservati: `checkpoint/phase3-baseline` su `fd02708`, `checkpoint/phase4-hardening` su `766abca`; branch preservati: `fix/MAGJRN-v0.2-audit`, `hardening/MAGJRN-v0.2-contract-compat`):

- **Difetti reali riprodotti PRIMA del fix e risolti:**
  - `ADV-01` (CRITICO, `src/mag_posix.c`): self-rename e alias `/dir/foo -> /dir/./foo` cancellavano il file via `unlink(csrc)`.
  - `ADV-02` (ALTO, `src/MAGJRN.cob`): `READ-FILE` seguiva symlink su `movimenti.dat.orfano`; aggiunto `CHECK-EXISTS-POSIX` prima di `OPEN` e reset `MOVE "N" TO WS-EXISTS` in `WHEN "35"` (TOCTOU).
  - `ADV-03` (ALTO, `src/mag_posix.c`): `MAG_SHA256_FILE` e `MAG_COMPARE_FILES` sovrascrivevano `lstat` con `fstat` senza verificare `(st_dev, st_ino)`; ora rilevano sostituzioni concorrenti con `ESTALE`.
  - `ADV-04` (MEDIO, `src/mag_posix.c`): `MAG_RENAME_NOREPLACE` accettava sorgente symlink; ora restituisce `ELOOP` (e `EINVAL` per non regolari).
- **Nuove suite indipendenti e differenziali eseguite (`./scripts/run_tests.sh`, 8 stadi):**
  - `CHECK 0/8` (guardia `--prod` senza originali): **PASS**
  - `TEST 1/8` `C_POSIX_SUITE`: **62/62 PASS** (`ADV-01a..d`, `ADV-04`, `ADV-03` con `ESTALE` reale su race concorrente senza hook)
  - `TEST 2/8` `strace`: **4/4 PASS**
  - `TEST 3/8` `ABI_LAYOUT`: `ascii` (3584B, `SHIFT=0`, **52/52 PASS**), `ebcdic` (3584B, `SHIFT=0`, **52/52 PASS**), `sls` (3587B, `SHIFT=3`, **52/52 PASS**), `MAGJRN.cob` end-to-end con `JRS-STOCK SIGN LEADING SEPARATE` (3587B) **PASS**
  - `TEST 4/8` Oracoli differenziali indipendenti Python: `DIFF_MAGCHK` **451/451 PASS**, `DIFF_MAGTIME` **109/109 PASS**
  - `TEST 5/8` `CONTRACT_COMPAT`: **31/31 PASS**
  - `TEST 6/8` `T-REG-04 (-fec=data)`: **PASS** (`CASE1=01 CASE2=01`)
  - `TEST 7/8` `run_regression.py` (inclusi `INDEP_VALIDATOR`, `ADV-02`, `T-ERR-01..05`, `T-FI-B02`, `ADV-ENV`, `ADV-TX`, `ADV-IDEMP`, `ADV-ASCII`): **78/78 PASS**
  - `TEST 8/8` Build legacy `--stubs` + `T-REG-04`: **PASS**
- **SHA-256 finali (dopo i fix `ADV-01..ADV-04` e `READ-FILE` `WHEN "35"`):**
  - `src/MAGJRN.cob`: `a1c032b6160ad3e91a3d729fbef3d438eef5944b56549a22fed67a11ce95238b`
  - `src/mag_posix.c`: `2d0dd8ced92d0ebbc260c2f11b09c201fc570f7afa7a829766045c7503543933`
  - `tests/test_abi_cobol.cob`: `4f8e2e49bf33f4a4f451201188ff7f5b11e132786d654b179288f57ec3c31f41`
  - `tests/test_abi_layout.c`: `0bf6398863cf622bd9fce724d42f0f07b33f47156c34427bce2a0086169385c6`
  - `tests/harness_magchk.cob`: `58268bf84e1ff480188e1c164fc82b9f6284fa628e30f4481f2caeb20de68f93`
  - `tests/test_diff_magchk.py`: `aa91637456ea7874335c6849c7e82159b391ab77219a6589c0544f640034bbf4`
  - `tests/harness_magtime.cob`: `a8529e75cd71f5f75eec855312ed079d0e9a7b77ff24d1f2c2449c555a85faf4`
  - `tests/test_diff_magtime.py`: `4ebd4ad76def29a9b0a6e16569d6f89906b60d62456a16727f31842bf096574e`
  - `tests/test_mag_posix.c`: `6dbfde464e2868618987c8d113503915654ebb2b53c6a468613af39594987aea`
  - `tests/run_regression.py`: `963f99c26fadd58d01bf618e392d53729050d6595bb11714f12b60b8`
  - `scripts/build.sh`: `fbc1a83e08c7e889bbadf3ade6c792cbc034b2a0d4c59161e487554285e9d940`
  - `scripts/run_tests.sh`: `177ff0e9cdaf6c0eb2a7e7667f178afa518f78e4575c8c292995ae741de99442`
  - `tests/contract_ref/*` e `tests/stubs/*`: **invariati** rispetto alla Sezione 2.2 e Sezione 8.
- **Classificazione complessiva:** **BLOCCATA PER VALIDAZIONE FINALE DI PRODUZIONE** (mancano ancora i 4 sorgenti originali approvati e il runtime ARM64 nativo; nessun difetto critico/alto aperto sui sorgenti `src/MAGJRN.cob` e `src/mag_posix.c`).
- **Matrice aggiornata:** vedere `docs/MAGJRN_COMPATIBILITY_MATRIX.md`.


