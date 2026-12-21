import com.otryno.magjrn.core.MagJrnCodec;
import com.otryno.magjrn.core.MagJrnEngine;
import com.otryno.magjrn.core.MagJrnResponse;
import com.otryno.magjrn.core.MovementRecord;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Real JVM + JNI + GnuCOBOL integration test suite executing the EXACT
 * Android core classes (MagJrnCodec, MagJrnEngine, MagJrnNative) against the
 * compiled libmagjrn_engine.so (and FI variant).
 */
public final class MagJrnAndroidIntegrationTest {
    private static int gPass = 0;
    private static int gFail = 0;

    private static void check(String name, boolean ok, String detail) {
        if (ok) {
            gPass++;
            System.out.println("\u001B[32m[PASS]\u001B[0m " + name + (detail.isEmpty() ? "" : " | " + detail));
        } else {
            gFail++;
            System.out.println("\u001B[31m[FAIL]\u001B[0m " + name + " | " + detail);
        }
    }

    private static Path mkDir(Path base, String name) throws Exception {
        Path p = base.resolve(name);
        Files.createDirectories(p);
        return p;
    }

    private static int runChildMode(String[] args) throws Exception {
        String lib = args[1];
        String dir = args[2];
        String tmp = args[3];
        String mode = args[0];

        try (MagJrnEngine eng = new MagJrnEngine(dir, tmp, lib)) {
            switch (mode) {
                case "child-seed": {
                    MagJrnResponse r1 = eng.append("00000000-0000-4000-8000-000000000a01",
                            "2026-12-21T09:00:00+01:00", 'I', "NITRO", 200, 0, "SEED_INIT");
                    MagJrnResponse r2 = eng.append("00000000-0000-4000-8000-000000000a02",
                            "2026-12-21T09:01:00+01:00", 'C', "NITRO", 50, 0, "SEED_LOAD");
                    System.out.println("RESULT=" + r1.rc + "," + r2.rc + "," + r2.stock[0]);
                    return (r1.rc == 0 && r2.rc == 0 && r2.stock[0] == 250) ? 0 : 2;
                }
                case "child-verify": {
                    int expCnt = args.length > 4 ? Integer.parseInt(args[4]) : 2;
                    long expStock = args.length > 5 ? Long.parseLong(args[5]) : 250L;
                    MagJrnResponse v = eng.verify();
                    System.out.println("RESULT=" + v.rc + "," + v.count + "," + v.stock[0]);
                    return (v.rc == 0 && v.count == expCnt && v.stock[0] == expStock) ? 0 : 2;
                }
                case "child-hold-lock": {
                    MagJrnResponse k = eng.lock();
                    System.out.println("LOCKED=" + k.rc);
                    System.out.flush();
                    Thread.sleep(60000);
                    return 0;
                }
                case "child-burst-append": {
                    for (int i = 1; i <= 500; i++) {
                        String opid = String.format("00000000-0000-4000-8000-%012d", i);
                        String ts = String.format("2026-12-21T10:%02d:%02d+00:00", (i / 60) % 60, i % 60);
                        char type = (i == 1) ? 'I' : 'C';
                        int qty = (i == 1) ? 1000 : 1;
                        MagJrnResponse r = eng.append(opid, ts, type, "KITZINC", qty, 0, "BURST_" + i);
                        if (i == 10) {
                            System.out.println("READY");
                            System.out.flush();
                        }
                        if (!r.isOk()) {
                            return 3;
                        }
                    }
                    return 0;
                }
                case "child-try-verify": {
                    MagJrnResponse v = eng.verify();
                    System.out.println("RC=" + v.rc + " " + v.diag);
                    return v.rc;
                }
                case "child-recover": {
                    MagJrnResponse r = eng.recover();
                    System.out.println("RC=" + r.rc + " " + r.result + " " + r.diag);
                    return r.rc;
                }
                case "child-append-one": {
                    String opid = args[4];
                    char type = args[5].charAt(0);
                    int qty = Integer.parseInt(args[6]);
                    MagJrnResponse r = eng.append(opid, "2026-12-21T12:00:00+00:00",
                            type, "NITRO", qty, 0, "CHILD_ONE");
                    System.out.println("RC=" + r.rc + " " + r.result + " " + r.diag);
                    return r.rc;
                }
                default:
                    return 99;
            }
        }
    }

    private static Process spawnChild(String cp, String mode, String lib, Path dir, Path tmp,
                                      String... extra) throws Exception {
        List<String> cmd = new ArrayList<>();
        cmd.add(System.getProperty("java.home") + "/bin/java");
        cmd.add("-cp");
        cmd.add(cp);
        cmd.add("MagJrnAndroidIntegrationTest");
        cmd.add(mode);
        cmd.add(lib);
        cmd.add(dir.toString());
        cmd.add(tmp.toString());
        cmd.addAll(Arrays.asList(extra));
        return new ProcessBuilder(cmd).redirectErrorStream(true).start();
    }

    private static Process spawnChildWithEnv(String cp, String envKey, String envVal,
                                             String mode, String lib, Path dir, Path tmp,
                                             String... extra) throws Exception {
        List<String> cmd = new ArrayList<>();
        cmd.add(System.getProperty("java.home") + "/bin/java");
        cmd.add("-cp");
        cmd.add(cp);
        cmd.add("MagJrnAndroidIntegrationTest");
        cmd.add(mode);
        cmd.add(lib);
        cmd.add(dir.toString());
        cmd.add(tmp.toString());
        cmd.addAll(Arrays.asList(extra));
        ProcessBuilder pb = new ProcessBuilder(cmd).redirectErrorStream(true);
        pb.environment().put(envKey, envVal);
        return pb.start();
    }

    private static String readAll(Process p) throws Exception {
        byte[] out = p.getInputStream().readAllBytes();
        return new String(out, StandardCharsets.UTF_8).trim();
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].startsWith("child-")) {
            System.exit(runChildMode(args));
        }

        String prodLib = args[0];
        String fiLib = args[1];
        String cp = System.getProperty("java.class.path");
        Path rootTmp = Files.createTempDirectory("magjrn_android_jni_");
        Path tmpDir = mkDir(rootTmp, "tmp");

        try {
            // 1. All 8 operations via real MagJrnEngine + MagJrnCodec
            Path d1 = mkDir(rootTmp, "ops");
            try (MagJrnEngine eng = new MagJrnEngine(d1.toString(), tmpDir.toString(), prodLib)) {
                String info = eng.getEngineInfo();
                check("ENGINE_INFO JSON", info.contains("F_OFD_SETLK") && info.contains("361") && info.contains("3584"), info);

                MagJrnResponse v0 = eng.verify();
                check("OP V (empty)", v0.isOk() && v0.count == 0, "rc=" + v0.rc);

                String op1 = "00000000-0000-4000-8000-000000000001";
                MagJrnResponse a1 = eng.append(op1, "2026-12-21T08:00:00+01:00", 'I', "NITRO", 100, 0, "INIT_NITRO");
                check("OP A (Init NITRO 100)", a1.isOk() && a1.stock[0] == 100 && a1.initialized[0], "rc=" + a1.rc + " stock=" + a1.stock[0]);

                // Idempotent duplicate (same OPID, cross-timezone equivalent UTC)
                MagJrnResponse a1d = eng.append(op1.toUpperCase(), "2026-12-21T07:00:00+00:00", 'I', "NITRO", 100, 0, "INIT_NITRO");
                check("OP A (idempotent duplicate cross-tz + uppercase)", a1d.isOk() && "DUPLICATO_IDENTICO".equals(a1d.result), a1d.result);

                // OPID conflict
                MagJrnResponse a1c = eng.append(op1, "2026-12-21T08:00:00+01:00", 'C', "NITRO", 5, 0, "CONFLICT");
                check("OP A (OPID conflict -> RC 6)", a1c.rc == 6, "rc=" + a1c.rc + " " + a1c.rcLabel);

                MagJrnResponse a2 = eng.append("00000000-0000-4000-8000-000000000002", "2026-12-21T08:05:00+01:00", 'C', "NITRO", 50, 0, "CARICO_50");
                MagJrnResponse a3 = eng.append("00000000-0000-4000-8000-000000000003", "2026-12-21T08:10:00+01:00", 'U', "NITRO", 30, 0, "SCARICO_30");
                MagJrnResponse a4 = eng.append("00000000-0000-4000-8000-000000000004", "2026-12-21T08:15:00+01:00", 'R', "NITRO", -15, 2, "RETT_MENO_15");
                check("OP A (C/U/R sequence -> stock=105)", a2.isOk() && a3.isOk() && a4.isOk() && a4.stock[0] == 105,
                        "rcs=" + a2.rc + "," + a3.rc + "," + a4.rc + " stock=" + a4.stock[0]);

                // Insufficient stock
                MagJrnResponse aIns = eng.append("00000000-0000-4000-8000-000000000005", "2026-12-21T08:20:00+01:00", 'U', "NITRO", 999, 0, "TOO_MUCH");
                check("OP A (insufficient stock -> RC 4)", aIns.rc == 4, "rc=" + aIns.rc);

                MagJrnResponse s = eng.status();
                check("OP S (status)", s.isOk() && s.count == 4 && s.stock[0] == 105, "cnt=" + s.count + " stock=" + s.stock[0]);

                MagJrnResponse h = eng.history(1, 20);
                boolean hOk = h.isOk() && h.page.size() == 4 && h.page.get(3).delta == -15 && h.page.get(3).endSentinel == '#';
                check("OP H (history 4 records)", hOk, "page=" + h.page.size());

                MagJrnResponse qFound = eng.queryOpid("00000000-0000-4000-8000-000000000003");
                MagJrnResponse qMiss = eng.queryOpid("00000000-0000-4000-8000-0000000000ff");
                check("OP Q (found & not found)", qFound.isOk() && qFound.found && qMiss.isOk() && !qMiss.found,
                        "f1=" + qFound.found + " f2=" + qMiss.found);

                MagJrnResponse k = eng.lock();
                MagJrnResponse u = eng.unlock();
                check("OP K/U (lock/unlock same engine thread)", k.isOk() && u.isOk(), "k=" + k.rc + " u=" + u.rc);

                // History pagination > 20 records
                for (int i = 5; i <= 25; i++) {
                    String opid = String.format("00000000-0000-4000-8000-%012d", i + 100);
                    String ts = String.format("2026-12-21T09:%02d:00+01:00", i);
                    eng.append(opid, ts, 'C', "NITRO", 1, 0, "PAGE_" + i);
                }
                MagJrnResponse p1 = eng.history(1, 20);
                MagJrnResponse p2 = eng.history(21, 20);
                check("OP H pagination (20 + 5 = 25)", p1.page.size() == 20 && p2.page.size() == 5,
                        "p1=" + p1.page.size() + " p2=" + p2.page.size());

                // 8 concurrent Java threads serialized safely
                ExecutorService pool = Executors.newFixedThreadPool(8);
                List<Callable<MagJrnResponse>> tasks = new ArrayList<>();
                for (int t = 0; t < 8; t++) {
                    final int idx = t;
                    tasks.add(() -> {
                        String opid = UUID.randomUUID().toString();
                        return eng.append(opid, "2026-12-21T11:00:00+01:00", 'C', "NITRO", 1, 0, "THR_" + idx);
                    });
                }
                List<Future<MagJrnResponse>> futs = pool.invokeAll(tasks);
                int thrOk = 0;
                for (Future<MagJrnResponse> f : futs) {
                    if (f.get().isOk()) thrOk++;
                }
                pool.shutdownNow();
                MagJrnResponse vAfter = eng.verify();
                check("CONCURRENCY (8 Java threads serialized)", thrOk == 8 && vAfter.isOk() && vAfter.count == 33,
                        "thrOk=" + thrOk + " cnt=" + vAfter.count);

                // Bitflip corruption detection -> RC 10
                Path dCorrupt = mkDir(rootTmp, "corrupt");
                byte[] good = Files.readAllBytes(d1.resolve("movimenti.dat"));
                good[105] ^= 0x01;
                Files.write(dCorrupt.resolve("movimenti.dat"), good);
                MagJrnResponse vBad = new MagJrnEngine(dCorrupt.toString(), tmpDir.toString(), prodLib).verify();
                check("CORRUPT bitflip -> RC 10 INTEGRITY", vBad.rc == 10, "rc=" + vBad.rc);

                // Partial tail (real truncated record: 32 full + 100B of 33rd) -> RC 11 -> Recover -> RC 0
                Path dPart = mkDir(rootTmp, "partial");
                byte[] goodPart = Files.readAllBytes(d1.resolve("movimenti.dat"));
                byte[] truncPart = Arrays.copyOf(goodPart, goodPart.length - 71);
                Files.write(dPart.resolve("movimenti.dat"), truncPart);
                try (MagJrnEngine ePart = new MagJrnEngine(dPart.toString(), tmpDir.toString(), prodLib)) {
                    MagJrnResponse vp = ePart.verify();
                    MagJrnResponse rp = ePart.recover();
                    MagJrnResponse va = ePart.verify();
                    check("PARTIAL tail (V=11 -> R=0 -> V=0)", vp.rc == 11 && rp.isOk() && va.isOk() && va.count == 32,
                            "vp=" + vp.rc + " rp=" + rp.rc + " va=" + va.rc + " cnt=" + va.count);
                }

                // Non-numeric garbage tail -> RC 10 CODA_NON_VALIDA (must NOT be silently truncated)
                Path dGarb = mkDir(rootTmp, "garbage_tail");
                try (FileOutputStream fos = new FileOutputStream(dGarb.resolve("movimenti.dat").toFile())) {
                    fos.write(goodPart);
                    fos.write("GARBAGE_NON_RECORD".getBytes(StandardCharsets.US_ASCII));
                }
                try (MagJrnEngine eGarb = new MagJrnEngine(dGarb.toString(), tmpDir.toString(), prodLib)) {
                    MagJrnResponse vg = eGarb.verify();
                    check("GARBAGE tail -> RC 10 CODA_NON_VALIDA", vg.rc == 10, "rc=" + vg.rc + " " + vg.diag);
                }

                // Permission errors: read-only dir & read-only journal
                Path roDir = mkDir(rootTmp, "ro_dir");
                Files.setPosixFilePermissions(roDir, PosixFilePermissions.fromString("r-xr-xr-x"));
                try (MagJrnEngine eRo = new MagJrnEngine(roDir.toString(), tmpDir.toString(), prodLib)) {
                    MagJrnResponse vr = eRo.verify();
                    check("PERM read-only dir -> RC 12 ERR=000000013", vr.rc == 12 && vr.diag.contains("000000013"), vr.diag);
                } finally {
                    Files.setPosixFilePermissions(roDir, PosixFilePermissions.fromString("rwx------"));
                }

                Path roJrn = mkDir(rootTmp, "ro_jrn");
                Files.copy(d1.resolve("movimenti.dat"), roJrn.resolve("movimenti.dat"));
                Files.setPosixFilePermissions(roJrn.resolve("movimenti.dat"), PosixFilePermissions.fromString("r--r--r--"));
                try (MagJrnEngine eRoJ = new MagJrnEngine(roJrn.toString(), tmpDir.toString(), prodLib)) {
                    MagJrnResponse vr = eRoJ.verify();
                    MagJrnResponse ar = eRoJ.append(UUID.randomUUID().toString(), "2026-12-21T12:00:00+00:00", 'C', "NITRO", 1, 0, "RO");
                    check("PERM read-only movimenti.dat (V=0, A=12)", vr.isOk() && ar.rc == 12, "v=" + vr.rc + " a=" + ar.rc);
                } finally {
                    Files.setPosixFilePermissions(roJrn.resolve("movimenti.dat"), PosixFilePermissions.fromString("rw-------"));
                }
            }

            // 2. Persistence across full JVM process restart
            Path dPers = mkDir(rootTmp, "persist");
            Process pSeed = spawnChild(cp, "child-seed", prodLib, dPers, tmpDir);
            String outSeed = readAll(pSeed);
            int rcSeed = pSeed.waitFor();
            Process pVer = spawnChild(cp, "child-verify", prodLib, dPers, tmpDir);
            String outVer = readAll(pVer);
            int rcVer = pVer.waitFor();
            check("RESTART persistence across 2 JVMs", rcSeed == 0 && rcVer == 0, outSeed + " / " + outVer);

            // 3. Cross-process lock contention + SIGKILL force-stop auto-release
            Process pHold = spawnChild(cp, "child-hold-lock", prodLib, dPers, tmpDir);
            byte[] lineBuf = new byte[64];
            int n = pHold.getInputStream().read(lineBuf);
            String holdMsg = n > 0 ? new String(lineBuf, 0, n, StandardCharsets.UTF_8).trim() : "";

            Process pContend = spawnChild(cp, "child-try-verify", prodLib, dPers, tmpDir);
            String outContend = readAll(pContend);
            int rcContend = pContend.waitFor();
            check("CONCURRENCY cross-JVM lock contention -> RC 13", rcContend == 13 && holdMsg.contains("LOCKED=0"),
                    "hold=" + holdMsg + " contend=" + rcContend + " " + outContend);

            pHold.destroyForcibly();
            pHold.waitFor();
            Process pAfterKill = spawnChild(cp, "child-verify", prodLib, dPers, tmpDir);
            String outAfterKill = readAll(pAfterKill);
            int rcAfterKill = pAfterKill.waitFor();
            check("FORCE-STOP SIGKILL releases F_OFD_SETLK cleanly", rcAfterKill == 0, outAfterKill);

            // 4. SIGKILL during rapid append burst
            Path dBurst = mkDir(rootTmp, "burst_kill");
            Process pBurst = spawnChild(cp, "child-burst-append", prodLib, dBurst, tmpDir);
            byte[] bReady = new byte[32];
            pBurst.getInputStream().read(bReady);
            Thread.sleep(40);
            pBurst.destroyForcibly();
            pBurst.waitFor();
            try (MagJrnEngine eBurst = new MagJrnEngine(dBurst.toString(), tmpDir.toString(), prodLib)) {
                MagJrnResponse vb = eBurst.verify();
                if (vb.rc == 11) {
                    MagJrnResponse rb = eBurst.recover();
                    vb = eBurst.verify();
                    check("FORCE-STOP during burst (recovered cleanly)", rb.isOk() && vb.isOk() && vb.count >= 10,
                            "cnt=" + vb.count);
                } else {
                    check("FORCE-STOP during burst (journal consistent)", vb.isOk() && vb.count >= 10,
                            "rc=" + vb.rc + " cnt=" + vb.count);
                }
            }

            // 5. Interrupted transactions via FI hooks across JVM restart
            byte[] seedBytes = Files.readAllBytes(dPers.resolve("movimenti.dat"));
            byte[] seedPartial = Arrays.copyOf(seedBytes, seedBytes.length - 71);
            String[] hooks = { "P01", "P02", "B01", "B03", "B04", "C01", "C02", "C04", "R01", "R02" };
            int fiOk = 0;
            StringBuilder fiDetail = new StringBuilder();
            for (String h : hooks) {
                Path dFi = mkDir(rootTmp, "fi_" + h);
                Files.write(dFi.resolve("movimenti.dat"), seedPartial);
                Process pc = spawnChildWithEnv(cp, "MAGJRN_ABORT_AT", h, "child-recover", fiLib, dFi, tmpDir);
                readAll(pc);
                pc.waitFor();
                // Restart fresh JVM and recover
                Process pr = spawnChild(cp, "child-recover", fiLib, dFi, tmpDir);
                String ro = readAll(pr);
                int rr = pr.waitFor();
                Process pv = spawnChild(cp, "child-verify", fiLib, dFi, tmpDir, "1", "200");
                String vo = readAll(pv);
                int rv = pv.waitFor();
                boolean ok = (h.startsWith("R")) ? (rr == 0 || rr == 11 || rr == 12) : (rr == 0 && rv == 0);
                if (ok) {
                    fiOk++;
                } else {
                    fiDetail.append(h).append("(r=").append(rr).append(",v=").append(rv).append(":").append(ro).append("/").append(vo).append(") ");
                }
            }
            check("FI crash+restart recovery (" + hooks.length + " hooks)", fiOk == hooks.length,
                    fiOk + "/" + hooks.length + " " + fiDetail);

            // 6. POSIX write error / simulated storage full (FSYNC_FILE, FSYNC_DIR, RENAME_REPLACE + prlimit --fsize)
            Path dFs = mkDir(rootTmp, "fi_fsync");
            Process pf1 = spawnChildWithEnv(cp, "MAG_POSIX_FAIL_OP", "FSYNC_FILE", "child-append-one",
                    fiLib, dFs, tmpDir, "00000000-0000-4000-8000-000000000f01", "I", "50");
            String of1 = readAll(pf1);
            int rf1 = pf1.waitFor();
            check("STORAGE_ERR FSYNC_FILE -> RC 12 (never false OK)", rf1 == 12, of1);

            Path dFd = mkDir(rootTmp, "fi_fsync_dir");
            Process pf2 = spawnChildWithEnv(cp, "MAG_POSIX_FAIL_OP", "FSYNC_DIR", "child-append-one",
                    fiLib, dFd, tmpDir, "00000000-0000-4000-8000-000000000f02", "I", "50");
            String of2 = readAll(pf2);
            int rf2 = pf2.waitFor();
            check("STORAGE_ERR FSYNC_DIR -> RC 12 (never false OK)", rf2 == 12, of2);

            Path dRen = mkDir(rootTmp, "fi_ren");
            Files.write(dRen.resolve("movimenti.dat"), seedPartial);
            Process pf3 = spawnChildWithEnv(cp, "MAG_POSIX_FAIL_OP", "RENAME_REPLACE", "child-recover",
                    fiLib, dRen, tmpDir);
            String of3 = readAll(pf3);
            int rf3 = pf3.waitFor();
            check("STORAGE_ERR RENAME_REPLACE -> RC 12 (never false OK)", rf3 == 12, of3);

            // Real OS RLIMIT_FSIZE = 100 bytes -> write fails on 171B record
            Path dFull = mkDir(rootTmp, "rlimit_fsize");
            ProcessBuilder pbFull = new ProcessBuilder(
                    "prlimit", "--fsize=100", "--",
                    System.getProperty("java.home") + "/bin/java",
                    "-cp", cp, "MagJrnAndroidIntegrationTest",
                    "child-append-one", prodLib, dFull.toString(), tmpDir.toString(),
                    "00000000-0000-4000-8000-000000000f99", "I", "10"
            ).redirectErrorStream(true);
            Process pFull = pbFull.start();
            String oFull = readAll(pFull);
            int rFull = pFull.waitFor();
            check("STORAGE_FULL prlimit --fsize=100 -> non-zero RC", rFull != 0, "rc=" + rFull + " " + oFull);

            System.out.println("\nANDROID_HOST_JNI SUMMARY: PASS=" + gPass + " FAIL=" + gFail);
            System.exit(gFail == 0 ? 0 : 1);
        } finally {
            // Cleanup temp dirs safely
            Files.walk(rootTmp)
                    .sorted((a, b) -> b.compareTo(a))
                    .forEach(p -> {
                        try { Files.deleteIfExists(p); } catch (Exception ignored) {}
                    });
        }
    }
}
