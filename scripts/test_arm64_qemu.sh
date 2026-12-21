#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORK="$ROOT/build/arm64_linux"
DEPS="$WORK/deps"
GEN="$WORK/gen"

echo "=== [ARM64-QEMU 1/4] Build GMP + GnuCOBOL libcob.a per linux-arm64 ==="
"$ROOT/scripts/build_android_deps.sh" --target linux-arm64

rm -rf "$GEN"
mkdir -p "$GEN"

COPY_DIR="$ROOT/tests/contract_ref"
MAGTIME_SRC="$ROOT/tests/contract_ref/MAGTIME.cob"
MAGCHK_SRC="$ROOT/tests/contract_ref/MAGCHK.cob"
if [[ -f "$ROOT/copy/MAGDEF.cpy" && -f "$ROOT/copy/MAGJRNIF.cpy" && -f "$ROOT/src/MAGTIME.cob" && -f "$ROOT/src/MAGCHK.cob" ]]; then
    COPY_DIR="$ROOT/copy"
    MAGTIME_SRC="$ROOT/src/MAGTIME.cob"
    MAGCHK_SRC="$ROOT/src/MAGCHK.cob"
fi

echo "=== [ARM64-QEMU 2/4] Cross-compilazione suite C/POSIX ARM64 ==="
aarch64-linux-gnu-gcc -std=c11 -O0 -g -Wall -Wextra -Werror -pthread -fPIC -DMAG_POSIX_TEST_HOOKS \
    -c "$ROOT/src/mag_posix.c" -o "$WORK/mag_posix_test.o"
aarch64-linux-gnu-gcc -std=c11 -O2 -Wall -Wextra -Werror -Wno-unused-result -pthread \
    "$ROOT/tests/test_mag_posix.c" "$WORK/mag_posix_test.o" \
    -o "$WORK/test_mag_posix_arm64"

echo "=== [ARM64-QEMU 3/4] Cross-compilazione MAGJRN + selftest ARM64 ==="
(
    cd "$GEN"
    cobc -C -free -fstatic-call -I "$COPY_DIR" -Wall -O2 "$ROOT/src/MAGJRN.cob"
    cobc -C -free -fstatic-call -I "$COPY_DIR" -Wall -O2 "$MAGTIME_SRC"
    cobc -C -free -fstatic-call -I "$COPY_DIR" -Wall -O2 "$MAGCHK_SRC"
)
aarch64-linux-gnu-gcc -std=c11 -O2 -Wall -Wextra -Werror -pthread -fPIC \
    -c "$ROOT/src/mag_posix.c" -o "$WORK/mag_posix_prod.o"
aarch64-linux-gnu-gcc -O2 -fsigned-char -Wno-unused -Wno-pointer-sign \
    -I "$DEPS/include" \
    "$ROOT/tests/android_selftest/magjrn_android_selftest.c" \
    "$GEN/MAGJRN.c" "$GEN/MAGTIME.c" "$GEN/MAGCHK.c" \
    "$WORK/mag_posix_prod.o" \
    "$DEPS/lib/libcob.a" "$DEPS/lib/libgmp.a" \
    -lm -ldl -lpthread -o "$WORK/magjrn_selftest_linux_arm64"

echo "=== [ARM64-QEMU 4/4] Esecuzione binari AArch64 via qemu-aarch64-static ==="
qemu-aarch64-static -L /usr/aarch64-linux-gnu "$WORK/test_mag_posix_arm64"

SELFTEST_DIR="$(mktemp -d)"
trap 'rm -rf "$SELFTEST_DIR"' EXIT
qemu-aarch64-static -L /usr/aarch64-linux-gnu "$WORK/magjrn_selftest_linux_arm64" "$SELFTEST_DIR"
