#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TARGET="android-arm64"
API_LEVEL="${ANDROID_API_LEVEL:-26}"
NDK_VERSION="${ANDROID_NDK_VERSION:-27.2.12479018}"
ANDROID_SDK="${ANDROID_HOME:-/opt/android-sdk}"
NDK_DIR="${ANDROID_NDK_HOME:-$ANDROID_SDK/ndk/$NDK_VERSION}"

GMP_VER="6.3.0"
GMP_URL="https://ftp.gnu.org/gnu/gmp/gmp-${GMP_VER}.tar.xz"
GC_VER="3.1.2"
GC_URL="https://ftp.gnu.org/gnu/gnucobol/gnucobol-${GC_VER}.tar.xz"

while [[ $# -gt 0 ]]; do
    case "$1" in
        --target)
            TARGET="${2:-}"
            shift 2
            ;;
        -h|--help)
            echo "Uso: $0 [--target android-arm64 | linux-arm64]"
            exit 0
            ;;
        *)
            echo "Opzione sconosciuta: $1" >&2
            exit 2
            ;;
    esac
done

TP_DIR="$ROOT/android/third_party"
mkdir -p "$TP_DIR"

download_if_missing() {
    local url="$1"
    local out="$2"
    if [[ ! -s "$out" ]]; then
        echo "[DEPS] Download $url -> $out"
        curl -fSL --retry 3 "$url" -o "$out.part"
        mv "$out.part" "$out"
    else
        echo "[DEPS] Cache hit: $out"
    fi
}

download_if_missing "$GMP_URL" "$TP_DIR/gmp-${GMP_VER}.tar.xz"
download_if_missing "$GC_URL"  "$TP_DIR/gnucobol-${GC_VER}.tar.xz"

echo "[DEPS] SHA-256 sorgenti:"
sha256sum "$TP_DIR/gmp-${GMP_VER}.tar.xz" "$TP_DIR/gnucobol-${GC_VER}.tar.xz"

NPROC="$(nproc 2>/dev/null || echo 2)"
BUILD_TRIPLE="$(gcc -dumpmachine)"

case "$TARGET" in
    android-arm64)
        PREFIX="$ROOT/android/native-deps/arm64-v8a"
        WORK="$TP_DIR/work-android-arm64"
        TC="$NDK_DIR/toolchains/llvm/prebuilt/linux-x86_64"
        if [[ ! -d "$TC/bin" ]]; then
            echo "[ERR] NDK toolchain non trovato: $TC" >&2
            exit 1
        fi
        HOST="aarch64-linux-android"
        CC="$TC/bin/aarch64-linux-android${API_LEVEL}-clang"
        CXX="$TC/bin/aarch64-linux-android${API_LEVEL}-clang++"
        AR="$TC/bin/llvm-ar"
        RANLIB="$TC/bin/llvm-ranlib"
        STRIP="$TC/bin/llvm-strip"
        NM="$TC/bin/llvm-nm"
        LD="$TC/bin/ld.lld"
        COMMON_CFLAGS="-O2 -fPIC"
        GC_EXTRA_CFLAGS="-O2 -fPIC -fsigned-char -I${PREFIX}/include -Wno-error=implicit-function-declaration"
        GC_EXTRA_LDFLAGS="-L${PREFIX}/lib"
        GC_LIBS="-lgmp -lm"
        ;;
    linux-arm64)
        PREFIX="$ROOT/build/arm64_linux/deps"
        WORK="$TP_DIR/work-linux-arm64"
        HOST="aarch64-linux-gnu"
        CC="aarch64-linux-gnu-gcc"
        CXX="aarch64-linux-gnu-g++"
        AR="aarch64-linux-gnu-ar"
        RANLIB="aarch64-linux-gnu-ranlib"
        STRIP="aarch64-linux-gnu-strip"
        NM="aarch64-linux-gnu-nm"
        LD="aarch64-linux-gnu-ld"
        COMMON_CFLAGS="-O2 -fPIC"
        GC_EXTRA_CFLAGS="-O2 -fPIC -fsigned-char -I${PREFIX}/include"
        GC_EXTRA_LDFLAGS="-L${PREFIX}/lib"
        GC_LIBS="-lgmp -lm"
        ;;
    *)
        echo "[ERR] Target non supportato: $TARGET (atteso: android-arm64 o linux-arm64)" >&2
        exit 2
        ;;
esac

mkdir -p "$PREFIX/lib" "$PREFIX/include" "$WORK"

if [[ -f "$PREFIX/lib/libgmp.a" && -f "$PREFIX/include/gmp.h" ]]; then
    echo "[DEPS][$TARGET] libgmp.a gia' presente in $PREFIX"
else
    echo "[DEPS][$TARGET] Compilazione GMP ${GMP_VER}..."
    rm -rf "$WORK/gmp-${GMP_VER}" "$WORK/gmp-build"
    tar -xf "$TP_DIR/gmp-${GMP_VER}.tar.xz" -C "$WORK"
    mkdir -p "$WORK/gmp-build"
    (
        cd "$WORK/gmp-build"
        CC="$CC" CXX="$CXX" AR="$AR" RANLIB="$RANLIB" STRIP="$STRIP" NM="$NM" LD="$LD" \
        CC_FOR_BUILD="gcc" CFLAGS="$COMMON_CFLAGS" \
        "$WORK/gmp-${GMP_VER}/configure" \
            --host="$HOST" \
            --build="$BUILD_TRIPLE" \
            --prefix="$PREFIX" \
            --disable-shared \
            --enable-static \
            --disable-assembly \
            --with-pic
        make -j"$NPROC"
        make install
    )
    echo "[DEPS][$TARGET] libgmp.a installata."
fi

if [[ -f "$PREFIX/lib/libcob.a" && -f "$PREFIX/include/libcob.h" ]]; then
    echo "[DEPS][$TARGET] libcob.a gia' presente in $PREFIX"
else
    echo "[DEPS][$TARGET] Compilazione GnuCOBOL ${GC_VER} (solo libcob statica)..."
    rm -rf "$WORK/gnucobol-${GC_VER}" "$WORK/gc-build"
    tar -xf "$TP_DIR/gnucobol-${GC_VER}.tar.xz" -C "$WORK"

    if [[ -d "$ROOT/android/patches" ]]; then
        for p in "$ROOT/android/patches"/gnucobol-*.patch; do
            if [[ -f "$p" ]]; then
                echo "[DEPS][$TARGET] Applico patch: $p"
                patch -d "$WORK/gnucobol-${GC_VER}" -p1 < "$p"
            fi
        done
    fi

    mkdir -p "$WORK/gc-build"
    (
        cd "$WORK/gc-build"
        CC="$CC" AR="$AR" RANLIB="$RANLIB" STRIP="$STRIP" NM="$NM" LD="$LD" \
        CFLAGS="$GC_EXTRA_CFLAGS" \
        CPPFLAGS="-I${PREFIX}/include" \
        LDFLAGS="$GC_EXTRA_LDFLAGS" \
        LIBS="$GC_LIBS" \
        ac_cv_func_malloc_0_nonnull=yes \
        ac_cv_func_realloc_0_nonnull=yes \
        "$WORK/gnucobol-${GC_VER}/configure" \
            --host="$HOST" \
            --build="$BUILD_TRIPLE" \
            --prefix="$PREFIX" \
            --enable-static \
            --disable-shared \
            --with-pic \
            --without-db \
            --without-curses \
            --without-xml2 \
            --without-json \
            --disable-nls

        if [[ -f lib/Makefile ]]; then
            make -j"$NPROC" -C lib
        fi
        make -j"$NPROC" -C libcob

        cp -f libcob/.libs/libcob.a "$PREFIX/lib/libcob.a"
        mkdir -p "$PREFIX/include/libcob"
        cp -f "$WORK/gnucobol-${GC_VER}/libcob.h" "$PREFIX/include/libcob.h"
        cp -f "$WORK/gnucobol-${GC_VER}/libcob/"*.h "$PREFIX/include/libcob/"
        cp -f "$WORK/gnucobol-${GC_VER}/libcob/"*.def "$PREFIX/include/libcob/"
    )
    echo "[DEPS][$TARGET] libcob.a installata."
fi

ls -lh "$PREFIX/lib/libgmp.a" "$PREFIX/lib/libcob.a" "$PREFIX/include/libcob.h"
