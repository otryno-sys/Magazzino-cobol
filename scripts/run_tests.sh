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

echo "=== [CHECK 0/8] Verifica separazione build produzione (--prod) ==="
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
echo "=== [TEST 1/8] Suite C/POSIX (SHA-256, F_OFD_SETLK, AUD-03/06/10, ADV-01/03/04) ==="
TMP_POSIX="$(mktemp -d)"
trap 'rm -rf "$TMP_POSIX"' EXIT
"$BUILD/test_mag_posix" "$TMP_POSIX/run1"

echo ""
echo "=== [TEST 2/8] Verifica strace syscall POSIX ==="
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
echo "=== [TEST 3/8] Verifica ABI layout, JRS-BLOCK (3584B vs 3587B) e -fsign=ascii/-fsign=ebcdic ==="
"$BUILD/test_abi_layout_ascii" ascii
"$BUILD/test_abi_layout_ebcdic" ebcdic
"$BUILD/test_abi_layout_sls" sls

# Verifica end-to-end che MAGJRN.cob compili ed esegua correttamente anche con JRS-STOCK SLS (3587B)
SLS_DIR="$TMP_POSIX/sls_jrn"
mkdir -p "$SLS_DIR"
SLS_OUT=$(printf "A|%s|00000000-0000-4000-8000-000000000001|2026-12-20T08:00:00+00:00|I|NITRO|+0000010|000000000|SLS_INIT|||\nS|%s||||||||||\n" "$SLS_DIR" "$SLS_DIR" | "$BUILD/testjrn_sls")
if echo "$SLS_OUT" | grep -q "^00|SCRITTO|" && echo "$SLS_OUT" | grep -q "+000000010,+000000000,+000000000"; then
    echo -e "${GREEN}[PASS]${RESET} MAGJRN.cob compilato ed eseguito end-to-end con JRS-STOCK SIGN LEADING SEPARATE (3587B)"
else
    echo -e "${RED}[FAIL]${RESET} MAGJRN.cob con JRS-STOCK SLS fallito: $SLS_OUT"
    exit 1
fi

echo ""
echo "=== [TEST 4/8] Test differenziali indipendenti (MAGCHK e MAGTIME) ==="
python3 "$ROOT/tests/test_diff_magchk.py"
python3 "$ROOT/tests/test_diff_magtime.py"

echo ""
echo "=== [TEST 5/8] Test compatibilita' contratti (test_contract_compat) ==="
"$BUILD/test_contract_compat"

echo ""
echo "=== [TEST 6/8] Verifica T-REG-04 (-fec=data) ==="
"$BUILD/test_reg04"

echo ""
echo "=== [TEST 7/8] Suite regressione COBOL, Fault Injection, Adversarial, Stress ==="
python3 "$ROOT/tests/run_regression.py"

if [[ "$HAS_REAL" -eq 0 ]]; then
    echo ""
    echo "=== [TEST 8/8] Verifica compatibilita' build legacy (--stubs) ==="
    "$ROOT/scripts/build.sh" --stubs
    "$BUILD/test_reg04"
    echo -e "${GREEN}[PASS]${RESET} Build e T-REG-04 con stub minimali legacy confermati"
    "$ROOT/scripts/build.sh" --contract > /dev/null
else
    echo ""
    echo "=== [TEST 8/8] Build reale verificata (--stubs non necessario) ==="
fi

echo ""
if [[ "$HAS_REAL" -eq 1 ]]; then
    echo -e "${GREEN}=== VALIDAZIONE COMPLETA CON COMPONENTI REALI SUPERATA ===${RESET}"
else
    echo -e "${YELLOW}=== TUTTE LE VERIFICHE AUTOMATICHE (CONTRACT_REF + ABI + DIFF + C/POSIX) SUPERATE ===${RESET}"
    echo -e "${YELLOW}    Nota: i test COBOL usano tests/contract_ref/ (non i 4 originali approvati).${RESET}"
fi
