# BUILD_AND_INSTALL — JANUS 0.1.0

## Requisiti
- JDK 17+ (verificato con OpenJDK 21)
- Gradle 8.8+
- Android SDK `platforms;android-35` e `build-tools;35.0.0`

## Comandi di compilazione e test
```bash
cd /home/antigravity/janus
gradle testDebugUnitTest --no-daemon
gradle assembleDebug --no-daemon
cp app/build/outputs/apk/debug/app-debug.apk JANUS-Android-0.1.0-debug.apk
```

## Verifica firma APK
```bash
/opt/android-sdk/build-tools/35.0.0/apksigner verify --verbose --print-certs JANUS-Android-0.1.0-debug.apk
```

## Percorso APK generato
- `/home/antigravity/janus/JANUS-Android-0.1.0-debug.apk`
- Output originale Gradle: `/home/antigravity/janus/app/build/outputs/apk/debug/app-debug.apk`

## Installazione su dispositivo Android
1. Trasferisci `JANUS-Android-0.1.0-debug.apk` sul telefono oppure usa `adb install -r JANUS-Android-0.1.0-debug.apk`.
2. Consenti l'installazione da origini sconosciute se richiesto dal sistema Android.
3. Avvia **JANUS**.

## Limitazione nota nei test di build
In questo ambiente Linux remoto non è presente alcun dispositivo fisico Android né un emulatore avviato (`adb devices` vuoto). Di conseguenza, compilazione, test unitari JVM e verifica della firma APK sono stati eseguiti realmente, mentre l'installazione interattiva e lo smoke test UI su dispositivo reale restano da eseguire sul telefono dell'utente.
