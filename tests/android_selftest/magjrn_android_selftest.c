/*
 * magjrn_android_selftest.c - Standalone ARM64 Android CLI selftest (adb shell)
 *
 * Esegue il motore COBOL MAGJRN reale e le primitive POSIX su un dispositivo
 * Android ARM64 reale (/data/local/tmp/magjrn_selftest) verificando:
 *  V, S, H, A (I/C/U/R), Q, K, U, idempotenza e recupero R su coda parziale.
 */

#define _POSIX_C_SOURCE 200809L

#include <stddef.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <unistd.h>
#include <libcob.h>

extern int MAGJRN(cob_u8_t *jrq, cob_u8_t *jrs);

static int g_pass = 0, g_fail = 0;

static void fill_field(cob_u8_t *buf, int off, int len, const char *s) {
    size_t n = strlen(s);
    if (n > (size_t)len) {
        n = (size_t)len;
    }
    memcpy(buf + off, s, n);
}

static int parse_rc(const cob_u8_t *jrs) {
    return (jrs[0] - '0') * 10 + (jrs[1] - '0');
}

static void call_jrn(char func, const char *dir, const char *opid,
                     const char *ts, char type, const char *mat,
                     const char *qty, const char *ref, const char *reason,
                     const char *from_seq, const char *cnt, cob_u8_t *jrs) {
    cob_u8_t jrq[361];
    memset(jrq, ' ', sizeof(jrq));
    memset(jrs, 0, 3584);
    jrq[0] = (cob_u8_t)func;
    fill_field(jrq, 1, 200, dir);
    fill_field(jrq, 201, 36, opid);
    fill_field(jrq, 237, 25, ts);
    jrq[262] = (cob_u8_t)type;
    fill_field(jrq, 263, 10, mat);
    fill_field(jrq, 273, 8, qty);
    fill_field(jrq, 281, 9, ref);
    fill_field(jrq, 290, 60, reason);
    fill_field(jrq, 350, 9, from_seq);
    fill_field(jrq, 359, 2, cnt);
    (void)MAGJRN(jrq, jrs);
}

static void expect_rc(const char *label, const cob_u8_t *jrs, int exp) {
    int got = parse_rc(jrs);
    if (got == exp) {
        g_pass++;
        printf("[PASS] %s (RC=%02d %.24s)\n", label, got, (const char *)(jrs + 2));
    } else {
        g_fail++;
        printf("[FAIL] %s: got RC=%02d exp=%02d res=%.24s diag=%.80s\n",
               label, got, exp, (const char *)(jrs + 2), (const char *)(jrs + 26));
    }
}

int main(int argc, char **argv) {
    const char *dir = (argc > 1) ? argv[1] : "/data/local/tmp/magjrn_selftest";
    char jpath[256];
    cob_u8_t jrs[3584];
    FILE *fp;

    mkdir(dir, 0700);
    setenv("TMPDIR", dir, 1);
    setenv("COB_DISABLE_WARNINGS", "Y", 1);
    cob_init(0, NULL);

    call_jrn('V', dir, "", "", ' ', "", "+0000000", "000000000", "", "000000000", "00", jrs);
    expect_rc("V empty dir", jrs, 0);

    call_jrn('A', dir, "00000000-0000-4000-8000-000000000101",
             "2026-12-21T10:00:00+01:00", 'I', "NITRO", "+0000100",
             "000000000", "ANDROID_SELFTEST_INIT", "000000000", "00", jrs);
    expect_rc("A Init NITRO 100", jrs, 0);

    call_jrn('A', dir, "00000000-0000-4000-8000-000000000101",
             "2026-12-21T10:00:00+01:00", 'I', "NITRO", "+0000100",
             "000000000", "ANDROID_SELFTEST_INIT", "000000000", "00", jrs);
    expect_rc("A Idempotent duplicate", jrs, 0);

    call_jrn('A', dir, "00000000-0000-4000-8000-000000000102",
             "2026-12-21T10:05:00+01:00", 'C', "NITRO", "+0000025",
             "000000000", "ANDROID_SELFTEST_LOAD", "000000000", "00", jrs);
    expect_rc("A Load NITRO 25", jrs, 0);

    call_jrn('A', dir, "00000000-0000-4000-8000-000000000103",
             "2026-12-21T10:10:00+01:00", 'U', "NITRO", "+0000010",
             "000000000", "ANDROID_SELFTEST_OUT", "000000000", "00", jrs);
    expect_rc("A Out NITRO 10", jrs, 0);

    call_jrn('A', dir, "00000000-0000-4000-8000-000000000104",
             "2026-12-21T10:15:00+01:00", 'R', "NITRO", "-0000005",
             "000000002", "ANDROID_SELFTEST_ADJ", "000000000", "00", jrs);
    expect_rc("A Adj NITRO -5", jrs, 0);

    call_jrn('S', dir, "", "", ' ', "", "+0000000", "000000000", "", "000000000", "00", jrs);
    expect_rc("S Status", jrs, 0);
    if (memcmp(jrs + 148, "000000110", 9) == 0) {
        g_pass++;
        printf("[PASS] Stock NITRO == 110\n");
    } else {
        g_fail++;
        printf("[FAIL] Stock NITRO got [%.9s] exp [000000110]\n", (const char *)(jrs + 148));
    }

    call_jrn('H', dir, "", "", ' ', "", "+0000000", "000000000", "", "000000001", "20", jrs);
    expect_rc("H History", jrs, 0);

    call_jrn('Q', dir, "00000000-0000-4000-8000-000000000103", "", ' ', "",
             "+0000000", "000000000", "", "000000000", "00", jrs);
    expect_rc("Q Query OPID", jrs, 0);

    call_jrn('K', dir, "", "", ' ', "", "+0000000", "000000000", "", "000000000", "00", jrs);
    expect_rc("K Lock", jrs, 0);

    call_jrn('U', dir, "", "", ' ', "", "+0000000", "000000000", "", "000000000", "00", jrs);
    expect_rc("U Unlock", jrs, 0);

    snprintf(jpath, sizeof(jpath), "%s/movimenti.dat", dir);
    fp = fopen(jpath, "r+b");
    if (fp != NULL) {
        long sz;
        fseek(fp, 0, SEEK_END);
        sz = ftell(fp);
        if (sz > 171) {
            /* Tronca l'ultimo record valido a 100 byte: coda parziale reale (RC 11) */
            if (truncate(jpath, sz - 71) != 0) {
                perror("truncate");
            }
        }
        fclose(fp);
    }
    call_jrn('V', dir, "", "", ' ', "", "+0000000", "000000000", "", "000000000", "00", jrs);
    expect_rc("V detects partial tail (RC 11)", jrs, 11);

    call_jrn('R', dir, "", "", ' ', "", "+0000000", "000000000", "", "000000000", "00", jrs);
    expect_rc("R recovers partial tail", jrs, 0);

    call_jrn('V', dir, "", "", ' ', "", "+0000000", "000000000", "", "000000000", "00", jrs);
    expect_rc("V clean after recover", jrs, 0);

    cob_tidy();
    printf("ANDROID_SELFTEST SUMMARY: PASS=%d FAIL=%d\n", g_pass, g_fail);
    return g_fail == 0 ? 0 : 1;
}
