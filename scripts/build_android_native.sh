#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MODE="auto"
API_LEVEL="${ANDROID_API_LEVEL:-26}"
NDK_VERSION="${ANDROID_NDK_VERSION:-27.2.12479018}"
ANDROID_SDK="${ANDROID_HOME:-/opt/android-sdk}"
NDK_DIR="${ANDROID_NDK_HOME:-$ANDROID_SDK/ndk/$NDK_VERSION}"
BUILD_SELFTEST=1

while [[ $# -gt 0 ]]; do
    case "$1" in
        --prod)     MODE="prod"; shift ;;
        --contract) MODE="contract"; shift ;;
        --no-selftest) BUILD_SELFTEST=0; shift ;;
        -h|--help)
            echo "Uso: $0 [--prod | --contract] [--no-selftest]"
            exit 0
            ;;
        *)
            echo "Opzione sconosciuta: $1" >&2
            exit 2
            ;;
    esac
done

HAS_REAL=0
if [[ -f "$ROOT/copy/MAGDEF.cpy" && -f "$ROOT/copy/MAGJRNIF.cpy" && -f "$ROOT/src/MAGTIME.cob" && -f "$ROOT/src/MAGCHK.cob" ]]; then
    HAS_REAL=1
fi

if [[ "$MODE" == "prod" && "$HAS_REAL" -ne 1 ]]; then
    echo "[BUILD BLOCKED] --prod richiede i 4 componenti originali approvati in copy/ e src/." >&2
    exit 1
fi

if [[ "$MODE" == "prod" || ( "$MODE" == "auto" && "$HAS_REAL" -eq 1 ) ]]; then
    COPY_DIR="$ROOT/copy"
    MAGTIME_SRC="$ROOT/src/MAGTIME.cob"
    MAGCHK_SRC="$ROOT/src/MAGCHK.cob"
    CONTRACT_MODE="PROD (originale approvato)"
else
    COPY_DIR="$ROOT/tests/contract_ref"
    MAGTIME_SRC="$ROOT/tests/contract_ref/MAGTIME.cob"
    MAGCHK_SRC="$ROOT/tests/contract_ref/MAGCHK.cob"
    CONTRACT_MODE="CONTRACT_REF (non originali approvati)"
fi

GEN_DIR="$ROOT/android/app/src/main/cpp/generated"
rm -rf "$GEN_DIR"
mkdir -p "$GEN_DIR"

echo "[NATIVE] Modalita' contratto: $CONTRACT_MODE"
echo "[NATIVE] Transpilazione COBOL -> C (-fstatic-call)..."
(
    cd "$GEN_DIR"
    cobc -C -free -fstatic-call -I "$COPY_DIR" -Wall -O2 "$ROOT/src/MAGJRN.cob"
    cobc -C -free -fstatic-call -I "$COPY_DIR" -Wall -O2 "$MAGTIME_SRC"
    cobc -C -free -fstatic-call -I "$COPY_DIR" -Wall -O2 "$MAGCHK_SRC"
)

COBC_VER="$(cobc --version | head -n 1)"
GIT_SHA="$(git -C "$ROOT" rev-parse --short HEAD 2>/dev/null || echo unknown)"

cat > "$GEN_DIR/magjrn_build_meta.h" <<EOF
#ifndef MAGJRN_BUILD_META_H
#define MAGJRN_BUILD_META_H
#define MAGJRN_CONTRACT_MODE "$CONTRACT_MODE"
#define MAGJRN_COBC_VERSION  "$COBC_VER"
#define MAGJRN_GIT_SHA       "$GIT_SHA"
#endif
EOF

echo "[NATIVE] File generati:"
ls -lh "$GEN_DIR"

TC="$NDK_DIR/toolchains/llvm/prebuilt/linux-x86_64"
DEPS="$ROOT/android/native-deps/arm64-v8a"
DIST="$ROOT/android/dist"
if [[ -d "$TC/bin" ]]; then
    CC="$TC/bin/aarch64-linux-android${API_LEVEL}-clang"
    echo "[NATIVE] Verifica compilazione stretta src/mag_posix.c per Android Bionic API ${API_LEVEL}..."
    mkdir -p "$ROOT/build/android_check"
    "$CC" -std=c11 -O2 -Wall -Wextra -Werror -fPIC \
        -c "$ROOT/src/mag_posix.c" -o "$ROOT/build/android_check/mag_posix.o"
    echo "[OK] src/mag_posix.c compilato con 0 warning per aarch64-linux-android${API_LEVEL}"

    if [[ "$BUILD_SELFTEST" -eq 1 && -f "$DEPS/lib/libcob.a" && -f "$DEPS/lib/libgmp.a" && -f "$ROOT/tests/android_selftest/magjrn_android_selftest.c" ]]; then
        echo "[NATIVE] Compilazione binary CLI standalone ARM64 (adb shell selftest)..."
        mkdir -p "$DIST"
        "$CC" -O2 -fPIC -fsigned-char -Wno-unused -Wno-pointer-sign \
            -I "$DEPS/include" -I "$GEN_DIR" \
            "$ROOT/tests/android_selftest/magjrn_android_selftest.c" \
            "$GEN_DIR/MAGJRN.c" "$GEN_DIR/MAGTIME.c" "$GEN_DIR/MAGCHK.c" \
            "$ROOT/src/mag_posix.c" \
            "$DEPS/lib/libcob.a" "$DEPS/lib/libgmp.a" \
            -lm -ldl -llog -Wl,-z,max-page-size=16384 \
            -o "$DIST/magjrn_android_selftest_arm64"
        ls -lh "$DIST/magjrn_android_selftest_arm64"
    fi
else
    echo "[WARN] NDK toolchain non presente ($TC); saltata verifica Bionic."
fi
