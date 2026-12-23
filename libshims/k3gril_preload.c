/*
 * Preloaded into rild only (LD_PRELOAD in init.baseband.rc).
 *
 * 1) pthread_mutexattr_settype: libsec-ril.so passes uninitialised stack attrs.
 * 2) getsockopt(SO_PEERCRED) + fopen("/proc/<pid>/cmdline"):
 *    Android 6 libsec-ril.so only accepts OEM audio commands from uid=1013
 *    ("media", "/system/bin/mediaserver"), whereas on Pie AudioHAL runs in
 *    audioserver (uid=1041, "/system/bin/audioserver").
 */
#define _GNU_SOURCE
#include <dlfcn.h>
#include <errno.h>
#include <pthread.h>
#include <stdio.h>
#include <string.h>
#include <sys/socket.h>
#include <unistd.h>

#define AID_MEDIA       1013
#define AID_AUDIOSERVER 1041

int pthread_mutexattr_settype(pthread_mutexattr_t *attr, int type)
{
    if (type < PTHREAD_MUTEX_NORMAL || type > PTHREAD_MUTEX_ERRORCHECK)
        return EINVAL;
    *attr = type;
    return 0;
}

int getsockopt(int sockfd, int level, int optname, void *optval, socklen_t *optlen)
{
    typedef int (*fn_t)(int, int, int, void *, socklen_t *);
    static fn_t real_getsockopt = NULL;
    if (!real_getsockopt)
        real_getsockopt = (fn_t)dlsym(RTLD_NEXT, "getsockopt");
    if (!real_getsockopt) {
        errno = ENOSYS;
        return -1;
    }

    int ret = real_getsockopt(sockfd, level, optname, optval, optlen);
    if (ret == 0 && level == SOL_SOCKET && optname == SO_PEERCRED &&
        optval && optlen && *optlen >= (socklen_t)sizeof(struct ucred)) {
        struct ucred *cred = (struct ucred *)optval;
        if (cred->uid == AID_AUDIOSERVER)
            cred->uid = AID_MEDIA;
    }
    return ret;
}

FILE *fopen(const char *path, const char *mode)
{
    typedef FILE *(*fn_t)(const char *, const char *);
    static fn_t real_fopen = NULL;
    if (!real_fopen)
        real_fopen = (fn_t)dlsym(RTLD_NEXT, "fopen");
    if (!real_fopen) {
        errno = ENOSYS;
        return NULL;
    }

    FILE *fp = real_fopen(path, mode);
    if (!fp || !path || !mode || mode[0] != 'r')
        return fp;

    size_t len = strlen(path);
    if (strncmp(path, "/proc/", 6) == 0 && len > 14 &&
        strcmp(path + len - 8, "/cmdline") == 0) {
        char buf[128];
        size_t n = fread(buf, 1, sizeof(buf) - 1, fp);
        buf[n] = '\0';
        if (strcmp(buf, "/system/bin/audioserver") == 0) {
            int pfd[2];
            if (pipe(pfd) == 0) {
                static const char fake[] = "/system/bin/mediaserver";
                ssize_t wr = write(pfd[1], fake, sizeof(fake));
                (void)wr;
                close(pfd[1]);
                FILE *fake_fp = fdopen(pfd[0], "r");
                if (fake_fp) {
                    fclose(fp);
                    return fake_fp;
                }
                close(pfd[0]);
            }
        }
        rewind(fp);
    }
    return fp;
}
