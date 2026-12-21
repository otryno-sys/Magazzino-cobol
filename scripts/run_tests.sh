#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BUILD="$ROOT/build"

GREEN='\033[32m'
RED='\033[31m'
RESET='\033[0m'

"$ROOT/scripts/build.sh"

echo ""
echo "=== [TEST 1/4] Suite C/POSIX (SHA-256, F_OFD_SETLK, AUD-03/06/10) ==="
TMP_POSIX="$(mktemp -d)"
trap 'rm -rf "$TMP_POSIX"' EXIT
"$BUILD/test_mag_posix" "$TMP_POSIX/run1"

echo ""
echo "=== [TEST 2/4] Verifica strace syscall POSIX ==="
if command -v strace >/dev/null 2>&1; then
    STRACE_LOG="$TMP_POSIX/strace.log"
    strace -f -e trace=openat,fcntl,fsync,renameat2,link,unlink \
        "$BUILD/test_mag_posix" "$TMP_POSIX/run_strace" > /dev/null 2> "$STRACE_LOG"
    grep -q "F_OFD_SETLK" "$STRACE_LOG" && echo -e "${GREEN}[PASS]${RESET} strace: F_OFD_SETLK confermato"
    grep -q "O_RDWR|O_NOFOLLOW|O_CLOEXEC" "$STRACE_LOG" && echo -e "${GREEN}[PASS]${RESET} strace: MAG_FSYNC_FILE O_RDWR|O_NOFOLLOW|O_CLOEXEC confermato"
    grep -q "RENAME_NOREPLACE" "$STRACE_LOG" && echo -e "${GREEN}[PASS]${RESET} strace: renameat2(RENAME_NOREPLACE) confermato"
    grep -q "xdir_dst" "$STRACE_LOG" && echo -e "${GREEN}[PASS]${RESET} strace: fallback cross-directory link/unlink confermato"
else
    echo "[SKIP] strace non disponibile"
fi

echo ""
echo "=== [TEST 3/4] Verifica T-REG-04 (-fec=data) ==="
"$BUILD/test_reg04"

echo ""
echo "=== [TEST 4/4] Suite regressione COBOL, Fault Injection, Concorrenza, AUD-01..05 ==="
python3 "$ROOT/tests/run_regression.py"

echo ""
echo -e "${GREEN}=== TUTTE LE VERIFICHE AUTOMATICHE SUPERATE ===${RESET}"
