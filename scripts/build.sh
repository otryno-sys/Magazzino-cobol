#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BUILD="$ROOT/build"
mkdir -p "$BUILD"

GREEN='\033[32m'
RED='\033[31m'
RESET='\033[0m'

# Seleziona copybook e moduli approvati se presenti; altrimenti stub sintetici separati
if [[ -f "$ROOT/copy/MAGDEF.cpy" && -f "$ROOT/copy/MAGJRNIF.cpy" && -f "$ROOT/src/MAGTIME.cob" && -f "$ROOT/src/MAGCHK.cob" ]]; then
    COPY_DIR="$ROOT/copy"
    MAGTIME_SRC="$ROOT/src/MAGTIME.cob"
    MAGCHK_SRC="$ROOT/src/MAGCHK.cob"
    echo "[BUILD] Moduli approvati reali rilevati in copy/ e src/"
else
    COPY_DIR="$ROOT/tests/stubs"
    MAGTIME_SRC="$ROOT/tests/stubs/MAGTIME.cob"
    MAGCHK_SRC="$ROOT/tests/stubs/MAGCHK.cob"
    echo "[BUILD] ATTENZIONE: moduli approvati non presenti in copy/src -> uso stub sintetici in tests/stubs/"
fi

echo "[1/5] Compilazione C x86-64 (produzione + test hooks)"
gcc -std=c11 -O2 -Wall -Wextra -Werror -pthread -fPIC \
    -c "$ROOT/src/mag_posix.c" -o "$BUILD/mag_posix.o"
gcc -std=c11 -O0 -g -Wall -Wextra -Werror -pthread -fPIC \
    -DMAG_POSIX_TEST_HOOKS \
    -c "$ROOT/src/mag_posix.c" -o "$BUILD/mag_posix_test.o"

echo "[2/5] Cross-compilazione C ARM64 (se aarch64-linux-gnu-gcc disponibile)"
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

echo "[3/5] Compilazione moduli COBOL (produzione + -DTEST-HOOKS -fec=data)"
cobc -c -free -I "$COPY_DIR" -Wall -O2 "$MAGTIME_SRC" -o "$BUILD/MAGTIME.o"
cobc -c -free -I "$COPY_DIR" -Wall -O2 "$MAGCHK_SRC"  -o "$BUILD/MAGCHK.o"
cobc -c -free -I "$COPY_DIR" -Wall -O2 "$ROOT/src/MAGJRN.cob" -o "$BUILD/MAGJRN.o"
cobc -c -free -I "$COPY_DIR" -Wall -g -fec=data -DTEST-HOOKS \
    "$ROOT/src/MAGJRN.cob" -o "$BUILD/MAGJRN_test.o"

echo "[4/5] Collegamento eseguibili COBOL di test"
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

echo "[5/5] Compilazione suite C/POSIX e helper SHA-256"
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

echo -e "${GREEN}[BUILD OK]${RESET} Tutti gli artefatti compilati in $BUILD"
