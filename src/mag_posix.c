/*
 * mag_posix.c - Primitive POSIX per MAGJRN v0.2
 *
 * Responsabilita' esclusiva: primitive OS di basso livello (lock F_OFD_SETLK,
 * fsync file/directory, rename atomico con e senza sostituzione, unlink,
 * esistenza file, confronto byte-per-byte e SHA-256 con protezione da
 * mutazioni concorrenti).
 *
 * Nessuna logica applicativa di magazzino risiede in questo modulo.
 *
 * Requisiti: Linux kernel >= 3.15 (F_OFD_SETLK obbligatorio), POSIX threads.
 * Compilazione produzione: senza -DMAG_POSIX_TEST_HOOKS.
 * Compilazione test:       con   -DMAG_POSIX_TEST_HOOKS.
 */

#define _GNU_SOURCE

#include <errno.h>
#include <fcntl.h>
#include <limits.h>
#include <pthread.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <sys/types.h>
#include <unistd.h>

#ifndef F_OFD_SETLK
#error "MAGJRN richiede Linux F_OFD_SETLK (kernel >= 3.15): fallback F_SETLK non ammesso"
#endif

#ifndef RENAME_NOREPLACE
#define RENAME_NOREPLACE (1U << 0)
#endif

/* Codici di ritorno del contratto C/COBOL */
#define POSIX_RC_OK       0
#define POSIX_RC_IOERR    1
#define POSIX_RC_LOCKED   2
#define POSIX_RC_INVAL    3
#define POSIX_RC_FULL     4
#define POSIX_RC_NOTFOUND 5
#define POSIX_RC_EXISTS   6

#define MAG_MAX_LOCKS 16
#define MAG_PATH_MAX  256
#define MAG_IO_CHUNK  4096

typedef struct {
    int       in_use;
    int       fd;
    dev_t     dev;
    ino_t     ino;
    pthread_t owner;
} mag_lock_slot_t;

static pthread_mutex_t g_lock_mtx = PTHREAD_MUTEX_INITIALIZER;
static mag_lock_slot_t g_locks[MAG_MAX_LOCKS];

/* ------------------------------------------------------------
 * Hook di fault injection (compilati SOLO con -DMAG_POSIX_TEST_HOOKS)
 * ------------------------------------------------------------ */
#ifdef MAG_POSIX_TEST_HOOKS
static int test_hook_matches(const char *tag) {
    const char *env = getenv("MAG_POSIX_FAIL_OP");
    if (env == NULL || env[0] == '\0') {
        return 0;
    }
    return (strcmp(env, tag) == 0);
}
#endif

/* ------------------------------------------------------------
 * Utility interne
 * ------------------------------------------------------------ */
static int copy_cpath(const char *src, int32_t len, char *dst, size_t cap,
                      int allow_empty_dot) {
    int32_t i;
    if (src == NULL || dst == NULL || cap < 2) {
        return -1;
    }
    if (len == 0) {
        if (!allow_empty_dot) {
            return -1;
        }
        dst[0] = '.';
        dst[1] = '\0';
        return 0;
    }
    if (len < 0 || (size_t)len >= cap) {
        return -1;
    }
    for (i = 0; i < len; i++) {
        if (src[i] == '\0') {
            return -1;
        }
    }
    memcpy(dst, src, (size_t)len);
    dst[len] = '\0';
    return 0;
}

static int is_inode_locked_unlocked(dev_t dev, ino_t ino) {
    int i;
    for (i = 0; i < MAG_MAX_LOCKS; i++) {
        if (g_locks[i].in_use &&
            g_locks[i].dev == dev &&
            g_locks[i].ino == ino) {
            return 1;
        }
    }
    return 0;
}

static int is_inode_locked(dev_t dev, ino_t ino) {
    int res;
    pthread_mutex_lock(&g_lock_mtx);
    res = is_inode_locked_unlocked(dev, ino);
    pthread_mutex_unlock(&g_lock_mtx);
    return res;
}

static int fsync_fd_retry(int fd) {
    int rc;
    do {
        rc = fsync(fd);
    } while (rc == -1 && errno == EINTR);
    return rc;
}

static int close_fd_checked(int fd, int *saved_errno) {
    int rc = close(fd);
    if (rc != 0) {
        if (saved_errno != NULL) {
            *saved_errno = errno;
        }
        return -1;
    }
    return 0;
}

static void extract_parent_dir(const char *cpath, char *parent, size_t cap) {
    const char *slash = strrchr(cpath, '/');
    if (slash == NULL) {
        snprintf(parent, cap, ".");
    } else if (slash == cpath) {
        snprintf(parent, cap, "/");
    } else {
        size_t n = (size_t)(slash - cpath);
        if (n >= cap) {
            n = cap - 1;
        }
        memcpy(parent, cpath, n);
        parent[n] = '\0';
    }
}

static int verify_not_mutated(int fd, const char *cpath,
                              const struct stat *st_before,
                              int64_t total_read, int64_t expected_read) {
    struct stat st_after;
    struct stat st_path;

    if (total_read != expected_read) {
        return -1;
    }
    if (fstat(fd, &st_after) != 0) {
        return -1;
    }
    if (lstat(cpath, &st_path) != 0) {
        return -1;
    }
    if (st_after.st_size != st_before->st_size ||
        st_after.st_mtim.tv_sec != st_before->st_mtim.tv_sec ||
        st_after.st_mtim.tv_nsec != st_before->st_mtim.tv_nsec ||
        st_after.st_ctim.tv_sec != st_before->st_ctim.tv_sec ||
        st_after.st_ctim.tv_nsec != st_before->st_ctim.tv_nsec ||
        st_path.st_dev != st_before->st_dev ||
        st_path.st_ino != st_before->st_ino) {
        return -1;
    }
    return 0;
}

/* ------------------------------------------------------------
 * SHA-256 (FIPS 180-4) interno, nessuna dipendenza esterna
 * ------------------------------------------------------------ */
typedef struct {
    uint32_t state[8];
    uint64_t bitlen;
    uint8_t  data[64];
    size_t   datalen;
} mag_sha256_ctx_t;

static const uint32_t K256[64] = {
    0x428a2f98U, 0x71374491U, 0xb5c0fbcfU, 0xe9b5dba5U,
    0x3956c25bU, 0x59f111f1U, 0x923f82a4U, 0xab1c5ed5U,
    0xd807aa98U, 0x12835b01U, 0x243185beU, 0x550c7dc3U,
    0x72be5d74U, 0x80deb1feU, 0x9bdc06a7U, 0xc19bf174U,
    0xe49b69c1U, 0xefbe4786U, 0x0fc19dc6U, 0x240ca1ccU,
    0x2de92c6fU, 0x4a7484aaU, 0x5cb0a9dcU, 0x76f988daU,
    0x983e5152U, 0xa831c66dU, 0xb00327c8U, 0xbf597fc7U,
    0xc6e00bf3U, 0xd5a79147U, 0x06ca6351U, 0x14292967U,
    0x27b70a85U, 0x2e1b2138U, 0x4d2c6dfcU, 0x53380d13U,
    0x650a7354U, 0x766a0abbU, 0x81c2c92eU, 0x92722c85U,
    0xa2bfe8a1U, 0xa81a664bU, 0xc24b8b70U, 0xc76c51a3U,
    0xd192e819U, 0xd6990624U, 0xf40e3585U, 0x106aa070U,
    0x19a4c116U, 0x1e376c08U, 0x2748774cU, 0x34b0bcb5U,
    0x391c0cb3U, 0x4ed8aa4aU, 0x5b9cca4fU, 0x682e6ff3U,
    0x748f82eeU, 0x78a5636fU, 0x84c87814U, 0x8cc70208U,
    0x90befffaU, 0xa4506cebU, 0xbef9a3f7U, 0xc67178f2U
};

static inline uint32_t rotr32(uint32_t x, uint32_t n) {
    return (x >> n) | (x << (32U - n));
}

static void sha256_transform(mag_sha256_ctx_t *ctx, const uint8_t block[64]) {
    uint32_t w[64];
    uint32_t a, b, c, d, e, f, g, h;
    int i;

    for (i = 0; i < 16; i++) {
        w[i] = ((uint32_t)block[i * 4] << 24) |
               ((uint32_t)block[i * 4 + 1] << 16) |
               ((uint32_t)block[i * 4 + 2] << 8) |
               ((uint32_t)block[i * 4 + 3]);
    }
    for (i = 16; i < 64; i++) {
        uint32_t s0 = rotr32(w[i - 15], 7) ^ rotr32(w[i - 15], 18) ^ (w[i - 15] >> 3);
        uint32_t s1 = rotr32(w[i - 2], 17) ^ rotr32(w[i - 2], 19) ^ (w[i - 2] >> 10);
        w[i] = w[i - 16] + s0 + w[i - 7] + s1;
    }

    a = ctx->state[0];
    b = ctx->state[1];
    c = ctx->state[2];
    d = ctx->state[3];
    e = ctx->state[4];
    f = ctx->state[5];
    g = ctx->state[6];
    h = ctx->state[7];

    for (i = 0; i < 64; i++) {
        uint32_t S1 = rotr32(e, 6) ^ rotr32(e, 11) ^ rotr32(e, 25);
        uint32_t ch = (e & f) ^ ((~e) & g);
        uint32_t temp1 = h + S1 + ch + K256[i] + w[i];
        uint32_t S0 = rotr32(a, 2) ^ rotr32(a, 13) ^ rotr32(a, 22);
        uint32_t maj = (a & b) ^ (a & c) ^ (b & c);
        uint32_t temp2 = S0 + maj;

        h = g;
        g = f;
        f = e;
        e = d + temp1;
        d = c;
        c = b;
        b = a;
        a = temp1 + temp2;
    }

    ctx->state[0] += a;
    ctx->state[1] += b;
    ctx->state[2] += c;
    ctx->state[3] += d;
    ctx->state[4] += e;
    ctx->state[5] += f;
    ctx->state[6] += g;
    ctx->state[7] += h;
}

static void sha256_init(mag_sha256_ctx_t *ctx) {
    ctx->datalen = 0;
    ctx->bitlen = 0;
    ctx->state[0] = 0x6a09e667U;
    ctx->state[1] = 0xbb67ae85U;
    ctx->state[2] = 0x3c6ef372U;
    ctx->state[3] = 0xa54ff53aU;
    ctx->state[4] = 0x510e527fU;
    ctx->state[5] = 0x9b05688cU;
    ctx->state[6] = 0x1f83d9abU;
    ctx->state[7] = 0x5be0cd19U;
}

static void sha256_update(mag_sha256_ctx_t *ctx, const uint8_t *buf, size_t len) {
    size_t i;
    for (i = 0; i < len; i++) {
        ctx->data[ctx->datalen++] = buf[i];
        if (ctx->datalen == 64) {
            sha256_transform(ctx, ctx->data);
            ctx->bitlen += 512;
            ctx->datalen = 0;
        }
    }
}

static void sha256_final_hex(mag_sha256_ctx_t *ctx, char out_hex[64]) {
    static const char hex[] = "0123456789abcdef";
    size_t i = ctx->datalen;
    uint8_t digest[32];

    if (ctx->datalen < 56) {
        ctx->data[i++] = 0x80;
        while (i < 56) {
            ctx->data[i++] = 0x00;
        }
    } else {
        ctx->data[i++] = 0x80;
        while (i < 64) {
            ctx->data[i++] = 0x00;
        }
        sha256_transform(ctx, ctx->data);
        memset(ctx->data, 0, 56);
    }

    ctx->bitlen += (uint64_t)ctx->datalen * 8U;
    ctx->data[63] = (uint8_t)(ctx->bitlen);
    ctx->data[62] = (uint8_t)(ctx->bitlen >> 8);
    ctx->data[61] = (uint8_t)(ctx->bitlen >> 16);
    ctx->data[60] = (uint8_t)(ctx->bitlen >> 24);
    ctx->data[59] = (uint8_t)(ctx->bitlen >> 32);
    ctx->data[58] = (uint8_t)(ctx->bitlen >> 40);
    ctx->data[57] = (uint8_t)(ctx->bitlen >> 48);
    ctx->data[56] = (uint8_t)(ctx->bitlen >> 56);
    sha256_transform(ctx, ctx->data);

    for (i = 0; i < 8; i++) {
        digest[i * 4]     = (uint8_t)((ctx->state[i] >> 24) & 0xFFU);
        digest[i * 4 + 1] = (uint8_t)((ctx->state[i] >> 16) & 0xFFU);
        digest[i * 4 + 2] = (uint8_t)((ctx->state[i] >> 8)  & 0xFFU);
        digest[i * 4 + 3] = (uint8_t)(ctx->state[i] & 0xFFU);
    }
    for (i = 0; i < 32; i++) {
        out_hex[i * 2]     = hex[(digest[i] >> 4) & 0x0FU];
        out_hex[i * 2 + 1] = hex[digest[i] & 0x0FU];
    }
}

/* ------------------------------------------------------------
 * 1. MAG_LOCK_ACQUIRE (F_OFD_SETLK obbligatorio)
 * ------------------------------------------------------------ */
void MAG_LOCK_ACQUIRE(const char *path, const int32_t *path_len,
                      int32_t *out_fd, int32_t *out_rc, int32_t *out_errno) {
    char cpath[MAG_PATH_MAX];
    struct stat st, fst, st2;
    struct flock fl;
    int fd = -1;
    int slot = -1;
    int i;

    *out_fd = -1;
    *out_rc = POSIX_RC_INVAL;
    *out_errno = EINVAL;

    if (path_len == NULL || copy_cpath(path, *path_len, cpath, sizeof(cpath), 0) != 0) {
        return;
    }

    pthread_mutex_lock(&g_lock_mtx);

    if (lstat(cpath, &st) == 0) {
        if (S_ISLNK(st.st_mode)) {
            pthread_mutex_unlock(&g_lock_mtx);
            *out_rc = POSIX_RC_IOERR;
            *out_errno = ELOOP;
            return;
        }
        if (!S_ISREG(st.st_mode)) {
            pthread_mutex_unlock(&g_lock_mtx);
            *out_rc = POSIX_RC_IOERR;
            *out_errno = EINVAL;
            return;
        }
        if (is_inode_locked_unlocked(st.st_dev, st.st_ino)) {
            pthread_mutex_unlock(&g_lock_mtx);
            *out_rc = POSIX_RC_LOCKED;
            *out_errno = EAGAIN;
            return;
        }
    } else if (errno != ENOENT) {
        int err = errno;
        pthread_mutex_unlock(&g_lock_mtx);
        *out_rc = POSIX_RC_IOERR;
        *out_errno = err;
        return;
    }

    for (i = 0; i < MAG_MAX_LOCKS; i++) {
        if (!g_locks[i].in_use) {
            slot = i;
            break;
        }
    }
    if (slot < 0) {
        pthread_mutex_unlock(&g_lock_mtx);
        *out_rc = POSIX_RC_FULL;
        *out_errno = ENOMEM;
        return;
    }

    fd = open(cpath, O_CREAT | O_RDWR | O_CLOEXEC | O_NOFOLLOW, 0600);
    if (fd < 0) {
        int err = errno;
        pthread_mutex_unlock(&g_lock_mtx);
        *out_rc = POSIX_RC_IOERR;
        *out_errno = err;
        return;
    }

    if (fstat(fd, &fst) != 0) {
        int err = errno;
        close(fd);
        pthread_mutex_unlock(&g_lock_mtx);
        *out_rc = POSIX_RC_IOERR;
        *out_errno = err;
        return;
    }
    if (!S_ISREG(fst.st_mode)) {
        close(fd);
        pthread_mutex_unlock(&g_lock_mtx);
        *out_rc = POSIX_RC_IOERR;
        *out_errno = EINVAL;
        return;
    }
    /* Con F_OFD_SETLK chiudere fd non intacca altri descrittori dello stesso inode */
    if (is_inode_locked_unlocked(fst.st_dev, fst.st_ino)) {
        close(fd);
        pthread_mutex_unlock(&g_lock_mtx);
        *out_rc = POSIX_RC_LOCKED;
        *out_errno = EAGAIN;
        return;
    }

    memset(&fl, 0, sizeof(fl));
    fl.l_type   = F_WRLCK;
    fl.l_whence = SEEK_SET;
    fl.l_start  = 0;
    fl.l_len    = 0;
    fl.l_pid    = 0; /* obbligatorio per F_OFD_SETLK */

    if (fcntl(fd, F_OFD_SETLK, &fl) != 0) {
        int err = errno;
        close(fd);
        pthread_mutex_unlock(&g_lock_mtx);
        if (err == EACCES || err == EAGAIN) {
            *out_rc = POSIX_RC_LOCKED;
            *out_errno = err;
        } else if (err == EINVAL || err == ENOSYS) {
            *out_rc = POSIX_RC_IOERR;
            *out_errno = ENOTSUP;
        } else {
            *out_rc = POSIX_RC_IOERR;
            *out_errno = err;
        }
        return;
    }

    /* Verifica anti-unlink/rename concorrente durante l'acquisizione */
    if (lstat(cpath, &st2) != 0 || S_ISLNK(st2.st_mode) ||
        st2.st_dev != fst.st_dev || st2.st_ino != fst.st_ino) {
        close(fd);
        pthread_mutex_unlock(&g_lock_mtx);
        *out_rc = POSIX_RC_IOERR;
        *out_errno = ESTALE;
        return;
    }

    g_locks[slot].in_use = 1;
    g_locks[slot].fd     = fd;
    g_locks[slot].dev    = fst.st_dev;
    g_locks[slot].ino    = fst.st_ino;
    g_locks[slot].owner  = pthread_self();

    pthread_mutex_unlock(&g_lock_mtx);

    *out_fd = (int32_t)fd;
    *out_rc = POSIX_RC_OK;
    *out_errno = 0;
}

/* ------------------------------------------------------------
 * 2. MAG_LOCK_RELEASE
 * ------------------------------------------------------------ */
void MAG_LOCK_RELEASE(const int32_t *in_fd, int32_t *out_rc, int32_t *out_errno) {
    int i;
    int slot = -1;
    int fd;
    int close_err = 0;

    *out_rc = POSIX_RC_INVAL;
    *out_errno = EINVAL;

    if (in_fd == NULL || *in_fd < 0) {
        return;
    }
    fd = (int)(*in_fd);

    pthread_mutex_lock(&g_lock_mtx);

    for (i = 0; i < MAG_MAX_LOCKS; i++) {
        if (g_locks[i].in_use && g_locks[i].fd == fd) {
            slot = i;
            break;
        }
    }
    if (slot < 0) {
        pthread_mutex_unlock(&g_lock_mtx);
        *out_rc = POSIX_RC_INVAL;
        *out_errno = EBADF;
        return;
    }
    if (!pthread_equal(g_locks[slot].owner, pthread_self())) {
        pthread_mutex_unlock(&g_lock_mtx);
        *out_rc = POSIX_RC_INVAL;
        *out_errno = EPERM;
        return;
    }

    /* Libera sempre lo slot prima del ritorno per evitare slot zombie */
    g_locks[slot].in_use = 0;
    g_locks[slot].fd     = -1;
    g_locks[slot].dev    = 0;
    g_locks[slot].ino    = 0;

    pthread_mutex_unlock(&g_lock_mtx);

#ifdef MAG_POSIX_TEST_HOOKS
    if (test_hook_matches("CLOSE")) {
        (void)close(fd);
        *out_rc = POSIX_RC_IOERR;
        *out_errno = EIO;
        return;
    }
#endif

    if (close_fd_checked(fd, &close_err) != 0) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = close_err;
        return;
    }

    *out_rc = POSIX_RC_OK;
    *out_errno = 0;
}

/* ------------------------------------------------------------
 * 3. MAG_LOCK_SAME_TARGET
 * ------------------------------------------------------------ */
void MAG_LOCK_SAME_TARGET(const int32_t *in_fd, const char *path,
                          const int32_t *path_len, int32_t *out_same,
                          int32_t *out_rc, int32_t *out_errno) {
    char cpath[MAG_PATH_MAX];
    struct stat st;
    int i, slot = -1;
    dev_t dev;
    ino_t ino;

    *out_same = 0;
    *out_rc = POSIX_RC_INVAL;
    *out_errno = EINVAL;

    if (in_fd == NULL || *in_fd < 0 || path_len == NULL ||
        copy_cpath(path, *path_len, cpath, sizeof(cpath), 0) != 0) {
        return;
    }

    pthread_mutex_lock(&g_lock_mtx);
    for (i = 0; i < MAG_MAX_LOCKS; i++) {
        if (g_locks[i].in_use && g_locks[i].fd == (int)(*in_fd)) {
            slot = i;
            break;
        }
    }
    if (slot < 0) {
        pthread_mutex_unlock(&g_lock_mtx);
        *out_rc = POSIX_RC_INVAL;
        *out_errno = EBADF;
        return;
    }
    if (!pthread_equal(g_locks[slot].owner, pthread_self())) {
        pthread_mutex_unlock(&g_lock_mtx);
        *out_rc = POSIX_RC_INVAL;
        *out_errno = EPERM;
        return;
    }
    dev = g_locks[slot].dev;
    ino = g_locks[slot].ino;
    pthread_mutex_unlock(&g_lock_mtx);

    if (lstat(cpath, &st) != 0) {
        if (errno == ENOENT) {
            *out_same = 0;
            *out_rc = POSIX_RC_OK;
            *out_errno = 0;
            return;
        }
        *out_rc = POSIX_RC_IOERR;
        *out_errno = errno;
        return;
    }
    if (S_ISLNK(st.st_mode)) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = ELOOP;
        return;
    }
    *out_same = (st.st_dev == dev && st.st_ino == ino) ? 1 : 0;
    *out_rc = POSIX_RC_OK;
    *out_errno = 0;
}

/* ------------------------------------------------------------
 * 4. MAG_FSYNC_FILE (O_RDWR | O_CLOEXEC | O_NOFOLLOW)
 * ------------------------------------------------------------ */
void MAG_FSYNC_FILE(const char *path, const int32_t *path_len,
                    int32_t *out_rc, int32_t *out_errno) {
    char cpath[MAG_PATH_MAX];
    struct stat st, fst;
    int fd;
    int close_err = 0;

    *out_rc = POSIX_RC_INVAL;
    *out_errno = EINVAL;

    if (path_len == NULL || copy_cpath(path, *path_len, cpath, sizeof(cpath), 0) != 0) {
        return;
    }

#ifdef MAG_POSIX_TEST_HOOKS
    if (test_hook_matches("FSYNC_FILE")) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = EIO;
        return;
    }
#endif

    if (lstat(cpath, &st) != 0) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = errno;
        return;
    }
    if (S_ISLNK(st.st_mode)) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = ELOOP;
        return;
    }
    if (!S_ISREG(st.st_mode)) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = EINVAL;
        return;
    }
    if (is_inode_locked(st.st_dev, st.st_ino)) {
        *out_rc = POSIX_RC_INVAL;
        *out_errno = EBUSY;
        return;
    }

    fd = open(cpath, O_RDWR | O_CLOEXEC | O_NOFOLLOW);
    if (fd < 0) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = errno;
        return;
    }
    if (fstat(fd, &fst) != 0) {
        int err = errno;
        close(fd);
        *out_rc = POSIX_RC_IOERR;
        *out_errno = err;
        return;
    }
    if (!S_ISREG(fst.st_mode)) {
        close(fd);
        *out_rc = POSIX_RC_IOERR;
        *out_errno = EINVAL;
        return;
    }
    if (fst.st_dev != st.st_dev || fst.st_ino != st.st_ino) {
        close(fd);
        *out_rc = POSIX_RC_IOERR;
        *out_errno = ESTALE;
        return;
    }
    if (is_inode_locked(fst.st_dev, fst.st_ino)) {
        close(fd);
        *out_rc = POSIX_RC_INVAL;
        *out_errno = EBUSY;
        return;
    }

    if (fsync_fd_retry(fd) != 0) {
        int err = errno;
        (void)close(fd);
        *out_rc = POSIX_RC_IOERR;
        *out_errno = err;
        return;
    }

    {
        struct stat st_after;
        if (lstat(cpath, &st_after) != 0 || S_ISLNK(st_after.st_mode) ||
            st_after.st_dev != fst.st_dev || st_after.st_ino != fst.st_ino) {
            (void)close(fd);
            *out_rc = POSIX_RC_IOERR;
            *out_errno = ESTALE;
            return;
        }
    }

#ifdef MAG_POSIX_TEST_HOOKS
    if (test_hook_matches("CLOSE")) {
        (void)close(fd);
        *out_rc = POSIX_RC_IOERR;
        *out_errno = EIO;
        return;
    }
#endif

    if (close_fd_checked(fd, &close_err) != 0) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = close_err;
        return;
    }

    *out_rc = POSIX_RC_OK;
    *out_errno = 0;
}

/* ------------------------------------------------------------
 * 5. MAG_FSYNC_DIR
 * ------------------------------------------------------------ */
void MAG_FSYNC_DIR(const char *dir, const int32_t *dir_len,
                   int32_t *out_rc, int32_t *out_errno) {
    char cdir[MAG_PATH_MAX];
    int fd;
    int close_err = 0;

    *out_rc = POSIX_RC_INVAL;
    *out_errno = EINVAL;

    if (dir_len == NULL || copy_cpath(dir, *dir_len, cdir, sizeof(cdir), 1) != 0) {
        return;
    }

#ifdef MAG_POSIX_TEST_HOOKS
    if (test_hook_matches("FSYNC_DIR")) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = EIO;
        return;
    }
#endif

    fd = open(cdir, O_RDONLY | O_DIRECTORY | O_CLOEXEC);
    if (fd < 0) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = errno;
        return;
    }

    if (fsync_fd_retry(fd) != 0) {
        int err = errno;
        (void)close(fd);
        *out_rc = POSIX_RC_IOERR;
        *out_errno = err;
        return;
    }

    if (close_fd_checked(fd, &close_err) != 0) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = close_err;
        return;
    }

    *out_rc = POSIX_RC_OK;
    *out_errno = 0;
}

/* ------------------------------------------------------------
 * 6. MAG_RENAME_REPLACE
 * ------------------------------------------------------------ */
void MAG_RENAME_REPLACE(const char *src, const int32_t *slen,
                        const char *dst, const int32_t *dlen,
                        int32_t *out_rc, int32_t *out_errno) {
    char csrc[MAG_PATH_MAX];
    char cdst[MAG_PATH_MAX];
    struct stat st;

    *out_rc = POSIX_RC_INVAL;
    *out_errno = EINVAL;

    if (slen == NULL || dlen == NULL ||
        copy_cpath(src, *slen, csrc, sizeof(csrc), 0) != 0 ||
        copy_cpath(dst, *dlen, cdst, sizeof(cdst), 0) != 0) {
        return;
    }

#ifdef MAG_POSIX_TEST_HOOKS
    if (test_hook_matches("RENAME_REPLACE")) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = EIO;
        return;
    }
#endif

    if (lstat(csrc, &st) == 0 && is_inode_locked(st.st_dev, st.st_ino)) {
        *out_rc = POSIX_RC_INVAL;
        *out_errno = EBUSY;
        return;
    }
    if (lstat(cdst, &st) == 0 && is_inode_locked(st.st_dev, st.st_ino)) {
        *out_rc = POSIX_RC_INVAL;
        *out_errno = EBUSY;
        return;
    }

    if (rename(csrc, cdst) != 0) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = errno;
        return;
    }

    *out_rc = POSIX_RC_OK;
    *out_errno = 0;
}

/* ------------------------------------------------------------
 * 7. MAG_RENAME_NOREPLACE
 *    Primaria: renameat2(..., RENAME_NOREPLACE)
 *    Fallback: link(src, dst) -> fsync(dst_dir) -> unlink(src) -> fsync(src_dir)
 *    Idempotenza (AUD-03 / ADV-01): se csrc e cdst sono DUE voci di directory
 *    distinte (is_same_dirent == 0), entrambi file regolari, stesso
 *    (st_dev, st_ino) e st_nlink >= 2 (es. crash post-link), completa
 *    fsync(dst_dir) -> unlink(csrc) -> fsync(src_dir). Se stessa voce di
 *    directory (es. foo/foo o foo/./foo) rifiuta con POSIX_RC_INVAL (EINVAL)
 *    senza mai rimuovere il file. Se inode diversi, restituisce POSIX_RC_EXISTS.
 *    ADV-04: rifiuta sorgente symlink (ELOOP) o non regolare (EINVAL).
 * ------------------------------------------------------------ */
static int split_parent_base(const char *cpath, char *parent, size_t pcap,
                             char *base, size_t bcap) {
    size_t len = strlen(cpath);
    const char *slash;
    if (len == 0) {
        return -1;
    }
    /* Rifiuta slash finale, "." o ".." come destinazione/sorgente di rename file */
    if (cpath[len - 1] == '/') {
        return -1;
    }
    slash = strrchr(cpath, '/');
    if (slash == NULL) {
        if (pcap < 2 || len >= bcap) {
            return -1;
        }
        parent[0] = '.';
        parent[1] = '\0';
        memcpy(base, cpath, len + 1);
    } else {
        size_t plen = (slash == cpath) ? 1 : (size_t)(slash - cpath);
        const char *b = slash + 1;
        size_t blen = strlen(b);
        if (plen >= pcap || blen == 0 || blen >= bcap) {
            return -1;
        }
        memcpy(parent, cpath, plen);
        parent[plen] = '\0';
        memcpy(base, b, blen + 1);
    }
    if (strcmp(base, ".") == 0 || strcmp(base, "..") == 0) {
        return -1;
    }
    return 0;
}

static int is_same_dirent(const char *csrc, const char *cdst) {
    char ps[MAG_PATH_MAX], pd[MAG_PATH_MAX];
    char bs[MAG_PATH_MAX], bd[MAG_PATH_MAX];
    struct stat st_ps, st_pd;

    if (strcmp(csrc, cdst) == 0) {
        return 1;
    }
    if (split_parent_base(csrc, ps, sizeof(ps), bs, sizeof(bs)) != 0 ||
        split_parent_base(cdst, pd, sizeof(pd), bd, sizeof(bd)) != 0) {
        return 1; /* failsafe: non rischiare mai un unlink ambiguo */
    }
    if (strcmp(bs, bd) != 0) {
        return 0;
    }
    if (stat(ps, &st_ps) != 0 || stat(pd, &st_pd) != 0) {
        return 0;
    }
    return (st_ps.st_dev == st_pd.st_dev && st_ps.st_ino == st_pd.st_ino) ? 1 : 0;
}

static int same_distinct_hardlink(const char *csrc, const char *cdst) {
    struct stat st_s, st_d;
    if (is_same_dirent(csrc, cdst)) {
        return 0;
    }
    if (lstat(csrc, &st_s) != 0 || lstat(cdst, &st_d) != 0) {
        return 0;
    }
    if (!S_ISREG(st_s.st_mode) || !S_ISREG(st_d.st_mode)) {
        return 0;
    }
    if (st_s.st_nlink < 2 || st_d.st_nlink < 2) {
        return 0;
    }
    return (st_s.st_dev == st_d.st_dev && st_s.st_ino == st_d.st_ino) ? 1 : 0;
}

void MAG_RENAME_NOREPLACE(const char *src, const int32_t *slen,
                          const char *dst, const int32_t *dlen,
                          int32_t *out_rc, int32_t *out_errno) {
    char csrc[MAG_PATH_MAX];
    char cdst[MAG_PATH_MAX];
    char dst_parent[MAG_PATH_MAX];
    char src_parent[MAG_PATH_MAX];
    struct stat st;
    long rrc;
    int dst_dir_fd = -1;
    int src_dir_fd = -1;
    int same_parent = 1;
    int close_err = 0;
    int force_fallback = 0;
    int already_linked = 0;

    *out_rc = POSIX_RC_INVAL;
    *out_errno = EINVAL;

    if (slen == NULL || dlen == NULL ||
        copy_cpath(src, *slen, csrc, sizeof(csrc), 0) != 0 ||
        copy_cpath(dst, *dlen, cdst, sizeof(cdst), 0) != 0) {
        return;
    }

#ifdef MAG_POSIX_TEST_HOOKS
    if (test_hook_matches("RENAME_NOREPLACE")) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = EIO;
        return;
    }
    if (test_hook_matches("RENAME_NOREPLACE_EEXIST")) {
        *out_rc = POSIX_RC_EXISTS;
        *out_errno = EEXIST;
        return;
    }
    if (test_hook_matches("RENAME_NOREPLACE_FB") ||
        test_hook_matches("RENAME_NOREPLACE_FB_AFTER_LINK") ||
        test_hook_matches("RENAME_NOREPLACE_FB_AFTER_FSYNC1") ||
        test_hook_matches("RENAME_NOREPLACE_FB_AFTER_UNLINK")) {
        force_fallback = 1;
    }
#endif

    /* ADV-01: rifiuta self-rename / alias sulla stessa voce di directory */
    if (is_same_dirent(csrc, cdst)) {
        *out_rc = POSIX_RC_INVAL;
        *out_errno = EINVAL;
        return;
    }

    /* ADV-04: la sorgente deve esistere ed essere un file regolare (no symlink) */
    if (lstat(csrc, &st) != 0) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = errno;
        return;
    }
    if (S_ISLNK(st.st_mode)) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = ELOOP;
        return;
    }
    if (!S_ISREG(st.st_mode)) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = EINVAL;
        return;
    }
    if (is_inode_locked(st.st_dev, st.st_ino)) {
        *out_rc = POSIX_RC_INVAL;
        *out_errno = EBUSY;
        return;
    }
    if (lstat(cdst, &st) == 0 && is_inode_locked(st.st_dev, st.st_ino)) {
        *out_rc = POSIX_RC_INVAL;
        *out_errno = EBUSY;
        return;
    }

    if (!force_fallback) {
#ifdef SYS_renameat2
        rrc = syscall(SYS_renameat2, AT_FDCWD, csrc, AT_FDCWD, cdst,
                      (unsigned int)RENAME_NOREPLACE);
        if (rrc == 0) {
            *out_rc = POSIX_RC_OK;
            *out_errno = 0;
            return;
        }
        if (errno == EEXIST) {
            if (same_distinct_hardlink(csrc, cdst)) {
                /* Ripresa idempotente di un link() interrotto prima di unlink() */
                already_linked = 1;
            } else {
                *out_rc = POSIX_RC_EXISTS;
                *out_errno = EEXIST;
                return;
            }
        } else if (errno != ENOSYS && errno != EINVAL && errno != EOPNOTSUPP) {
            *out_rc = POSIX_RC_IOERR;
            *out_errno = errno;
            return;
        }
#endif
    }

    /* Fallback atomico senza sovrascrittura con fsync delle directory coinvolte */
    extract_parent_dir(cdst, dst_parent, sizeof(dst_parent));
    extract_parent_dir(csrc, src_parent, sizeof(src_parent));
    same_parent = (strcmp(dst_parent, src_parent) == 0);

    dst_dir_fd = open(dst_parent, O_RDONLY | O_DIRECTORY | O_CLOEXEC);
    if (dst_dir_fd < 0) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = errno;
        return;
    }
    if (!same_parent) {
        src_dir_fd = open(src_parent, O_RDONLY | O_DIRECTORY | O_CLOEXEC);
        if (src_dir_fd < 0) {
            int err = errno;
            (void)close(dst_dir_fd);
            *out_rc = POSIX_RC_IOERR;
            *out_errno = err;
            return;
        }
    }

    if (!already_linked) {
        if (link(csrc, cdst) != 0) {
            int err = errno;
            if (err == EEXIST && same_distinct_hardlink(csrc, cdst)) {
                already_linked = 1;
            } else {
                (void)close(dst_dir_fd);
                if (!same_parent) {
                    (void)close(src_dir_fd);
                }
                if (err == EEXIST) {
                    *out_rc = POSIX_RC_EXISTS;
                    *out_errno = EEXIST;
                } else {
                    *out_rc = POSIX_RC_IOERR;
                    *out_errno = err;
                }
                return;
            }
        }
    }

#ifdef MAG_POSIX_TEST_HOOKS
    if (test_hook_matches("RENAME_NOREPLACE_FB_AFTER_LINK")) {
        (void)close(dst_dir_fd);
        if (!same_parent) {
            (void)close(src_dir_fd);
        }
        *out_rc = POSIX_RC_IOERR;
        *out_errno = EIO;
        return;
    }
#endif

    /* Primo fsync: rende durevole dst prima di rimuovere src */
    if (fsync_fd_retry(dst_dir_fd) != 0) {
        int err = errno;
        (void)close(dst_dir_fd);
        if (!same_parent) {
            (void)close(src_dir_fd);
        }
        *out_rc = POSIX_RC_IOERR;
        *out_errno = err;
        return;
    }

#ifdef MAG_POSIX_TEST_HOOKS
    if (test_hook_matches("RENAME_NOREPLACE_FB_AFTER_FSYNC1")) {
        (void)close(dst_dir_fd);
        if (!same_parent) {
            (void)close(src_dir_fd);
        }
        *out_rc = POSIX_RC_IOERR;
        *out_errno = EIO;
        return;
    }
#endif

    if (unlink(csrc) != 0) {
        int err = errno;
        (void)close(dst_dir_fd);
        if (!same_parent) {
            (void)close(src_dir_fd);
        }
        *out_rc = POSIX_RC_IOERR;
        *out_errno = err;
        return;
    }

#ifdef MAG_POSIX_TEST_HOOKS
    if (test_hook_matches("RENAME_NOREPLACE_FB_AFTER_UNLINK")) {
        (void)close(dst_dir_fd);
        if (!same_parent) {
            (void)close(src_dir_fd);
        }
        *out_rc = POSIX_RC_IOERR;
        *out_errno = EIO;
        return;
    }
#endif

    /* Secondo fsync: rende durevole la rimozione di src */
    if (fsync_fd_retry(same_parent ? dst_dir_fd : src_dir_fd) != 0) {
        int err = errno;
        (void)close(dst_dir_fd);
        if (!same_parent) {
            (void)close(src_dir_fd);
        }
        *out_rc = POSIX_RC_IOERR;
        *out_errno = err;
        return;
    }

    if (close_fd_checked(dst_dir_fd, &close_err) != 0) {
        if (!same_parent) {
            (void)close(src_dir_fd);
        }
        *out_rc = POSIX_RC_IOERR;
        *out_errno = close_err;
        return;
    }
    if (!same_parent && close_fd_checked(src_dir_fd, &close_err) != 0) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = close_err;
        return;
    }

    *out_rc = POSIX_RC_OK;
    *out_errno = 0;
}

/* ------------------------------------------------------------
 * 8. MAG_UNLINK
 * ------------------------------------------------------------ */
void MAG_UNLINK(const char *path, const int32_t *path_len,
                int32_t *out_rc, int32_t *out_errno) {
    char cpath[MAG_PATH_MAX];
    struct stat st;

    *out_rc = POSIX_RC_INVAL;
    *out_errno = EINVAL;

    if (path_len == NULL || copy_cpath(path, *path_len, cpath, sizeof(cpath), 0) != 0) {
        return;
    }

#ifdef MAG_POSIX_TEST_HOOKS
    if (test_hook_matches("UNLINK")) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = EIO;
        return;
    }
#endif

    if (lstat(cpath, &st) == 0 && is_inode_locked(st.st_dev, st.st_ino)) {
        *out_rc = POSIX_RC_INVAL;
        *out_errno = EBUSY;
        return;
    }

    if (unlink(cpath) != 0) {
        if (errno == ENOENT) {
            *out_rc = POSIX_RC_NOTFOUND;
            *out_errno = ENOENT;
        } else {
            *out_rc = POSIX_RC_IOERR;
            *out_errno = errno;
        }
        return;
    }

    *out_rc = POSIX_RC_OK;
    *out_errno = 0;
}

/* ------------------------------------------------------------
 * 9. MAG_FILE_EXISTS
 *    out_state: 0=assente, 1=file regolare, 2=symlink/dir/errore
 * ------------------------------------------------------------ */
void MAG_FILE_EXISTS(const char *path, const int32_t *path_len,
                     int32_t *out_state, int32_t *out_rc, int32_t *out_errno) {
    char cpath[MAG_PATH_MAX];
    struct stat st;

    *out_state = 2;
    *out_rc = POSIX_RC_INVAL;
    *out_errno = EINVAL;

    if (path_len == NULL || copy_cpath(path, *path_len, cpath, sizeof(cpath), 0) != 0) {
        return;
    }

    if (lstat(cpath, &st) != 0) {
        if (errno == ENOENT) {
            *out_state = 0;
            *out_rc = POSIX_RC_OK;
            *out_errno = 0;
            return;
        }
        *out_state = 2;
        *out_rc = POSIX_RC_OK;
        *out_errno = errno;
        return;
    }

    if (S_ISREG(st.st_mode)) {
        *out_state = 1;
        *out_rc = POSIX_RC_OK;
        *out_errno = 0;
    } else if (S_ISLNK(st.st_mode)) {
        *out_state = 2;
        *out_rc = POSIX_RC_OK;
        *out_errno = ELOOP;
    } else if (S_ISDIR(st.st_mode)) {
        *out_state = 2;
        *out_rc = POSIX_RC_OK;
        *out_errno = EISDIR;
    } else {
        *out_state = 2;
        *out_rc = POSIX_RC_OK;
        *out_errno = EINVAL;
    }
}

/* ------------------------------------------------------------
 * 10. MAG_SHA256_FILE (con protezione anti-mutazione)
 * ------------------------------------------------------------ */
void MAG_SHA256_FILE(const char *path, const int32_t *path_len,
                     const int64_t *exp_len, char *out_hex,
                     int32_t *out_rc, int32_t *out_errno) {
    char cpath[MAG_PATH_MAX];
    struct stat st_lstat, st_before;
    uint8_t buf[MAG_IO_CHUNK];
    mag_sha256_ctx_t ctx;
    int fd;
    int64_t target_bytes;
    int64_t total_read = 0;
    int close_err = 0;

    *out_rc = POSIX_RC_INVAL;
    *out_errno = EINVAL;

    if (path_len == NULL || exp_len == NULL || out_hex == NULL ||
        copy_cpath(path, *path_len, cpath, sizeof(cpath), 0) != 0) {
        return;
    }

    if (lstat(cpath, &st_lstat) != 0) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = errno;
        return;
    }
    if (S_ISLNK(st_lstat.st_mode)) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = ELOOP;
        return;
    }
    if (!S_ISREG(st_lstat.st_mode)) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = EINVAL;
        return;
    }
    if (is_inode_locked(st_lstat.st_dev, st_lstat.st_ino)) {
        *out_rc = POSIX_RC_INVAL;
        *out_errno = EBUSY;
        return;
    }

    fd = open(cpath, O_RDONLY | O_CLOEXEC | O_NOFOLLOW);
    if (fd < 0) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = errno;
        return;
    }
    if (fstat(fd, &st_before) != 0) {
        int err = errno;
        (void)close(fd);
        *out_rc = POSIX_RC_IOERR;
        *out_errno = err;
        return;
    }
    if (!S_ISREG(st_before.st_mode)) {
        (void)close(fd);
        *out_rc = POSIX_RC_IOERR;
        *out_errno = EINVAL;
        return;
    }
    /* ADV-03: rileva sostituzione del file tra lstat e open */
    if (st_before.st_dev != st_lstat.st_dev ||
        st_before.st_ino != st_lstat.st_ino) {
        (void)close(fd);
        *out_rc = POSIX_RC_IOERR;
        *out_errno = ESTALE;
        return;
    }
    if (is_inode_locked(st_before.st_dev, st_before.st_ino)) {
        (void)close(fd);
        *out_rc = POSIX_RC_INVAL;
        *out_errno = EBUSY;
        return;
    }

    if (*exp_len < 0) {
        target_bytes = (int64_t)st_before.st_size;
    } else {
        if ((int64_t)st_before.st_size < *exp_len) {
            (void)close(fd);
            *out_rc = POSIX_RC_IOERR;
            *out_errno = ERANGE;
            return;
        }
        target_bytes = *exp_len;
    }

    sha256_init(&ctx);
    while (total_read < target_bytes) {
        int64_t rem = target_bytes - total_read;
        size_t want = (rem > MAG_IO_CHUNK) ? MAG_IO_CHUNK : (size_t)rem;
        ssize_t n;
        do {
            n = read(fd, buf, want);
        } while (n < 0 && errno == EINTR);
        if (n < 0) {
            int err = errno;
            (void)close(fd);
            *out_rc = POSIX_RC_IOERR;
            *out_errno = err;
            return;
        }
        if (n == 0) {
            /* EOF anticipato: file troncato durante la lettura */
            (void)close(fd);
            *out_rc = POSIX_RC_IOERR;
            *out_errno = ESTALE;
            return;
        }
        sha256_update(&ctx, buf, (size_t)n);
        total_read += (int64_t)n;
    }

#ifdef MAG_POSIX_TEST_HOOKS
    if (test_hook_matches("SHA256_MUTATE")) {
        (void)close(fd);
        *out_rc = POSIX_RC_IOERR;
        *out_errno = ESTALE;
        return;
    }
#endif

    if (verify_not_mutated(fd, cpath, &st_before, total_read, target_bytes) != 0) {
        (void)close(fd);
        *out_rc = POSIX_RC_IOERR;
        *out_errno = ESTALE;
        return;
    }

    if (close_fd_checked(fd, &close_err) != 0) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = close_err;
        return;
    }

    sha256_final_hex(&ctx, out_hex);
    *out_rc = POSIX_RC_OK;
    *out_errno = 0;
}

/* ------------------------------------------------------------
 * 11. MAG_COMPARE_FILES (confronto byte-per-byte anti-mutazione)
 * ------------------------------------------------------------ */
static ssize_t read_exact_chunk(int fd, uint8_t *buf, size_t want, int *err_out) {
    size_t got = 0;
    while (got < want) {
        ssize_t n;
        do {
            n = read(fd, buf + got, want - got);
        } while (n < 0 && errno == EINTR);
        if (n < 0) {
            *err_out = errno;
            return -1;
        }
        if (n == 0) {
            *err_out = ESTALE;
            return -2;
        }
        got += (size_t)n;
    }
    return (ssize_t)got;
}

void MAG_COMPARE_FILES(const char *path_a, const int32_t *alen,
                       const char *path_b, const int32_t *blen,
                       const int64_t *exp_len, int32_t *out_eq,
                       int32_t *out_rc, int32_t *out_errno) {
    char ca[MAG_PATH_MAX];
    char cb[MAG_PATH_MAX];
    struct stat sta_lstat, stb_lstat, sta, stb;
    uint8_t bufa[MAG_IO_CHUNK];
    uint8_t bufb[MAG_IO_CHUNK];
    int fda = -1, fdb = -1;
    int64_t target_bytes = 0;
    int64_t total_read = 0;
    int equal = 1;
    int cerr_a = 0, cerr_b = 0;

    *out_eq = 0;
    *out_rc = POSIX_RC_INVAL;
    *out_errno = EINVAL;

    if (alen == NULL || blen == NULL || exp_len == NULL ||
        copy_cpath(path_a, *alen, ca, sizeof(ca), 0) != 0 ||
        copy_cpath(path_b, *blen, cb, sizeof(cb), 0) != 0) {
        return;
    }

    if (lstat(ca, &sta_lstat) != 0 || lstat(cb, &stb_lstat) != 0) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = errno;
        return;
    }
    if (S_ISLNK(sta_lstat.st_mode) || S_ISLNK(stb_lstat.st_mode)) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = ELOOP;
        return;
    }
    if (!S_ISREG(sta_lstat.st_mode) || !S_ISREG(stb_lstat.st_mode)) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = EINVAL;
        return;
    }
    if (is_inode_locked(sta_lstat.st_dev, sta_lstat.st_ino) ||
        is_inode_locked(stb_lstat.st_dev, stb_lstat.st_ino)) {
        *out_rc = POSIX_RC_INVAL;
        *out_errno = EBUSY;
        return;
    }

    fda = open(ca, O_RDONLY | O_CLOEXEC | O_NOFOLLOW);
    if (fda < 0) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = errno;
        return;
    }
    fdb = open(cb, O_RDONLY | O_CLOEXEC | O_NOFOLLOW);
    if (fdb < 0) {
        int err = errno;
        (void)close(fda);
        *out_rc = POSIX_RC_IOERR;
        *out_errno = err;
        return;
    }

    if (fstat(fda, &sta) != 0 || fstat(fdb, &stb) != 0) {
        int err = errno;
        (void)close(fda);
        (void)close(fdb);
        *out_rc = POSIX_RC_IOERR;
        *out_errno = err;
        return;
    }
    if (!S_ISREG(sta.st_mode) || !S_ISREG(stb.st_mode)) {
        (void)close(fda);
        (void)close(fdb);
        *out_rc = POSIX_RC_IOERR;
        *out_errno = EINVAL;
        return;
    }
    /* ADV-03: rileva sostituzione dei file tra lstat e open */
    if (sta.st_dev != sta_lstat.st_dev || sta.st_ino != sta_lstat.st_ino ||
        stb.st_dev != stb_lstat.st_dev || stb.st_ino != stb_lstat.st_ino) {
        (void)close(fda);
        (void)close(fdb);
        *out_rc = POSIX_RC_IOERR;
        *out_errno = ESTALE;
        return;
    }
    if (is_inode_locked(sta.st_dev, sta.st_ino) ||
        is_inode_locked(stb.st_dev, stb.st_ino)) {
        (void)close(fda);
        (void)close(fdb);
        *out_rc = POSIX_RC_INVAL;
        *out_errno = EBUSY;
        return;
    }

    if (*exp_len < 0) {
        if (sta.st_size != stb.st_size) {
            equal = 0;
            target_bytes = 0;
        } else {
            target_bytes = (int64_t)sta.st_size;
        }
    } else {
        if ((int64_t)sta.st_size != *exp_len || (int64_t)stb.st_size < *exp_len) {
            equal = 0;
            target_bytes = 0;
        } else {
            target_bytes = *exp_len;
        }
    }

    while (equal && total_read < target_bytes) {
        int64_t rem = target_bytes - total_read;
        size_t want = (rem > MAG_IO_CHUNK) ? MAG_IO_CHUNK : (size_t)rem;
        int err = 0;
        if (read_exact_chunk(fda, bufa, want, &err) < 0 ||
            read_exact_chunk(fdb, bufb, want, &err) < 0) {
            (void)close(fda);
            (void)close(fdb);
            *out_rc = POSIX_RC_IOERR;
            *out_errno = err;
            return;
        }
        if (memcmp(bufa, bufb, want) != 0) {
            equal = 0;
            break;
        }
        total_read += (int64_t)want;
    }

#ifdef MAG_POSIX_TEST_HOOKS
    if (test_hook_matches("COMPARE_MUTATE")) {
        (void)close(fda);
        (void)close(fdb);
        *out_rc = POSIX_RC_IOERR;
        *out_errno = ESTALE;
        return;
    }
#endif

    if (verify_not_mutated(fda, ca, &sta, total_read,
                           equal ? target_bytes : total_read) != 0 ||
        verify_not_mutated(fdb, cb, &stb, total_read,
                           equal ? target_bytes : total_read) != 0) {
        (void)close(fda);
        (void)close(fdb);
        *out_rc = POSIX_RC_IOERR;
        *out_errno = ESTALE;
        return;
    }

    if (close_fd_checked(fda, &cerr_a) != 0) {
        (void)close(fdb);
        *out_rc = POSIX_RC_IOERR;
        *out_errno = cerr_a;
        return;
    }
    if (close_fd_checked(fdb, &cerr_b) != 0) {
        *out_rc = POSIX_RC_IOERR;
        *out_errno = cerr_b;
        return;
    }

    *out_eq = equal;
    *out_rc = POSIX_RC_OK;
    *out_errno = 0;
}
