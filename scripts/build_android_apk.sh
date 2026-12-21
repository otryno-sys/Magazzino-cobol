#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ANDROID_SDK="${ANDROID_HOME:-/opt/android-sdk}"
NDK_VERSION="${ANDROID_NDK_VERSION:-27.2.12479018}"
NDK_DIR="${ANDROID_NDK_HOME:-$ANDROID_SDK/ndk/$NDK_VERSION}"
BUILD_TOOLS="$ANDROID_SDK/build-tools/35.0.0"
TC="$NDK_DIR/toolchains/llvm/prebuilt/linux-x86_64"
DIST="$ROOT/android/dist"
OUT_APK="$DIST/${APK_OUT_NAME:-MAGJRN-Android-Alpha-0.2-arm64-v8a.apk}"

MODE_FLAG="${1:-}"

echo "=== [1/5] Dipendenze statiche Android ARM64 (GMP 6.3.0 + GnuCOBOL 3.1.2 libcob.a) ==="
"$ROOT/scripts/build_android_deps.sh" --target android-arm64

echo "=== [2/5] Transpilazione COBOL -> C (-fstatic-call) + verifica Bionic + selftest ARM64 ==="
if [[ -n "$MODE_FLAG" ]]; then
    "$ROOT/scripts/build_android_native.sh" "$MODE_FLAG"
else
    "$ROOT/scripts/build_android_native.sh"
fi

echo "=== [3/5] Configurazione android/local.properties e build Gradle APK ==="
cat > "$ROOT/android/local.properties" <<EOF
sdk.dir=$ANDROID_SDK
EOF

gradle -p "$ROOT/android" :app:assembleDebug --no-daemon

mkdir -p "$DIST"
SRC_APK="$ROOT/android/app/build/outputs/apk/debug/app-debug.apk"
if [[ ! -f "$SRC_APK" ]]; then
    echo "[ERR] APK non trovata: $SRC_APK" >&2
    exit 1
fi
cp -f "$SRC_APK" "$OUT_APK"

echo "=== [4/5] Verifica APK (zipalign, apksigner, aapt2) ==="
"$BUILD_TOOLS/zipalign" -c -v 4 "$OUT_APK" | tail -n 10
"$BUILD_TOOLS/apksigner" verify --verbose --print-certs "$OUT_APK"
"$BUILD_TOOLS/aapt2" dump badging "$OUT_APK" | head -n 25

echo "=== [5/5] Verifica binaria libmagjrn_engine.so (ABI, 16KB align, DT_NEEDED, simboli) ==="
TMP_SO="$(mktemp -d)"
trap 'rm -rf "$TMP_SO"' EXIT
unzip -q -o "$OUT_APK" "lib/arm64-v8a/libmagjrn_engine.so" -d "$TMP_SO"
SO="$TMP_SO/lib/arm64-v8a/libmagjrn_engine.so"

echo "--- ELF header ---"
"$TC/bin/llvm-readelf" -h "$SO" | grep -E "Class:|Data:|Machine:|Type:"
echo "--- LOAD alignment (16KB = 0x4000) ---"
"$TC/bin/llvm-readelf" -l "$SO" | grep -E "LOAD|GNU_STACK|RELRO"
echo "--- DT_NEEDED / TEXTREL ---"
"$TC/bin/llvm-readelf" -d "$SO" | grep -E "NEEDED|TEXTREL|SONAME"
echo "--- Simboli chiave esportati / collegati ---"
"$TC/bin/llvm-nm" -D --defined-only "$SO" | grep -E "Java_com_otryno_magjrn|MAGJRN|MAGTIME|MAGCHK|MAG_LOCK_ACQUIRE|cob_init" || true
echo "--- Dimensioni e SHA-256 ---"
ls -lh "$OUT_APK" "$SO" "$DIST/magjrn_android_selftest_arm64" 2>/dev/null || ls -lh "$OUT_APK" "$SO"
sha256sum "$OUT_APK" "$SO"
