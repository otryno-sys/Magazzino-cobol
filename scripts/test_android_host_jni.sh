#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT="$ROOT/build/jni_host"
rm -rf "$OUT"
mkdir -p "$OUT/gen_prod" "$OUT/gen_fi" "$OUT/classes"

COPY_DIR="$ROOT/tests/contract_ref"
MAGTIME_SRC="$ROOT/tests/contract_ref/MAGTIME.cob"
MAGCHK_SRC="$ROOT/tests/contract_ref/MAGCHK.cob"
if [[ -f "$ROOT/copy/MAGDEF.cpy" && -f "$ROOT/copy/MAGJRNIF.cpy" && -f "$ROOT/src/MAGTIME.cob" && -f "$ROOT/src/MAGCHK.cob" ]]; then
    COPY_DIR="$ROOT/copy"
    MAGTIME_SRC="$ROOT/src/MAGTIME.cob"
    MAGCHK_SRC="$ROOT/src/MAGCHK.cob"
fi

echo "[JNI-HOST] Transpilazione COBOL -> C (prod + test-hooks)..."
(
    cd "$OUT/gen_prod"
    cobc -C -free -fstatic-call -I "$COPY_DIR" -Wall -O2 "$ROOT/src/MAGJRN.cob"
    cobc -C -free -fstatic-call -I "$COPY_DIR" -Wall -O2 "$MAGTIME_SRC"
    cobc -C -free -fstatic-call -I "$COPY_DIR" -Wall -O2 "$MAGCHK_SRC"
)
(
    cd "$OUT/gen_fi"
    cobc -C -free -fstatic-call -I "$COPY_DIR" -Wall -g -DTEST-HOOKS "$ROOT/src/MAGJRN.cob"
    cobc -C -free -fstatic-call -I "$COPY_DIR" -Wall -O2 "$MAGTIME_SRC"
    cobc -C -free -fstatic-call -I "$COPY_DIR" -Wall -O2 "$MAGCHK_SRC"
)

GIT_SHA="$(git -C "$ROOT" rev-parse --short HEAD 2>/dev/null || echo unknown)"
COBC_VER="$(cobc --version | head -n 1)"
CONTRACT_MODE="CONTRACT_REF (non originali approvati)"
[[ "$COPY_DIR" == "$ROOT/copy" ]] && CONTRACT_MODE="PROD (originale approvato)"
cat > "$OUT/gen_prod/magjrn_build_meta.h" <<EOF
#ifndef MAGJRN_BUILD_META_H
#define MAGJRN_BUILD_META_H
#define MAGJRN_CONTRACT_MODE "$CONTRACT_MODE"
#define MAGJRN_COBC_VERSION  "$COBC_VER"
#define MAGJRN_GIT_SHA       "$GIT_SHA"
#endif
EOF

JAVA_INC="-I$JAVA_HOME/include -I$JAVA_HOME/include/linux -I$OUT/gen_prod"
echo "[JNI-HOST] Compilazione libmagjrn_engine.so (host x86-64, stesso magjrn_jni.c di Android)..."
gcc -std=c11 -O2 -Wall -Wextra -Werror -fPIC $JAVA_INC \
    -c "$ROOT/android/app/src/main/cpp/magjrn_jni.c" -o "$OUT/magjrn_jni.o"
gcc -std=c11 -O2 -Wall -Wextra -Werror -pthread -fPIC \
    -c "$ROOT/src/mag_posix.c" -o "$OUT/mag_posix.o"
gcc -std=c11 -O0 -g -Wall -Wextra -Werror -pthread -fPIC -DMAG_POSIX_TEST_HOOKS \
    -c "$ROOT/src/mag_posix.c" -o "$OUT/mag_posix_fi.o"

for kind in prod fi; do
    G="$OUT/gen_$kind"
    MP="$OUT/mag_posix.o"
    [[ "$kind" == "fi" ]] && MP="$OUT/mag_posix_fi.o"
    gcc -O2 -fPIC -fsigned-char -Wno-unused -Wno-pointer-sign -c "$G/MAGJRN.c"  -o "$OUT/MAGJRN_$kind.o"
    gcc -O2 -fPIC -fsigned-char -Wno-unused -Wno-pointer-sign -c "$G/MAGTIME.c" -o "$OUT/MAGTIME_$kind.o"
    gcc -O2 -fPIC -fsigned-char -Wno-unused -Wno-pointer-sign -c "$G/MAGCHK.c"  -o "$OUT/MAGCHK_$kind.o"
    gcc -shared -fPIC -o "$OUT/libmagjrn_engine_${kind}.so" \
        "$OUT/magjrn_jni.o" "$OUT/MAGJRN_$kind.o" "$OUT/MAGTIME_$kind.o" "$OUT/MAGCHK_$kind.o" "$MP" \
        -lcob -lgmp -lm -ldl -lpthread
done

echo "[JNI-HOST] Compilazione classi Java core Android (senza android.*)..."
javac -d "$OUT/classes" \
    "$ROOT/android/app/src/main/java/com/otryno/magjrn/nativebridge/MagJrnNative.java" \
    "$ROOT/android/app/src/main/java/com/otryno/magjrn/core/"*.java \
    "$ROOT/tests/android_jni/MagJrnAndroidIntegrationTest.java"

echo "[JNI-HOST] Esecuzione suite integrazione JVM + JNI + GnuCOBOL..."
java -cp "$OUT/classes" MagJrnAndroidIntegrationTest \
    "$OUT/libmagjrn_engine_prod.so" \
    "$OUT/libmagjrn_engine_fi.so"
