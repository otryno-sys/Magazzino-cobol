package com.otryno.magjrn.nativebridge;

/**
 * Minimal JNI binding to libmagjrn_engine.so (GnuCOBOL MAGJRN + mag_posix.c).
 * Zero business logic resides here.
 */
public final class MagJrnNative {
    private static volatile boolean loaded = false;

    private MagJrnNative() {}

    public static synchronized void loadDefaultLibrary() {
        if (!loaded) {
            System.loadLibrary("magjrn_engine");
            loaded = true;
        }
    }

    public static synchronized void loadFromPath(String absolutePath) {
        System.load(absolutePath);
        loaded = true;
    }

    public static native int nativeInit(String tmpDir);

    public static native byte[] nativeCall(byte[] jrqBlock361);

    public static native String nativeGetEngineInfo();
}
