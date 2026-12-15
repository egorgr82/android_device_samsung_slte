/*
 * Preloaded into rild only (LD_PRELOAD in init.baseband.rc).
 *
 * libsec-ril.so (Android 6) sets up its List mutexes as
 *     pthread_mutexattr_t attr;            // never pthread_mutexattr_init()ed
 *     pthread_mutexattr_settype(&attr, PTHREAD_MUTEX_RECURSIVE);
 *     pthread_mutex_init(&m, &attr);
 * Pie's settype keeps the other attr bits, so stack garbage can request a
 * process-shared priority-inheriting mutex, which pthread_mutex_init()
 * rejects on 32-bit. The mutex then stays a plain one and the RIL thread
 * deadlocks on its first nested lock, before the modem is ever opened.
 *
 * Behave as if the attr had been initialised first: only the type is kept.
 */
#include <errno.h>
#include <pthread.h>

int pthread_mutexattr_settype(pthread_mutexattr_t *attr, int type)
{
    if (type < PTHREAD_MUTEX_NORMAL || type > PTHREAD_MUTEX_ERRORCHECK)
        return EINVAL;
    *attr = type;
    return 0;
}
