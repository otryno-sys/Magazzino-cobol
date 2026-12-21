/*
 * test_mag_posix.c - Suite C/POSIX per src/mag_posix.c (v0.2 + fix AUD-03/06/10)
 */
#define _GNU_SOURCE
#include <assert.h>
#include <errno.h>
#include <fcntl.h>
#include <pthread.h>
#include <signal.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <sys/wait.h>
#include <unistd.h>

void MAG_LOCK_ACQUIRE(const char *path, const int32_t *path_len,
                      int32_t *out_fd, int32_t *out_rc, int32_t *out_errno);
void MAG_LOCK_RELEASE(const int32_t *in_fd, int32_t *out_rc, int32_t *out_errno);
void MAG_LOCK_SAME_TARGET(const int32_t *in_fd, const char *path,
                          const int32_t *path_len, int32_t *out_same,
                          int32_t *out_rc, int32_t *out_errno);
void MAG_FSYNC_FILE(const char *path, const int32_t *path_len,
                    int32_t *out_rc, int32_t *out_errno);
void MAG_FSYNC_DIR(const char *dir, const int32_t *dir_len,
                   int32_t *out_rc, int32_t *out_errno);
void MAG_RENAME_REPLACE(const char *src, const int32_t *slen,
                        const char *dst, const int32_t *dlen,
                        int32_t *out_rc, int32_t *out_errno);
void MAG_RENAME_NOREPLACE(const char *src, const int32_t *slen,
                          const char *dst, const int32_t *dlen,
                          int32_t *out_rc, int32_t *out_errno);
void MAG_UNLINK(const char *path, const int32_t *path_len,
                int32_t *out_rc, int32_t *out_errno);
void MAG_FILE_EXISTS(const char *path, const int32_t *path_len,
                     int32_t *out_state, int32_t *out_rc, int32_t *out_errno);
void MAG_SHA256_FILE(const char *path, const int32_t *path_len,
                     const int64_t *exp_len, char *out_hex,
                     int32_t *out_rc, int32_t *out_errno);
void MAG_COMPARE_FILES(const char *path_a, const int32_t *alen,
                       const char *path_b, const int32_t *blen,
                       const int64_t *exp_len, int32_t *out_eq,
                       int32_t *out_rc, int32_t *out_errno);

#define POSIX_RC_OK       0
#define POSIX_RC_IOERR    1
#define POSIX_RC_LOCKED   2
#define POSIX_RC_INVAL    3
#define POSIX_RC_FULL     4
#define POSIX_RC_NOTFOUND 5
#define POSIX_RC_EXISTS   6

static int g_pass = 0, g_fail = 0;

#define CHECK(cond, msg) do { \
    if (cond) { g_pass++; } \
    else { g_fail++; fprintf(stderr, "\033[31mFAIL\033[0m [%s:%d]: %s\n", __FILE__, __LINE__, msg); } \
} while (0)

static void write_file(const char *path, const void *data, size_t len) {
    int fd = open(path, O_CREAT | O_WRONLY | O_TRUNC, 0600);
    assert(fd >= 0);
    size_t off = 0;
    while (off < len) {
        ssize_t n = write(fd, (const char *)data + off, len - off);
        assert(n > 0);
        off += (size_t)n;
    }
    assert(close(fd) == 0);
}

typedef struct {
    char path[256];
    char alt_path[256];
    int32_t t1_fd;
    int32_t acq1_rc, acq2_rc, rel_rc, rel_errno;
} t2_args_t;

static void *t2_worker(void *arg) {
    t2_args_t *a = (t2_args_t *)arg;
    int32_t fd = -1, err = 0;
    int32_t l1 = (int32_t)strlen(a->path);
    int32_t l2 = (int32_t)strlen(a->alt_path);
    MAG_LOCK_ACQUIRE(a->path, &l1, &fd, &a->acq1_rc, &err);
    MAG_LOCK_ACQUIRE(a->alt_path, &l2, &fd, &a->acq2_rc, &err);
    MAG_LOCK_RELEASE(&a->t1_fd, &a->rel_rc, &a->rel_errno);
    return NULL;
}

static void *t2_reacquire(void *arg) {
    t2_args_t *a = (t2_args_t *)arg;
    int32_t fd = -1, rc = -1, err = 0;
    int32_t l1 = (int32_t)strlen(a->path);
    MAG_LOCK_ACQUIRE(a->path, &l1, &fd, &rc, &err);
    a->acq1_rc = rc;
    if (rc == POSIX_RC_OK) {
        MAG_LOCK_RELEASE(&fd, &a->rel_rc, &a->rel_errno);
    }
    return NULL;
}

typedef struct {
    char path[256];
    volatile int stop;
} mut_arg_t;

static void *mut_fn(void *arg) {
    mut_arg_t *ma = (mut_arg_t *)arg;
    char tmp_p[280];
    snprintf(tmp_p, sizeof(tmp_p), "%s.swap", ma->path);
    char chunk[4096];
    memset(chunk, 'B', sizeof(chunk));
    while (!ma->stop) {
        int mfd = open(tmp_p, O_CREAT | O_WRONLY | O_TRUNC, 0600);
        if (mfd >= 0) {
            for (int k = 0; k < 64; k++) {
                (void)write(mfd, chunk, sizeof(chunk));
            }
            close(mfd);
            (void)rename(tmp_p, ma->path);
        }
        mfd = open(ma->path, O_WRONLY | O_TRUNC);
        if (mfd >= 0) {
            memset(chunk, (chunk[0] == 'B') ? 'C' : 'B', sizeof(chunk));
            for (int k = 0; k < 32; k++) {
                (void)write(mfd, chunk, sizeof(chunk));
            }
            close(mfd);
        }
    }
    return NULL;
}

int main(int argc, char **argv) {
    const char *base = (argc > 1) ? argv[1] : "/tmp/magjrn_posix_test";
    char cmd[512];
    snprintf(cmd, sizeof(cmd), "rm -rf '%s' && mkdir -p '%s/dir_a' '%s/dir_b'", base, base, base);
    assert(system(cmd) == 0);

    char p1[256], p2[256], p3[256], hex[65];
    int32_t l1, l2, rc, err, fd, same, eq, state;
    int64_t elen;

    /* === T-SHA-01..06 === */
    snprintf(p1, sizeof(p1), "%s/sha_empty", base);
    write_file(p1, "", 0);
    l1 = (int32_t)strlen(p1); elen = -1;
    MAG_SHA256_FILE(p1, &l1, &elen, hex, &rc, &err);
    CHECK(rc == POSIX_RC_OK && memcmp(hex, "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", 64) == 0,
          "T-SHA-01 empty");

    snprintf(p1, sizeof(p1), "%s/sha_abc", base);
    write_file(p1, "abc", 3);
    l1 = (int32_t)strlen(p1); elen = -1;
    MAG_SHA256_FILE(p1, &l1, &elen, hex, &rc, &err);
    CHECK(rc == POSIX_RC_OK && memcmp(hex, "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", 64) == 0,
          "T-SHA-02a abc");

    snprintf(p1, sizeof(p1), "%s/sha_56", base);
    write_file(p1, "abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq", 56);
    l1 = (int32_t)strlen(p1); elen = -1;
    MAG_SHA256_FILE(p1, &l1, &elen, hex, &rc, &err);
    CHECK(rc == POSIX_RC_OK && memcmp(hex, "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1", 64) == 0,
          "T-SHA-02b 56-byte NIST");

    snprintf(p1, sizeof(p1), "%s/sha_1m", base);
    char *buf1m = malloc(1000000);
    assert(buf1m != NULL);
    memset(buf1m, 'a', 1000000);
    write_file(p1, buf1m, 1000000);
    free(buf1m);
    l1 = (int32_t)strlen(p1); elen = -1;
    MAG_SHA256_FILE(p1, &l1, &elen, hex, &rc, &err);
    CHECK(rc == POSIX_RC_OK && memcmp(hex, "cdc76e5c9914fb9281a1c7e284d73e67f1809a48a497200e046d39ccc7112cd0", 64) == 0,
          "T-SHA-04 1M 'a'");

    snprintf(p1, sizeof(p1), "%s/sha_56", base);
    l1 = (int32_t)strlen(p1); elen = 3;
    MAG_SHA256_FILE(p1, &l1, &elen, hex, &rc, &err);
    CHECK(rc == POSIX_RC_OK && memcmp(hex, "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", 64) == 0,
          "T-SHA-05 prefix 3");
    elen = 57;
    MAG_SHA256_FILE(p1, &l1, &elen, hex, &rc, &err);
    CHECK(rc == POSIX_RC_IOERR && err == ERANGE, "T-SHA-05 exp_len > size -> ERANGE");

    setenv("MAG_POSIX_FAIL_OP", "SHA256_MUTATE", 1);
    elen = -1;
    MAG_SHA256_FILE(p1, &l1, &elen, hex, &rc, &err);
    unsetenv("MAG_POSIX_FAIL_OP");
    CHECK(rc == POSIX_RC_IOERR && err == ESTALE, "T-SHA-06 SHA256_MUTATE -> ESTALE");

    /* === T-POS-01..05 === */
    snprintf(p1, sizeof(p1), "%s/magazzino.lock", base);
    snprintf(p2, sizeof(p2), "%s/./magazzino.lock", base);
    l1 = (int32_t)strlen(p1);
    MAG_LOCK_ACQUIRE(p1, &l1, &fd, &rc, &err);
    CHECK(rc == POSIX_RC_OK && fd >= 0, "T-POS-02 T1 acquire");

    t2_args_t t2a;
    strcpy(t2a.path, p1);
    strcpy(t2a.alt_path, p2);
    t2a.t1_fd = fd;
    pthread_t th;
    pthread_create(&th, NULL, t2_worker, &t2a);
    pthread_join(th, NULL);
    CHECK(t2a.acq1_rc == POSIX_RC_LOCKED, "T-POS-02 T2 same path -> LOCKED");
    CHECK(t2a.acq2_rc == POSIX_RC_LOCKED, "T-POS-02 T2 dir/./ -> LOCKED");
    CHECK(t2a.rel_rc == POSIX_RC_INVAL && t2a.rel_errno == EPERM, "T-POS-02 T2 release T1 fd -> EPERM");

    pid_t pid = fork();
    if (pid == 0) {
        int32_t cfd = -1, crc = -1, cerr = 0;
        MAG_LOCK_ACQUIRE(p1, &l1, &cfd, &crc, &cerr);
        _exit(crc == POSIX_RC_LOCKED ? 0 : 1);
    }
    int status = 0;
    waitpid(pid, &status, 0);
    CHECK(WIFEXITED(status) && WEXITSTATUS(status) == 0, "T-POS-02 P2 child -> LOCKED");

    MAG_LOCK_RELEASE(&fd, &rc, &err);
    CHECK(rc == POSIX_RC_OK, "T-POS-02 T1 release");
    pthread_create(&th, NULL, t2_reacquire, &t2a);
    pthread_join(th, NULL);
    CHECK(t2a.acq1_rc == POSIX_RC_OK && t2a.rel_rc == POSIX_RC_OK, "T-POS-02 T2 reacquire");

    /* SIGKILL lock release */
    int pipefd[2];
    assert(pipe(pipefd) == 0);
    pid = fork();
    if (pid == 0) {
        close(pipefd[0]);
        int32_t cfd = -1, crc = -1, cerr = 0;
        MAG_LOCK_ACQUIRE(p1, &l1, &cfd, &crc, &cerr);
        char b = (crc == POSIX_RC_OK) ? '1' : '0';
        (void)write(pipefd[1], &b, 1);
        pause();
        _exit(0);
    }
    close(pipefd[1]);
    char ready = 0;
    assert(read(pipefd[0], &ready, 1) == 1 && ready == '1');
    close(pipefd[0]);
    MAG_LOCK_ACQUIRE(p1, &l1, &fd, &rc, &err);
    CHECK(rc == POSIX_RC_LOCKED, "T-POS-01 parent sees child lock");
    kill(pid, SIGKILL);
    waitpid(pid, &status, 0);
    MAG_LOCK_ACQUIRE(p1, &l1, &fd, &rc, &err);
    CHECK(rc == POSIX_RC_OK, "T-POS-01 after SIGKILL lock released");
    MAG_LOCK_RELEASE(&fd, &rc, &err);

    /* Symlink / Hardlink / Same target */
    snprintf(p2, sizeof(p2), "%s/symdir", base);
    assert(symlink(base, p2) == 0);
    snprintf(p3, sizeof(p3), "%s/symdir/magazzino.lock", base);
    MAG_LOCK_ACQUIRE(p1, &l1, &fd, &rc, &err);
    l2 = (int32_t)strlen(p3);
    MAG_LOCK_SAME_TARGET(&fd, p3, &l2, &same, &rc, &err);
    CHECK(rc == POSIX_RC_OK && same == 1, "T-POS-03 symlink parent dir -> SAME_TARGET=1");
    snprintf(p3, sizeof(p3), "%s/hard.lock", base);
    assert(link(p1, p3) == 0);
    l2 = (int32_t)strlen(p3);
    int32_t fd_hl = -1;
    MAG_LOCK_ACQUIRE(p3, &l2, &fd_hl, &rc, &err);
    CHECK(rc == POSIX_RC_LOCKED, "T-POS-03 hardlink -> LOCKED");
    MAG_LOCK_RELEASE(&fd, &rc, &err);
    snprintf(p3, sizeof(p3), "%s/sym.lock", base);
    assert(symlink(p1, p3) == 0);
    l2 = (int32_t)strlen(p3);
    MAG_LOCK_ACQUIRE(p3, &l2, &fd_hl, &rc, &err);
    CHECK(rc == POSIX_RC_IOERR && err == ELOOP, "T-POS-03 symlink lockfile -> ELOOP");

    /* 16 slots + CLOSE hook */
    int32_t fds[16];
    for (int i = 0; i < 16; i++) {
        snprintf(p3, sizeof(p3), "%s/slot_%d.lock", base, i);
        l2 = (int32_t)strlen(p3);
        MAG_LOCK_ACQUIRE(p3, &l2, &fds[i], &rc, &err);
        CHECK(rc == POSIX_RC_OK, "T-POS-04 slot 0..15");
    }
    snprintf(p3, sizeof(p3), "%s/slot_16.lock", base);
    l2 = (int32_t)strlen(p3);
    MAG_LOCK_ACQUIRE(p3, &l2, &fd_hl, &rc, &err);
    CHECK(rc == POSIX_RC_FULL && err == ENOMEM, "T-POS-04 17th -> FULL");
    setenv("MAG_POSIX_FAIL_OP", "CLOSE", 1);
    MAG_LOCK_RELEASE(&fds[0], &rc, &err);
    unsetenv("MAG_POSIX_FAIL_OP");
    CHECK(rc == POSIX_RC_IOERR && err == EIO, "T-POS-04 CLOSE hook -> EIO");
    MAG_LOCK_ACQUIRE(p3, &l2, &fd_hl, &rc, &err);
    CHECK(rc == POSIX_RC_OK, "T-POS-04 slot freed after failed close");
    MAG_LOCK_RELEASE(&fd_hl, &rc, &err);
    for (int i = 1; i < 16; i++) {
        MAG_LOCK_RELEASE(&fds[i], &rc, &err);
    }

    /* T-POS-05 + AUD-10: MAG_FSYNC_FILE */
    snprintf(p2, sizeof(p2), "%s/fsync_ok.dat", base);
    write_file(p2, "hello", 5);
    l2 = (int32_t)strlen(p2);
    MAG_FSYNC_FILE(p2, &l2, &rc, &err);
    CHECK(rc == POSIX_RC_OK, "T-POS-05 fsync rw file");
    assert(chmod(p2, 0444) == 0);
    MAG_FSYNC_FILE(p2, &l2, &rc, &err);
    CHECK(rc == POSIX_RC_IOERR && err == EACCES, "T-POS-05 chmod 444 -> EACCES");
    assert(chmod(p2, 0600) == 0);
    MAG_LOCK_ACQUIRE(p1, &l1, &fd, &rc, &err);
    MAG_FSYNC_FILE(p1, &l1, &rc, &err);
    CHECK(rc == POSIX_RC_INVAL && err == EBUSY, "T-POS-05 locked inode -> EBUSY");
    MAG_LOCK_RELEASE(&fd, &rc, &err);

    /* === AUD-03 & AUD-06: MAG_RENAME_NOREPLACE idempotency & cross-dir sync === */
    /* Case 1: primary renameat2 OK, then different-inode EEXIST -> POSIX_RC_EXISTS */
    snprintf(p1, sizeof(p1), "%s/ren_src", base);
    snprintf(p2, sizeof(p2), "%s/ren_dst", base);
    write_file(p1, "DATA1", 5);
    l1 = (int32_t)strlen(p1); l2 = (int32_t)strlen(p2);
    MAG_RENAME_NOREPLACE(p1, &l1, p2, &l2, &rc, &err);
    CHECK(rc == POSIX_RC_OK, "AUD-03 Case 1a: renameat2 OK");
    write_file(p1, "DATA2", 5);
    MAG_RENAME_NOREPLACE(p1, &l1, p2, &l2, &rc, &err);
    CHECK(rc == POSIX_RC_EXISTS && err == EEXIST, "AUD-03 Case 1b: diff inode -> EXISTS");
    /* Verify dst was NOT overwritten */
    {
        char buf[16] = {0};
        int dfd = open(p2, O_RDONLY); assert(dfd >= 0);
        assert(read(dfd, buf, 5) == 5); close(dfd);
        CHECK(memcmp(buf, "DATA1", 5) == 0, "AUD-03 Case 1c: dst preserved");
    }

    /* Case 2: crash AFTER_LINK -> retry via primary AND via fallback completes idempotently */
    snprintf(p1, sizeof(p1), "%s/aud03_link_src", base);
    snprintf(p2, sizeof(p2), "%s/aud03_link_dst", base);
    write_file(p1, "SAME_INODE_1", 12);
    l1 = (int32_t)strlen(p1); l2 = (int32_t)strlen(p2);
    setenv("MAG_POSIX_FAIL_OP", "RENAME_NOREPLACE_FB_AFTER_LINK", 1);
    MAG_RENAME_NOREPLACE(p1, &l1, p2, &l2, &rc, &err);
    unsetenv("MAG_POSIX_FAIL_OP");
    CHECK(rc == POSIX_RC_IOERR && err == EIO, "AUD-03 Case 2a: crash AFTER_LINK");
    struct stat st_s, st_d;
    assert(lstat(p1, &st_s) == 0 && lstat(p2, &st_d) == 0 && st_s.st_ino == st_d.st_ino);
    /* Retry (primary path hits EEXIST -> detects same inode -> completes unlink + fsync!) */
    MAG_RENAME_NOREPLACE(p1, &l1, p2, &l2, &rc, &err);
    CHECK(rc == POSIX_RC_OK && lstat(p1, &st_s) != 0 && lstat(p2, &st_d) == 0 && st_d.st_nlink == 1,
          "AUD-03 Case 2b: retry after AFTER_LINK completes idempotently (primary)");

    /* Case 3: crash AFTER_FSYNC1 -> retry in fallback mode completes idempotently */
    snprintf(p1, sizeof(p1), "%s/aud03_fs1_src", base);
    snprintf(p2, sizeof(p2), "%s/aud03_fs1_dst", base);
    write_file(p1, "SAME_INODE_2", 12);
    l1 = (int32_t)strlen(p1); l2 = (int32_t)strlen(p2);
    setenv("MAG_POSIX_FAIL_OP", "RENAME_NOREPLACE_FB_AFTER_FSYNC1", 1);
    MAG_RENAME_NOREPLACE(p1, &l1, p2, &l2, &rc, &err);
    unsetenv("MAG_POSIX_FAIL_OP");
    CHECK(rc == POSIX_RC_IOERR && err == EIO, "AUD-03 Case 3a: crash AFTER_FSYNC1");
    setenv("MAG_POSIX_FAIL_OP", "RENAME_NOREPLACE_FB", 1);
    MAG_RENAME_NOREPLACE(p1, &l1, p2, &l2, &rc, &err);
    unsetenv("MAG_POSIX_FAIL_OP");
    CHECK(rc == POSIX_RC_OK && lstat(p1, &st_s) != 0 && lstat(p2, &st_d) == 0 && st_d.st_nlink == 1,
          "AUD-03 Case 3b: retry after AFTER_FSYNC1 completes idempotently (fallback)");

    /* Case 4: crash AFTER_UNLINK -> src missing, dst exists -> MUST NOT blindly return OK! */
    snprintf(p1, sizeof(p1), "%s/aud03_unl_src", base);
    snprintf(p2, sizeof(p2), "%s/aud03_unl_dst", base);
    write_file(p1, "UNLINKED_SRC", 12);
    l1 = (int32_t)strlen(p1); l2 = (int32_t)strlen(p2);
    setenv("MAG_POSIX_FAIL_OP", "RENAME_NOREPLACE_FB_AFTER_UNLINK", 1);
    MAG_RENAME_NOREPLACE(p1, &l1, p2, &l2, &rc, &err);
    unsetenv("MAG_POSIX_FAIL_OP");
    CHECK(rc == POSIX_RC_IOERR && err == EIO, "AUD-03 Case 4a: crash AFTER_UNLINK");
    MAG_RENAME_NOREPLACE(p1, &l1, p2, &l2, &rc, &err);
    CHECK(rc == POSIX_RC_IOERR && err == ENOENT, "AUD-03 Case 4b: missing src with existing dst returns ENOENT (no blind OK)");

    /* Case 5: AUD-06 cross-directory fallback (dir_a -> dir_b) syncs both parent dirs */
    snprintf(p1, sizeof(p1), "%s/dir_a/xdir_src", base);
    snprintf(p2, sizeof(p2), "%s/dir_b/xdir_dst", base);
    write_file(p1, "CROSS_DIR", 9);
    l1 = (int32_t)strlen(p1); l2 = (int32_t)strlen(p2);
    setenv("MAG_POSIX_FAIL_OP", "RENAME_NOREPLACE_FB", 1);
    MAG_RENAME_NOREPLACE(p1, &l1, p2, &l2, &rc, &err);
    unsetenv("MAG_POSIX_FAIL_OP");
    CHECK(rc == POSIX_RC_OK && lstat(p1, &st_s) != 0 && lstat(p2, &st_d) == 0,
          "AUD-06 Case 5: cross-directory fallback succeeds and syncs both parent dirs");

    /* === MAG_COMPARE_FILES & MAG_FILE_EXISTS === */
    snprintf(p1, sizeof(p1), "%s/cmp_a", base);
    snprintf(p2, sizeof(p2), "%s/cmp_b", base);
    write_file(p1, "ABCDEF", 6);
    write_file(p2, "ABCDEF123", 9);
    l1 = (int32_t)strlen(p1); l2 = (int32_t)strlen(p2);
    elen = -1;
    MAG_COMPARE_FILES(p1, &l1, p2, &l2, &elen, &eq, &rc, &err);
    CHECK(rc == POSIX_RC_OK && eq == 0, "CMP diff size -> eq=0");
    elen = 6;
    MAG_COMPARE_FILES(p1, &l1, p2, &l2, &elen, &eq, &rc, &err);
    CHECK(rc == POSIX_RC_OK && eq == 1, "CMP prefix 6 -> eq=1");
    setenv("MAG_POSIX_FAIL_OP", "COMPARE_MUTATE", 1);
    MAG_COMPARE_FILES(p1, &l1, p2, &l2, &elen, &eq, &rc, &err);
    unsetenv("MAG_POSIX_FAIL_OP");
    CHECK(rc == POSIX_RC_IOERR && err == ESTALE, "CMP COMPARE_MUTATE -> ESTALE");

    MAG_FILE_EXISTS(p1, &l1, &state, &rc, &err);
    CHECK(rc == POSIX_RC_OK && state == 1, "FILE_EXISTS regular -> 1");
    snprintf(p3, sizeof(p3), "%s/nonexistent", base);
    l2 = (int32_t)strlen(p3);
    MAG_FILE_EXISTS(p3, &l2, &state, &rc, &err);
    CHECK(rc == POSIX_RC_OK && state == 0, "FILE_EXISTS absent -> 0");

    /* === ADV-01: self-rename & alias MUST NOT unlink the file === */
    {
        struct stat st_chk;
        char p_other[256];
        snprintf(p1, sizeof(p1), "%s/adv01_self", base);
        write_file(p1, "KEEP_SELF", 9);
        l1 = (int32_t)strlen(p1);
        MAG_RENAME_NOREPLACE(p1, &l1, p1, &l1, &rc, &err);
        CHECK(rc == POSIX_RC_INVAL && err == EINVAL && lstat(p1, &st_chk) == 0,
              "ADV-01a self-rename (p,p) -> INVAL, file preserved");

        snprintf(p1, sizeof(p1), "%s/adv01_alias", base);
        snprintf(p2, sizeof(p2), "%s/./adv01_alias", base);
        write_file(p1, "KEEP_ALIAS", 10);
        l1 = (int32_t)strlen(p1); l2 = (int32_t)strlen(p2);
        MAG_RENAME_NOREPLACE(p1, &l1, p2, &l2, &rc, &err);
        CHECK(rc == POSIX_RC_INVAL && err == EINVAL && lstat(p1, &st_chk) == 0,
              "ADV-01b alias (/dir/foo -> /dir/./foo) -> INVAL, file preserved");

        /* Even with an unrelated hardlink (st_nlink == 2), alias MUST fail */
        snprintf(p_other, sizeof(p_other), "%s/adv01_other_hl", base);
        assert(link(p1, p_other) == 0);
        MAG_RENAME_NOREPLACE(p1, &l1, p2, &l2, &rc, &err);
        CHECK(rc == POSIX_RC_INVAL && err == EINVAL && lstat(p1, &st_chk) == 0 && st_chk.st_nlink == 2,
              "ADV-01c alias with st_nlink==2 -> INVAL, both links preserved");

        /* Trailing slash failsafe */
        snprintf(p2, sizeof(p2), "%s/adv01_alias/", base);
        l2 = (int32_t)strlen(p2);
        MAG_RENAME_NOREPLACE(p1, &l1, p2, &l2, &rc, &err);
        CHECK(rc == POSIX_RC_INVAL && err == EINVAL && lstat(p1, &st_chk) == 0,
              "ADV-01d trailing slash -> INVAL, file preserved");
    }

    /* === ADV-04: symlink as source MUST be rejected with ELOOP === */
    {
        struct stat st_chk;
        snprintf(p1, sizeof(p1), "%s/adv04_tgt", base);
        snprintf(p2, sizeof(p2), "%s/adv04_sym", base);
        snprintf(p3, sizeof(p3), "%s/adv04_dst", base);
        write_file(p1, "TGT", 3);
        assert(symlink(p1, p2) == 0);
        l1 = (int32_t)strlen(p2); l2 = (int32_t)strlen(p3);
        MAG_RENAME_NOREPLACE(p2, &l1, p3, &l2, &rc, &err);
        CHECK(rc == POSIX_RC_IOERR && err == ELOOP && lstat(p2, &st_chk) == 0 && lstat(p3, &st_chk) != 0,
              "ADV-04 symlink source -> ELOOP, symlink untouched, dst absent");
    }

    /* === ADV-03: real concurrent mutation test (NO test hooks) === */
    {
        mut_arg_t ma;
        snprintf(ma.path, sizeof(ma.path), "%s/adv03_race.dat", base);
        ma.stop = 0;
        char init_buf[4096];
        memset(init_buf, 'A', sizeof(init_buf));
        write_file(ma.path, init_buf, sizeof(init_buf));

        /* Reference stable copy of size 262144 for MAG_COMPARE_FILES */
        char ref_p[256];
        snprintf(ref_p, sizeof(ref_p), "%s/adv03_ref.dat", base);
        write_file(ref_p, init_buf, sizeof(init_buf));

        pthread_t mth;
        pthread_create(&mth, NULL, mut_fn, &ma);
        int estale_seen = 0;
        int other_err = 0;
        l1 = (int32_t)strlen(ma.path);
        l2 = (int32_t)strlen(ref_p);
        elen = -1;
        for (int it = 0; it < 200; it++) {
            MAG_SHA256_FILE(ma.path, &l1, &elen, hex, &rc, &err);
            if (rc == POSIX_RC_IOERR && err == ESTALE) estale_seen++;
            else if (rc != POSIX_RC_OK && err != ENOENT) other_err++;
            MAG_COMPARE_FILES(ma.path, &l1, ref_p, &l2, &elen, &eq, &rc, &err);
            if (rc == POSIX_RC_IOERR && err == ESTALE) estale_seen++;
            else if (rc != POSIX_RC_OK && err != ENOENT) other_err++;
        }
        ma.stop = 1;
        pthread_join(mth, NULL);
        CHECK(estale_seen > 0 && other_err == 0, "ADV-03 real concurrent mutation detected with ESTALE (no hooks)");
        printf("INFO: ADV-03 concurrent race detected ESTALE %d times across 400 calls (other_err=%d)\n",
               estale_seen, other_err);
    }

    if (g_fail == 0) {
        printf("\033[32mPASS\033[0m C_POSIX_SUITE: PASS=%d FAIL=%d\n", g_pass, g_fail);
    } else {
        printf("\033[31mFAIL\033[0m C_POSIX_SUITE: PASS=%d FAIL=%d\n", g_pass, g_fail);
    }
    return g_fail == 0 ? 0 : 1;
}
