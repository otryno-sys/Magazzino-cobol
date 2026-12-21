# MAGJRN v0.2 — Istruzioni di compilazione e verifica

## 1. Prerequisiti

- Sistema operativo: **Linux** (x86-64 o ARM64/Android) con **kernel >= 3.15** (supporto obbligatorio `F_OFD_SETLK` e `renameat2`).
- Compilatore C: `gcc` o `clang` con supporto C11 / POSIX.1-2008 e `pthread`.
- Compilatore COBOL: **GnuCOBOL** (`cobc` >= 3.1 raccomandato) con supporto `>>SOURCE FORMAT IS FREE`, `>>IF ... IS DEFINED`, `FUNCTION LOWER-CASE`, `FUNCTION ORD`, `COMP-5`.
- Strumenti di verifica: `strace`, `sha256sum`, `cmp`.

## 2. Struttura attesa del repository

```
copy/
  MAGDEF.cpy          (v0.2, invariato)
  MAGJRNIF.cpy        (v0.1, invariato)
src/
  MAGTIME.cob         (v0.1, invariato)
  MAGCHK.cob          (v0.1, invariato)
  MAGJRN.cob          (v0.2)
  mag_posix.c         (v0.2)
docs/
  MAGJRN_SPEC.md      (v0.2)
  MAGJRN_TESTS.md     (v0.2)
  MAGJRN_CHANGELOG.md (v0.2)
  MAGJRN_BUILD.md     (v0.2)
```

## 3. Build di produzione (senza ganci di fault injection)

```bash
# 1. Compilazione oggetto C (F_OFD_SETLK obbligatorio; nessun hook di test)
gcc -std=c11 -O2 -Wall -Wextra -Werror -pthread -fPIC \
    -c src/mag_posix.c -o build/mag_posix.o

# 2. Compilazione moduli COBOL (oggetto o libreria condivisa)
cobc -c -free -I copy -Wall -O2 src/MAGTIME.cob -o build/MAGTIME.o
cobc -c -free -I copy -Wall -O2 src/MAGCHK.cob  -o build/MAGCHK.o
cobc -c -free -I copy -Wall -O2 src/MAGJRN.cob  -o build/MAGJRN.o

# 3. Collegamento con un driver chiamante (es. TESTJRN.cob)
cobc -x -free -I copy -Wall -O2 \
    tests/TESTJRN.cob \
    build/MAGJRN.o build/MAGTIME.o build/MAGCHK.o build/mag_posix.o \
    -lpthread -o build/testjrn_prod
```

## 4. Build di test (con Fault Injection e controlli runtime `-fec=data`)

```bash
# 1. Compilazione oggetto C con hook POSIX (MAG_POSIX_FAIL_OP)
gcc -std=c11 -O0 -g -Wall -Wextra -Werror -pthread -fPIC \
    -DMAG_POSIX_TEST_HOOKS \
    -c src/mag_posix.c -o build/mag_posix_test.o

# 2. Compilazione MAGJRN con hook COBOL (MAGJRN_ABORT_AT) e check dati
cobc -c -free -I copy -Wall -g -fec=data -DTEST-HOOKS \
    src/MAGJRN.cob -o build/MAGJRN_test.o

# 3. Collegamento eseguibile di test
cobc -x -free -I copy -Wall -g -fec=data \
    tests/TESTJRN.cob \
    build/MAGJRN_test.o build/MAGTIME.o build/MAGCHK.o build/mag_posix_test.o \
    -lpthread -o build/testjrn_fi
```

## 5. Verifiche prioritarie da eseguire dopo la compilazione

1. **Compilazione pulita:** verificare assenza di errori/warning su `gcc -Wall -Wextra -Werror` e `cobc -Wall` (incluse tutte le definizioni di `MAGDEF.cpy` e `MAGJRNIF.cpy`).
2. **Test unitari C (`mag_posix.c`):** compilare ed eseguire un driver C con `-lpthread` per `T-POS-02..05`, `T-SHA-01..06` e `T-REN-FB-01..03`.
3. **Verifica `strace`:**
   ```bash
   strace -f -e trace=openat,fcntl,fsync,fdatasync,rename,renameat2,link,unlink \
       ./build/testjrn_prod ...
   ```
   Verificare:
   - `fcntl(..., F_OFD_SETLK, ...)` sul lock senza `O_TRUNC`;
   - `openat(..., O_RDWR|O_CLOEXEC|O_NOFOLLOW)` + `fsync() = 0` in `MAG_FSYNC_FILE`;
   - `renameat2(..., RENAME_NOREPLACE)` per gli archivi `.001..999` (e `link -> fsync -> unlink -> fsync` in `T-REN-FB-*`).
4. **Suite completa `MAGJRN_TESTS.md`:** eseguire `3.1–3.14` (inclusi `T-CONC-01..07` su 2+ processi e `T-FI-*` sulla build `-DTEST-HOOKS`, oltre a `T-FI-PROD` sulla build di produzione).
5. **Misura prestazioni (`T-PERF-01/02`):** registrare i tempi con 100, 1.000 e 5.000 movimenti su Linux x86-64 e ARM64.

## 6. Script automatici di build e regressione

```bash
# Build rigorosa di produzione: richiede i 4 originali in copy/ e src/ (fallisce se mancano)
./scripts/build.sh --prod

# Build di compatibilita' con implementazioni indipendenti del contratto (tests/contract_ref/)
./scripts/build.sh --contract

# Build legacy con stub minimali (tests/stubs/)
./scripts/build.sh --stubs

# Suite completa: guardia --prod + C/POSIX + strace + test_contract_compat + T-REG-04 (-fec=data)
#                 + regressione/adversarial/FI/stress 6 processi + verifica legacy --stubs
./scripts/run_tests.sh
```

`scripts/build.sh` non applica mai alcun fallback silenzioso in modalita' `--prod`. Gli artefatti intermedi generati da `cobc -g` vengono confinati in `build/`.


