/*
 * test_abi_layout.c - Verifica indipendente in memoria C di offset,
 * dimensioni, signedness (-fsign=ascii vs -fsign=ebcdic), e compatibilita'
 * JRS-BLOCK (9-byte JRS-STOCK = 3584B vs 10-byte SIGN LEADING SEPARATE = 3587B).
 */
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <libcob.h>

void ABI_FILL_ALL(char *jrq, char *jrs, char *mov, char *thr,
                  char *uns, char *sgn, char *sgn_neg, char *sls, char *sls_neg);

static int g_pass = 0, g_fail = 0;

#define EXPECT_MEM(name, ptr, off, len, expected) do { \
    if (memcmp((ptr) + (off), (expected), (len)) == 0) { g_pass++; } \
    else { \
        g_fail++; \
        fprintf(stderr, "FAIL %s at offset %zu len %zu: got [%.*s] exp [%s]\n", \
                (name), (size_t)(off), (size_t)(len), (int)(len), (ptr) + (off), (expected)); \
    } \
} while (0)

int main(int argc, char **argv) {
    /*
     * Mode:
     *   ascii  -> default -fsign=ascii, 9-byte JRS-STOCK (3584B JRS-BLOCK)
     *   ebcdic -> -fsign=ebcdic, 9-byte JRS-STOCK (3584B JRS-BLOCK)
     *   sls    -> 10-byte JRS-STOCK SIGN LEADING SEPARATE (3587B JRS-BLOCK)
     */
    const char *mode = (argc > 1) ? argv[1] : "ascii";
    int is_sls = (strcmp(mode, "sls") == 0);
    int is_ebcdic = (strcmp(mode, "ebcdic") == 0);

    char jrq[512];
    char jrs[4096];
    char mov[256];
    char thr[128];
    char uns[16], sgn[16], sgn_neg[16], sls[16], sls_neg[16];

    memset(jrq, 0xAA, sizeof(jrq));
    memset(jrs, 0xAA, sizeof(jrs));
    memset(mov, 0xAA, sizeof(mov));
    memset(thr, 0xAA, sizeof(thr));
    memset(uns, 0xAA, sizeof(uns));
    memset(sgn, 0xAA, sizeof(sgn));
    memset(sgn_neg, 0xAA, sizeof(sgn_neg));
    memset(sls, 0xAA, sizeof(sls));
    memset(sls_neg, 0xAA, sizeof(sls_neg));

    cob_init(0, NULL);
    ABI_FILL_ALL(jrq, jrs, mov, thr, uns, sgn, sgn_neg, sls, sls_neg);
    cob_tidy();

    /* 1. Exact sentinel check: no overrun past declared length */
    int jrs_len = is_sls ? 3587 : 3584;
    if ((unsigned char)mov[169] == '#' && (unsigned char)mov[170] == 0xAA) g_pass++;
    else { g_fail++; fprintf(stderr, "FAIL MOV-REC exact length 170\n"); }

    if ((unsigned char)thr[76] == '#' && (unsigned char)thr[77] == 0xAA) g_pass++;
    else { g_fail++; fprintf(stderr, "FAIL THR-REC exact length 77\n"); }

    if ((unsigned char)jrq[360] == '5' && (unsigned char)jrq[361] == 0xAA) g_pass++;
    else { g_fail++; fprintf(stderr, "FAIL JRQ-BLOCK exact length 361\n"); }

    if ((unsigned char)jrs[jrs_len - 1] == ' ' && (unsigned char)jrs[jrs_len] == 0xAA) g_pass++;
    else { g_fail++; fprintf(stderr, "FAIL JRS-BLOCK exact length %d\n", jrs_len); }

    /* 2. MOV-REC (170B) field-by-field byte offsets */
    EXPECT_MEM("MOV-SEQ",     mov,   0,  9, "123456789");
    EXPECT_MEM("MOV-OPID",    mov,   9, 36, "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee");
    EXPECT_MEM("MOV-TS-UTC",  mov,  45, 14, "20261221123456");
    EXPECT_MEM("MOV-TZ-MIN",  mov,  59,  5, "-0330");
    EXPECT_MEM("MOV-TYPE",    mov,  64,  1, "R");
    EXPECT_MEM("MOV-MAT",     mov,  65, 10, "KITZINC   ");
    EXPECT_MEM("MOV-QTY",     mov,  75,  7, "7654321");
    EXPECT_MEM("MOV-DELTA",   mov,  82,  8, "-0001234");
    EXPECT_MEM("MOV-REF-SEQ", mov,  90,  9, "987654321");
    EXPECT_MEM("MOV-REASON",  mov,  99, 15, "REASON_SENTINEL");
    EXPECT_MEM("MOV-CHK",     mov, 159, 10, "3471530898");
    EXPECT_MEM("MOV-END",     mov, 169,  1, "#");

    /* 3. THR-REC (77B) field-by-field byte offsets */
    EXPECT_MEM("THR-SEQ",     thr,  0,  9, "111222333");
    EXPECT_MEM("THR-OPID",    thr,  9, 36, "11111111-2222-4333-8444-555555555555");
    EXPECT_MEM("THR-TS-UTC",  thr, 45, 14, "20260102030405");
    EXPECT_MEM("THR-MAT",     thr, 59, 10, "NITRO     ");
    EXPECT_MEM("THR-MIN",     thr, 69,  7, "0000420");
    EXPECT_MEM("THR-END",     thr, 76,  1, "#");

    /* 4. JRQ-BLOCK (361B) field-by-field byte offsets */
    EXPECT_MEM("JRQ-FUNC",     jrq,   0,  1, "A");
    EXPECT_MEM("JRQ-DIR",      jrq,   1,  9, "/data/dir");
    EXPECT_MEM("JRQ-OPID",     jrq, 201, 36, "ffffffff-1111-4222-8333-444444444444");
    EXPECT_MEM("JRQ-TS-ISO",   jrq, 237, 25, "2026-12-21T10:20:30+01:00");
    EXPECT_MEM("JRQ-TYPE",     jrq, 262,  1, "C");
    EXPECT_MEM("JRQ-MAT",      jrq, 263, 10, "CARBOLINE ");
    EXPECT_MEM("JRQ-QTY",      jrq, 273,  8, "-0000042");
    EXPECT_MEM("JRQ-REF-SEQ",  jrq, 281,  9, "000000007");
    EXPECT_MEM("JRQ-REASON",   jrq, 290, 10, "JRQ_REASON");
    EXPECT_MEM("JRQ-FROM-SEQ", jrq, 350,  9, "000000012");
    EXPECT_MEM("JRQ-COUNT",    jrq, 359,  2, "15");

    /* 5. JRS-BLOCK (3584B vs 3587B) field-by-field byte offsets */
    int shift = is_sls ? 3 : 0;
    EXPECT_MEM("JRS-RC",       jrs,   0,  2, "11");
    EXPECT_MEM("JRS-RESULT",   jrs,   2, 15, "RESULT_SENTINEL");
    EXPECT_MEM("JRS-DIAG",     jrs,  26, 13, "DIAG_SENTINEL");
    EXPECT_MEM("JRS-SEQ",      jrs, 106,  9, "444555666");
    EXPECT_MEM("JRS-COUNT",    jrs, 115,  9, "777888999");
    EXPECT_MEM("JRS-LAST-CHK", jrs, 124, 10, "1234567890");
    EXPECT_MEM("JRS-LAST-TS",  jrs, 134, 14, "20261221235959");
    if (is_sls) {
        EXPECT_MEM("JRS-STOCK(1..3) SLS", jrs, 148, 30, "+000000101+000000202+000000303");
    } else if (is_ebcdic) {
        /* EBCDIC overpunch: +1 -> 'A', +2 -> 'B', +3 -> 'C' */
        EXPECT_MEM("JRS-STOCK(1..3) EBCDIC", jrs, 148, 27, "00000010A00000020B00000030C");
    } else {
        /* ASCII overpunch: positive digits remain '0'..'9' */
        EXPECT_MEM("JRS-STOCK(1..3) ASCII", jrs, 148, 27, "000000101000000202000000303");
    }
    EXPECT_MEM("JRS-INIT",     jrs, 175 + shift, 3, "SNS");
    EXPECT_MEM("JRS-FOUND",    jrs, 178 + shift, 1, "S");
    EXPECT_MEM("JRS-TAIL-LEN", jrs, 179 + shift, 3, "123");
    EXPECT_MEM("JRS-PAGE-N",   jrs, 182 + shift, 2, "20");
    EXPECT_MEM("JRS-PAGE(1)",  jrs, 184 + shift, 5, "PAGE1");
    EXPECT_MEM("JRS-PAGE(20)", jrs, 184 + shift + 19 * 170, 6, "PAGE20");

    /* 6. Signedness raw byte comparison */
    EXPECT_MEM("UNS +123", uns, 0, 9, "000000123");
    EXPECT_MEM("SLS +123", sls, 0, 10, "+000000123");
    EXPECT_MEM("SLS -123", sls_neg, 0, 10, "-000000123");
    if (is_ebcdic) {
        EXPECT_MEM("SGN +123 EBCDIC", sgn, 0, 9, "00000012C");
        EXPECT_MEM("SGN -123 EBCDIC", sgn_neg, 0, 9, "00000012L");
    } else {
        /* GnuCOBOL ASCII sign encoding: +123 -> '3' (0x33), -123 -> 's' (0x73) */
        const char exp_pos[] = "000000123";
        const char exp_neg[] = { '0','0','0','0','0','0','1','2', 0x73 };
        EXPECT_MEM("SGN +123 ASCII", sgn, 0, 9, exp_pos);
        EXPECT_MEM("SGN -123 ASCII", sgn_neg, 0, 9, exp_neg);
    }

    if (g_fail == 0) {
        printf("\033[32mPASS\033[0m ABI_LAYOUT[%s]: JRS_LEN=%d SHIFT=%d PASS=%d FAIL=%d\n",
               mode, jrs_len, shift, g_pass, g_fail);
        return 0;
    }
    printf("\033[31mFAIL\033[0m ABI_LAYOUT[%s]: PASS=%d FAIL=%d\n", mode, g_pass, g_fail);
    return 1;
}
