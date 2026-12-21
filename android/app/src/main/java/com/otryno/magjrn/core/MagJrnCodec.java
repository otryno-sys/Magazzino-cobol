package com.otryno.magjrn.core;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Pure serialization/deserialization codec between Java objects and the
 * fixed-length COBOL binary blocks defined by MAGJRNIF (361B JRQ, 3584B JRS)
 * and MAGDEF (170B MOV-REC).
 *
 * ZERO warehouse business logic lives here — all validation and state rules
 * are executed exclusively by the COBOL MAGJRN engine.
 */
public final class MagJrnCodec {
    public static final int JRQ_LEN = 361;
    public static final int JRS_LEN = 3584;
    public static final int MOV_REC_LEN = 170;

    public static final String[] MATERIALS = { "NITRO", "CARBOLINE", "KITZINC" };

    private static final DateTimeFormatter ISO_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.ROOT);

    private static final String[] RC_LABELS = {
            "OK",
            "USAGE",
            "MAT_UNKNOWN",
            "QTY_INVALID",
            "INSUFFICIENT",
            "TS_INVALID",
            "OPID_CONFLICT",
            "INIT_EXISTS",
            "INIT_MISSING",
            "ADJ_INVALID",
            "INTEGRITY",
            "JOURNAL_PARTIAL",
            "IO_ERROR",
            "LOCKED",
            "THRESHOLD_BAD",
            "TS_ORDER",
            "ADJ_REF_NOTFOUND",
            "ADJ_REF_MATERIAL",
            "OPID_INVALID"
    };

    private MagJrnCodec() {}

    public static String rcLabel(int rc) {
        if (rc >= 0 && rc < RC_LABELS.length) {
            return RC_LABELS[rc];
        }
        return "UNKNOWN_" + rc;
    }

    public static String nowIso() {
        return OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS).format(ISO_FMT);
    }

    public static byte[] encodeRequest(MagJrnRequest req) {
        byte[] buf = new byte[JRQ_LEN];
        Arrays.fill(buf, (byte) ' ');

        buf[0] = (byte) (req.func & 0xFF);
        writeAscii(buf, 1, 200, req.dir);
        writeAscii(buf, 201, 36, req.opid);
        writeAscii(buf, 237, 25, req.tsIso);
        buf[262] = (byte) (req.type == 0 ? ' ' : (req.type & 0xFF));
        writeAscii(buf, 263, 10, req.material);
        writeSignedSeparate(buf, 273, 7, req.qty);
        writeUnsigned(buf, 281, 9, req.refSeq);
        writeAscii(buf, 290, 60, req.reason);
        writeUnsigned(buf, 350, 9, req.fromSeq);
        writeUnsigned(buf, 359, 2, req.count);
        return buf;
    }

    public static MagJrnResponse decodeResponse(byte[] buf) {
        if (buf == null || buf.length != JRS_LEN) {
            throw new IllegalArgumentException(
                    "Invalid JRS-BLOCK length: " + (buf == null ? "null" : buf.length)
                            + " (expected " + JRS_LEN + ")");
        }

        int rc = (int) parseUnsigned(buf, 0, 2, -1);
        String result = readAsciiTrim(buf, 2, 24);
        String diag = readAsciiTrim(buf, 26, 80);
        long seq = parseUnsigned(buf, 106, 9, 0);
        long count = parseUnsigned(buf, 115, 9, 0);
        String lastChk = readAsciiTrim(buf, 124, 10);
        String lastTs = readAsciiTrim(buf, 134, 14);

        long[] stock = new long[3];
        for (int i = 0; i < 3; i++) {
            stock[i] = parseCobolSignedDisplay(buf, 148 + i * 9, 9);
        }

        boolean[] initialized = new boolean[3];
        for (int i = 0; i < 3; i++) {
            initialized[i] = buf[175 + i] == (byte) 'S';
        }

        boolean found = buf[178] == (byte) 'S';
        int tailLen = (int) parseUnsigned(buf, 179, 3, 0);
        int pageCount = (int) parseUnsigned(buf, 182, 2, 0);
        if (pageCount < 0) {
            pageCount = 0;
        }
        if (pageCount > 20) {
            pageCount = 20;
        }

        List<MovementRecord> page = new ArrayList<>(pageCount);
        for (int i = 0; i < pageCount; i++) {
            int off = 184 + i * MOV_REC_LEN;
            page.add(decodeMovement(buf, off));
        }

        return new MagJrnResponse(
                rc, rcLabel(rc), result, diag, seq, count, lastChk, lastTs,
                stock, initialized, found, tailLen, pageCount, page);
    }

    public static MovementRecord decodeMovement(byte[] buf, int off) {
        long seq = parseUnsigned(buf, off, 9, 0);
        String opid = readAsciiTrim(buf, off + 9, 36);
        String tsUtc = readAsciiTrim(buf, off + 45, 14);
        int tzMin = (int) parseSignedSeparate(buf, off + 59, 5);
        char type = (char) (buf[off + 64] & 0xFF);
        String mat = readAsciiTrim(buf, off + 65, 10);
        int qty = (int) parseUnsigned(buf, off + 75, 7, 0);
        int delta = (int) parseSignedSeparate(buf, off + 82, 8);
        long refSeq = parseUnsigned(buf, off + 90, 9, 0);
        String reason = readAsciiTrim(buf, off + 99, 60);
        String chk = readAsciiTrim(buf, off + 159, 10);
        char endSentinel = (char) (buf[off + 169] & 0xFF);
        return new MovementRecord(seq, opid, tsUtc, tzMin, type, mat, qty, delta, refSeq, reason, chk, endSentinel);
    }

    private static void writeAscii(byte[] buf, int off, int len, String value) {
        if (value == null) {
            return;
        }
        byte[] raw = value.getBytes(StandardCharsets.ISO_8859_1);
        int n = Math.min(len, raw.length);
        System.arraycopy(raw, 0, buf, off, n);
    }

    private static void writeUnsigned(byte[] buf, int off, int digits, long value) {
        long v = Math.max(0L, value);
        String fmt = String.format(Locale.ROOT, "%0" + digits + "d", v);
        if (fmt.length() > digits) {
            fmt = fmt.substring(fmt.length() - digits);
        }
        writeAscii(buf, off, digits, fmt);
    }

    private static void writeSignedSeparate(byte[] buf, int off, int digits, int value) {
        buf[off] = (byte) (value < 0 ? '-' : '+');
        long abs = Math.abs((long) value);
        writeUnsigned(buf, off + 1, digits, abs);
    }

    private static String readAsciiTrim(byte[] buf, int off, int len) {
        int end = off + len;
        while (end > off && (buf[end - 1] == (byte) ' ' || buf[end - 1] == 0)) {
            end--;
        }
        return new String(buf, off, end - off, StandardCharsets.ISO_8859_1);
    }

    private static long parseUnsigned(byte[] buf, int off, int len, long fallback) {
        long val = 0;
        boolean seenDigit = false;
        for (int i = 0; i < len; i++) {
            int c = buf[off + i] & 0xFF;
            if (c >= '0' && c <= '9') {
                val = val * 10 + (c - '0');
                seenDigit = true;
            } else if (c == ' ' || c == 0) {
                if (seenDigit) {
                    return fallback;
                }
            } else {
                return fallback;
            }
        }
        return seenDigit ? val : fallback;
    }

    private static long parseSignedSeparate(byte[] buf, int off, int len) {
        if (len < 2) {
            return 0;
        }
        int signChar = buf[off] & 0xFF;
        int sign = (signChar == '-') ? -1 : 1;
        long mag = parseUnsigned(buf, off + 1, len - 1, 0);
        return sign * mag;
    }

    /**
     * Decodes GnuCOBOL PIC S9(n) DISPLAY (trailing overpunch).
     * Supports GnuCOBOL default ASCII sign encoding ('p'..'y' = -0..-9)
     * as well as EBCDIC overpunch ('A'..'I' = +1..+9, 'J'..'R' = -1..-9, '{'=+0, '}'=-0).
     */
    static long parseCobolSignedDisplay(byte[] buf, int off, int len) {
        long val = 0;
        boolean neg = false;
        for (int i = 0; i < len; i++) {
            int c = buf[off + i] & 0xFF;
            if (c >= '0' && c <= '9') {
                val = val * 10 + (c - '0');
            } else if (i == len - 1 && c >= 'p' && c <= 'y') {
                val = val * 10 + (c - 'p');
                neg = true;
            } else if (i == len - 1 && c >= 'A' && c <= 'I') {
                val = val * 10 + (c - 'A' + 1);
            } else if (i == len - 1 && c >= 'J' && c <= 'R') {
                val = val * 10 + (c - 'J' + 1);
                neg = true;
            } else if (i == len - 1 && c == '{') {
                val = val * 10;
            } else if (i == len - 1 && c == '}') {
                val = val * 10;
                neg = true;
            } else if (c == ' ' || c == 0) {
                continue;
            } else {
                return 0;
            }
        }
        return neg ? -val : val;
    }
}
