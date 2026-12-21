#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BUILD="$ROOT/build"
mkdir -p "$BUILD"

GREEN='\033[32m'
RED='\033[31m'
YELLOW='\033[33m'
RESET='\033[0m'

MODE="auto"
if [[ $# -gt 0 ]]; then
    case "$1" in
        --prod)     MODE="prod" ;;
        --contract) MODE="contract" ;;
        --stubs)    MODE="stubs" ;;
        -h|--help)
            echo "Uso: $0 [--prod | --contract | --stubs]"
            echo "  --prod      Build rigorosa di produzione (richiede i 4 originali in copy/ e src/)"
            echo "  --contract  Build con implementazioni indipendenti del contratto (tests/contract_ref/)"
            echo "  --stubs     Build con stub minimali legacy (tests/stubs/)"
            echo "  (nessuno)   Usa gli originali se presenti; altrimenti tests/contract_ref/"
            exit 0
            ;;
        *)
            echo -e "${RED}[ERROR]${RESET} Opzione sconosciuta: $1" >&2
            exit 2
            ;;
    esac
fi

HAS_REAL=0
if [[ -f "$ROOT/copy/MAGDEF.cpy" && -f "$ROOT/copy/MAGJRNIF.cpy" && -f "$ROOT/src/MAGTIME.cob" && -f "$ROOT/src/MAGCHK.cob" ]]; then
    HAS_REAL=1
fi

if [[ "$MODE" == "prod" ]]; then
    if [[ "$HAS_REAL" -ne 1 ]]; then
        echo -e "${RED}[BUILD BLOCKED]${RESET} Modalita' --prod richiede i quattro componenti originali approvati:" >&2
        for f in "$ROOT/copy/MAGDEF.cpy" "$ROOT/copy/MAGJRNIF.cpy" "$ROOT/src/MAGTIME.cob" "$ROOT/src/MAGCHK.cob"; do
            [[ -f "$f" ]] || echo "  MANCANTE: ${f#$ROOT/}" >&2
        done
        echo "Nessun fallback a tests/contract_ref/ o tests/stubs/ consentito in --prod." >&2
        exit 1
    fi
    RESOLVED="prod"
elif [[ "$MODE" == "contract" ]]; then
    RESOLVED="contract"
elif [[ "$MODE" == "stubs" ]]; then
    RESOLVED="stubs"
else
    if [[ "$HAS_REAL" -eq 1 ]]; then
        RESOLVED="prod"
    else
        RESOLVED="contract"
    fi
fi

case "$RESOLVED" in
    prod)
        COPY_DIR="$ROOT/copy"
        MAGTIME_SRC="$ROOT/src/MAGTIME.cob"
        MAGCHK_SRC="$ROOT/src/MAGCHK.cob"
        echo -e "${GREEN}[BUILD MODE: PROD]${RESET} Componenti originali approvati rilevati in copy/ e src/ (zero stub)"
        ;;
    contract)
        COPY_DIR="$ROOT/tests/contract_ref"
        MAGTIME_SRC="$ROOT/tests/contract_ref/MAGTIME.cob"
        MAGCHK_SRC="$ROOT/tests/contract_ref/MAGCHK.cob"
        echo -e "${YELLOW}[BUILD MODE: CONTRACT_REF]${RESET} ATTENZIONE: NON e' una build di produzione con gli originali approvati."
        echo "  Usa implementazioni indipendenti del contratto in tests/contract_ref/"
        ;;
    stubs)
        COPY_DIR="$ROOT/tests/stubs"
        MAGTIME_SRC="$ROOT/tests/stubs/MAGTIME.cob"
        MAGCHK_SRC="$ROOT/tests/stubs/MAGCHK.cob"
        echo -e "${YELLOW}[BUILD MODE: STUBS]${RESET} ATTENZIONE: build legacy con stub minimali in tests/stubs/"
        ;;
esac

echo "[1/6] Compilazione C x86-64 (produzione + test hooks)"
gcc -std=c11 -O2 -Wall -Wextra -Werror -pthread -fPIC \
    -c "$ROOT/src/mag_posix.c" -o "$BUILD/mag_posix.o"
gcc -std=c11 -O0 -g -Wall -Wextra -Werror -pthread -fPIC \
    -DMAG_POSIX_TEST_HOOKS \
    -c "$ROOT/src/mag_posix.c" -o "$BUILD/mag_posix_test.o"

echo "[2/6] Cross-compilazione C ARM64 (se aarch64-linux-gnu-gcc disponibile)"
if command -v aarch64-linux-gnu-gcc >/dev/null 2>&1; then
    aarch64-linux-gnu-gcc -std=c11 -O2 -Wall -Wextra -Werror -pthread -fPIC \
        -c "$ROOT/src/mag_posix.c" -o "$BUILD/mag_posix_arm64.o"
    aarch64-linux-gnu-gcc -std=c11 -O0 -g -Wall -Wextra -Werror -pthread -fPIC \
        -DMAG_POSIX_TEST_HOOKS \
        -c "$ROOT/src/mag_posix.c" -o "$BUILD/mag_posix_arm64_test.o"
    echo -e "${GREEN}[OK]${RESET} Cross-compilazione ARM64 completata (0 warning)"
else
    echo "[SKIP] aarch64-linux-gnu-gcc non disponibile"
fi

echo "[3/6] Compilazione moduli COBOL (produzione + -DTEST-HOOKS -fec=data)"
(
    cd "$BUILD"
    cobc -c -free -I "$COPY_DIR" -Wall -O2 "$MAGTIME_SRC" -o "$BUILD/MAGTIME.o"
    cobc -c -free -I "$COPY_DIR" -Wall -O2 "$MAGCHK_SRC"  -o "$BUILD/MAGCHK.o"
    cobc -c -free -I "$COPY_DIR" -Wall -O2 "$ROOT/src/MAGJRN.cob" -o "$BUILD/MAGJRN.o"
    cobc -c -free -I "$COPY_DIR" -Wall -g -fec=data -DTEST-HOOKS \
        "$ROOT/src/MAGJRN.cob" -o "$BUILD/MAGJRN_test.o"
)

echo "[4/6] Collegamento eseguibili COBOL di test"
(
    cd "$BUILD"
    cobc -x -free -I "$COPY_DIR" -Wall -O2 \
        "$ROOT/tests/TESTJRN.cob" \
        "$BUILD/MAGJRN.o" "$BUILD/MAGTIME.o" "$BUILD/MAGCHK.o" "$BUILD/mag_posix.o" \
        -lpthread -o "$BUILD/testjrn_prod"

    cobc -x -free -I "$COPY_DIR" -Wall -g -fec=data \
        "$ROOT/tests/TESTJRN.cob" \
        "$BUILD/MAGJRN_test.o" "$BUILD/MAGTIME.o" "$BUILD/MAGCHK.o" "$BUILD/mag_posix_test.o" \
        -lpthread -o "$BUILD/testjrn_fi"

    cobc -x -free -I "$COPY_DIR" -Wall -g -fec=data \
        "$ROOT/tests/test_reg04.cob" \
        "$BUILD/MAGJRN_test.o" "$BUILD/MAGTIME.o" "$BUILD/MAGCHK.o" "$BUILD/mag_posix_test.o" \
        -lpthread -o "$BUILD/test_reg04"
)

echo "[5/6] Compilazione driver contratti, ABI layout e harness differenziali"
if [[ "$RESOLVED" == "contract" || "$RESOLVED" == "prod" ]]; then
    (
        cd "$BUILD"
        cobc -x -free -I "$COPY_DIR" -Wall -O2 \
            "$ROOT/tests/test_contract_compat.cob" \
            "$BUILD/MAGTIME.o" "$BUILD/MAGCHK.o" \
            -o "$BUILD/test_contract_compat"

        # Harness differenziali (-fec=data) per MAGCHK e MAGTIME
        cobc -x -free -I "$COPY_DIR" -Wall -g -fec=data \
            "$ROOT/tests/harness_magchk.cob" "$BUILD/MAGCHK.o" \
            -o "$BUILD/harness_magchk"
        cobc -x -free -I "$COPY_DIR" -Wall -g -fec=data \
            "$ROOT/tests/harness_magtime.cob" "$BUILD/MAGTIME.o" \
            -o "$BUILD/harness_magtime"

        # ABI layout verifier: ASCII (3584B), EBCDIC (3584B), SLS (3587B)
        cobc -c -free -I "$COPY_DIR" -Wall -O2 -fsign=ascii \
            "$ROOT/tests/test_abi_cobol.cob" -o "$BUILD/test_abi_cobol_ascii.o"
        cobc -c -free -I "$COPY_DIR" -Wall -O2 -fsign=ebcdic \
            "$ROOT/tests/test_abi_cobol.cob" -o "$BUILD/test_abi_cobol_ebcdic.o"

        mkdir -p "$BUILD/alt_sls_copy"
        cp "$COPY_DIR/MAGDEF.cpy" "$BUILD/alt_sls_copy/MAGDEF.cpy"
        sed 's/JRS-STOCK           PIC S9(9) OCCURS 3 TIMES\./JRS-STOCK           PIC S9(9) SIGN LEADING SEPARATE OCCURS 3 TIMES./' \
            "$COPY_DIR/MAGJRNIF.cpy" > "$BUILD/alt_sls_copy/MAGJRNIF.cpy"
        cobc -c -free -I "$BUILD/alt_sls_copy" -Wall -O2 -fsign=ascii \
            "$ROOT/tests/test_abi_cobol.cob" -o "$BUILD/test_abi_cobol_sls.o"
        cobc -c -free -I "$BUILD/alt_sls_copy" -Wall -O2 -fsign=ascii \
            "$ROOT/src/MAGJRN.cob" -o "$BUILD/MAGJRN_sls.o"
        cobc -x -free -I "$BUILD/alt_sls_copy" -Wall -O2 -fsign=ascii \
            "$ROOT/tests/TESTJRN.cob" \
            "$BUILD/MAGJRN_sls.o" "$BUILD/MAGTIME.o" "$BUILD/MAGCHK.o" "$BUILD/mag_posix.o" \
            -lpthread -o "$BUILD/testjrn_sls"
    )
    gcc -std=c11 -O2 -Wall -Wextra -Werror \
        "$ROOT/tests/test_abi_layout.c" "$BUILD/test_abi_cobol_ascii.o" \
        -lcob -o "$BUILD/test_abi_layout_ascii"
    gcc -std=c11 -O2 -Wall -Wextra -Werror \
        "$ROOT/tests/test_abi_layout.c" "$BUILD/test_abi_cobol_ebcdic.o" \
        -lcob -o "$BUILD/test_abi_layout_ebcdic"
    gcc -std=c11 -O2 -Wall -Wextra -Werror \
        "$ROOT/tests/test_abi_layout.c" "$BUILD/test_abi_cobol_sls.o" \
        -lcob -o "$BUILD/test_abi_layout_sls"
else
    echo "[SKIP] test_contract_compat / ABI / harness saltati in modalita' --stubs"
fi

echo "[6/6] Compilazione suite C/POSIX e helper SHA-256"
gcc -std=c11 -O0 -g -Wall -Wextra -Werror -pthread \
    "$ROOT/tests/test_mag_posix.c" "$BUILD/mag_posix_test.o" \
    -lpthread -o "$BUILD/test_mag_posix"

cat > "$BUILD/test_sha_bounds.c" << 'EOF'
#include <stdio.h>
#include <stdint.h>
#include <string.h>
void MAG_SHA256_FILE(const char *path, const int32_t *path_len,
                     const int64_t *exp_len, char *out_hex,
                     int32_t *out_rc, int32_t *out_errno);
int main(int argc, char **argv) {
    (void)argc;
    char hex[65] = {0};
    int32_t len = (int32_t)strlen(argv[1]), rc = -1, err = -1;
    int64_t elen = -1;
    MAG_SHA256_FILE(argv[1], &len, &elen, hex, &rc, &err);
    printf("%d %d %.64s\n", rc, err, hex);
    return rc;
}
EOF
gcc -std=c11 -O2 -Wall -Wextra -Werror \
    "$BUILD/test_sha_bounds.c" "$BUILD/mag_posix.o" \
    -lpthread -o "$BUILD/test_sha_bounds"

echo -e "${GREEN}[BUILD OK]${RESET} Modalita'=$RESOLVED | Artefatti in $BUILD"
