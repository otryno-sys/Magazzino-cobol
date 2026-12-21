#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APK="$ROOT/android/dist/MAGJRN-Android-Alpha-0.1-arm64-v8a.apk"
SELFTEST="$ROOT/android/dist/magjrn_android_selftest_arm64"
PKG="com.otryno.magjrn"
ACT="$PKG/.ui.MainActivity"

if ! command -v adb >/dev/null 2>&1; then
    echo "[ERR] adb non trovato nel PATH." >&2
    exit 1
fi

echo "=== Verifica dispositivo Android ARM64 collegato ==="
adb devices -l
ABI="$(adb shell getprop ro.product.cpu.abi | tr -d '\r')"
REL="$(adb shell getprop ro.build.version.release | tr -d '\r')"
SDK="$(adb shell getprop ro.build.version.sdk | tr -d '\r')"
echo "Dispositivo: ABI=$ABI Android=$REL (API $SDK)"
if [[ "$ABI" != "arm64-v8a" ]]; then
    echo "[ERR] Questa APK Alpha 0.1 e' per arm64-v8a (trovato: $ABI)." >&2
    exit 1
fi

echo "=== [1/4] Selftest CLI nativo COBOL+POSIX su /data/local/tmp ==="
if [[ -f "$SELFTEST" ]]; then
    adb shell "rm -rf /data/local/tmp/magjrn_selftest && mkdir -p /data/local/tmp/magjrn_selftest"
    adb push "$SELFTEST" /data/local/tmp/magjrn_android_selftest_arm64
    adb shell "chmod +x /data/local/tmp/magjrn_android_selftest_arm64 && /data/local/tmp/magjrn_android_selftest_arm64 /data/local/tmp/magjrn_selftest"
else
    echo "[SKIP] $SELFTEST non presente"
fi

echo "=== [2/4] Installazione APK ==="
adb install -r "$APK"

echo "=== [3/4] Avvio MainActivity + raccolta log ==="
adb logcat -c
adb shell am start -W -n "$ACT"
sleep 3
adb logcat -d -s MAGJRN_JNI:I MAGJRN_JNI:E AndroidRuntime:E

echo "=== [4/4] Test force-stop e riavvio ==="
adb shell am force-stop "$PKG"
sleep 1
adb shell am start -W -n "$ACT"
sleep 2
adb logcat -d -s MAGJRN_JNI:I MAGJRN_JNI:E AndroidRuntime:E
echo "Completato. Verifica visivamente i tab Giacenze/Movimento/Storico/Integrita'."
