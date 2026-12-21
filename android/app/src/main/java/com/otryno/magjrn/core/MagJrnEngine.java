package com.otryno.magjrn.core;

import com.otryno.magjrn.nativebridge.MagJrnNative;

import java.io.Closeable;
import java.io.File;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Thread-safe gateway to the native GnuCOBOL MAGJRN engine.
 *
 * Uses a SINGLE dedicated worker thread ("magjrn-engine") so that:
 *  1) COBOL's static WORKING-STORAGE is strictly serialized;
 *  2) POSIX F_OFD_SETLK ownership (tracked via pthread_self() in mag_posix.c)
 *     remains pinned to the exact same OS thread across K (lock) and U (unlock) calls.
 */
public final class MagJrnEngine implements Closeable {
    private final String journalDir;
    private final String tmpDir;
    private final ExecutorService executor;
    private volatile boolean initialized = false;

    public MagJrnEngine(String journalDir, String tmpDir) {
        this(journalDir, tmpDir, null);
    }

    public MagJrnEngine(String journalDir, String tmpDir, final String explicitNativeLibPath) {
        if (journalDir == null || journalDir.isEmpty()) {
            throw new IllegalArgumentException("journalDir cannot be empty");
        }
        if (journalDir.length() > 200) {
            throw new IllegalArgumentException(
                    "journalDir exceeds 200-byte JRQ-DIR limit (" + journalDir.length() + ")");
        }
        this.journalDir = journalDir;
        this.tmpDir = tmpDir;
        this.executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "magjrn-engine");
            t.setDaemon(true);
            return t;
        });

        submitSync(() -> {
            new File(journalDir).mkdirs();
            if (tmpDir != null && !tmpDir.isEmpty()) {
                new File(tmpDir).mkdirs();
            }
            if (explicitNativeLibPath != null) {
                MagJrnNative.loadFromPath(explicitNativeLibPath);
            } else {
                MagJrnNative.loadDefaultLibrary();
            }
            MagJrnNative.nativeInit(tmpDir);
            initialized = true;
            return null;
        });
    }

    public String getJournalDir() {
        return journalDir;
    }

    public String getEngineInfo() {
        return submitSync(MagJrnNative::nativeGetEngineInfo);
    }

    public MagJrnResponse execute(MagJrnRequest req) {
        return submitSync(() -> {
            if (!initialized) {
                throw new IllegalStateException("MAGJRN engine not initialized");
            }
            byte[] jrq = MagJrnCodec.encodeRequest(req);
            byte[] jrs = MagJrnNative.nativeCall(jrq);
            if (jrs == null) {
                throw new IllegalStateException("nativeCall returned null");
            }
            return MagJrnCodec.decodeResponse(jrs);
        });
    }

    public Future<MagJrnResponse> executeAsync(MagJrnRequest req) {
        return executor.submit(() -> {
            byte[] jrq = MagJrnCodec.encodeRequest(req);
            byte[] jrs = MagJrnNative.nativeCall(jrq);
            if (jrs == null) {
                throw new IllegalStateException("nativeCall returned null");
            }
            return MagJrnCodec.decodeResponse(jrs);
        });
    }

    public MagJrnResponse verify() {
        return execute(new MagJrnRequest('V', journalDir, "", "", ' ', "", 0, 0, "", 0, 0));
    }

    public MagJrnResponse status() {
        return execute(new MagJrnRequest('S', journalDir, "", "", ' ', "", 0, 0, "", 0, 0));
    }

    public MagJrnResponse history(long fromSeq, int count) {
        return execute(new MagJrnRequest('H', journalDir, "", "", ' ', "", 0, 0, "", fromSeq, count));
    }

    public MagJrnResponse append(
            String opid, String tsIso, char type, String material,
            int qty, long refSeq, String reason) {
        String ts = (tsIso == null || tsIso.isEmpty()) ? MagJrnCodec.nowIso() : tsIso;
        return execute(new MagJrnRequest('A', journalDir, opid, ts, type, material, qty, refSeq, reason, 0, 0));
    }

    public MagJrnResponse queryOpid(String opid) {
        return execute(new MagJrnRequest('Q', journalDir, opid, "", ' ', "", 0, 0, "", 0, 0));
    }

    public MagJrnResponse recover() {
        return execute(new MagJrnRequest('R', journalDir, "", "", ' ', "", 0, 0, "", 0, 0));
    }

    public MagJrnResponse lock() {
        return execute(new MagJrnRequest('K', journalDir, "", "", ' ', "", 0, 0, "", 0, 0));
    }

    public MagJrnResponse unlock() {
        return execute(new MagJrnRequest('U', journalDir, "", "", ' ', "", 0, 0, "", 0, 0));
    }

    private <T> T submitSync(Callable<T> task) {
        Future<T> f = executor.submit(task);
        try {
            return f.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("MAGJRN call interrupted", e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            throw new RuntimeException("MAGJRN call failed: " + cause.getMessage(), cause);
        }
    }

    @Override
    public void close() {
        executor.shutdownNow();
    }
}
