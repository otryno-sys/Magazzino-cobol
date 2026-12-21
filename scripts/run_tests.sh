#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BUILD="$ROOT/build"

GREEN='\033[32m'
RED='\033[31m'
YELLOW='\033[33m'
RESET='\033[0m'

HAS_REAL=0
if [[ -f "$ROOT/copy/MAGDEF.cpy" && -f "$ROOT/copy/MAGJRNIF.cpy" && -f "$ROOT/src/MAGTIME.cob" && -f "$ROOT/src/MAGCHK.cob" ]]; then
    HAS_REAL=1
fi

echo "=== [CHECK 0/6] Verifica separazione build produzione (--prod) ==="
if [[ "$HAS_REAL" -eq 0 ]]; then
    if "$ROOT/scripts/build.sh" --prod >/dev/null 2>&1; then
        echo -e "${RED}[FAIL]${RESET} scripts/build.sh --prod non doveva riuscire senza i 4 originali!"
        exit 1
    else
        echo -e "${GREEN}[PASS]${RESET} scripts/build.sh --prod rifiuta correttamente la build senza i 4 originali"
    fi
    "$ROOT/scripts/build.sh" --contract
else
    "$ROOT/scripts/build.sh" --prod
fi

echo ""
echo "=== [TEST 1/6] Suite C/POSIX (SHA-256, F_OFD_SETLK, AUD-03/06/10) ==="
TMP_POSIX="$(mktemp -d)"
trap 'rm -rf "$TMP_POSIX"' EXIT
"$BUILD/test_mag_posix" "$TMP_POSIX/run1"

echo ""
echo "=== [TEST 2/6] Verifica strace syscall POSIX ==="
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
echo "=== [TEST 3/6] Test compatibilita' contratti (MAGDEF/MAGJRNIF/MAGTIME/MAGCHK) ==="
"$BUILD/test_contract_compat"

echo ""
echo "=== [TEST 4/6] Verifica T-REG-04 (-fec=data) ==="
"$BUILD/test_reg04"

echo ""
echo "=== [TEST 5/6] Suite regressione COBOL, Fault Injection, Adversarial, Stress ==="
python3 "$ROOT/tests/run_regression.py"

if [[ "$HAS_REAL" -eq 0 ]]; then
    echo ""
    echo "=== [TEST 6/6] Verifica compatibilita' build legacy (--stubs) ==="
    "$ROOT/scripts/build.sh" --stubs
    "$BUILD/test_reg04"
    echo -e "${GREEN}[PASS]${RESET} Build e T-REG-04 con stub minimali legacy confermati"
    # Ripristina artefatti contract_ref come stato finale coerente di test
    "$ROOT/scripts/build.sh" --contract > /dev/null
else
    echo ""
    echo "=== [TEST 6/6] Build reale verificata (--stubs non necessario) ==="
fi

echo ""
if [[ "$HAS_REAL" -eq 1 ]]; then
    echo -e "${GREEN}=== VALIDAZIONE COMPLETA CON COMPONENTI REALI SUPERATA ===${RESET}"
else
    echo -e "${YELLOW}=== TUTTE LE VERIFICHE AUTOMATICHE (CONTRACT_REF + C/POSIX) SUPERATE ===${RESET}"
    echo -e "${YELLOW}    Nota: i test COBOL usano tests/contract_ref/ (non i 4 originali approvati).${RESET}"
fi
