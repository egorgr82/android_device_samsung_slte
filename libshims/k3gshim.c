/*
 * Symbols that the prebuilt blobs expect from old libcutils.
 * No dependencies besides libc: this is loaded into every process using Mali.
 */
#include <fcntl.h>
#include <stdatomic.h>
#include <stdint.h>
#include <unistd.h>

/* libGLES_mali.so */
const char *get_process_name(void)
{
    static char name[256];

    if (name[0] == '\0') {
        ssize_t len = -1;
        int fd = open("/proc/self/cmdline", O_RDONLY | O_CLOEXEC);

        if (fd >= 0) {
            len = read(fd, name, sizeof(name) - 1);
            close(fd);
        }
        if (len <= 0) {
            const char unknown[] = "unknown";
            for (size_t i = 0; i < sizeof(unknown); i++)
                name[i] = unknown[i];
        }
    }

    return name;
}

/* libsec-ril.so: same semantics as cutils/atomic.h, returns 0 on success */
int android_atomic_release_cas(int32_t oldvalue, int32_t newvalue, volatile int32_t *addr)
{
    volatile atomic_int_least32_t *a = (volatile atomic_int_least32_t *)addr;

    return !atomic_compare_exchange_strong_explicit(a, &oldvalue, newvalue,
                                                    memory_order_release,
                                                    memory_order_relaxed);
}
