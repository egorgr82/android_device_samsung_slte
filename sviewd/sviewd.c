#include <errno.h>
#include <fcntl.h>
#include <linux/input.h>
#include <pthread.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/un.h>
#include <sys/wait.h>
#include <unistd.h>

#ifndef SW_FLIP
#define SW_FLIP 0x15
#endif

#define HALL_DETECT_PATH "/sys/class/sec/sec_key/hall_detect"
#define FLIP_MODE_PATH   "/sys/class/sec/sec_touchkey/flip_mode"
#define TSP_CMD_PATH     "/sys/class/sec/tsp/cmd"
#define SOCKET_PATH      "/dev/socket/sviewd"

static pthread_mutex_t g_lock = PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t  g_cond = PTHREAD_COND_INITIALIZER;
static int g_desired_state = -1; /* 0 = CLOSE, 1 = OPEN */
static int g_applied_state = -1;
static int g_overscan_active = -1;

static int write_sysfs(const char *path, const char *val)
{
    int fd = open(path, O_WRONLY);
    if (fd < 0) {
        fprintf(stderr, "sviewd: open(%s) failed: %s\n", path, strerror(errno));
        return -1;
    }
    ssize_t len = (ssize_t)strlen(val);
    ssize_t n = write(fd, val, len);
    close(fd);
    return (n == len) ? 0 : -1;
}

static void run_exec(char *const argv[], int wait_child)
{
    pid_t pid = fork();
    if (pid == 0) {
        int devnull = open("/dev/null", O_RDWR);
        if (devnull >= 0) {
            dup2(devnull, STDOUT_FILENO);
            dup2(devnull, STDERR_FILENO);
            close(devnull);
        }
        execv(argv[0], argv);
        _exit(127);
    } else if (pid > 0) {
        if (wait_child) {
            int status = 0;
            waitpid(pid, &status, 0);
        } else {
            while (waitpid(-1, NULL, WNOHANG) > 0) {}
        }
    }
}

static void set_overscan_mode(int enable)
{
    if (enable && g_overscan_active != 1) {
        char *c0[] = {"/system/bin/cmd", "settings", "put", "secure", "sysui_nav_bar", "space;home;back,space", NULL};
        char *c1[] = {"/system/bin/cmd", "window", "overscan", "25,10,35,650", NULL};
        char *c2[] = {"/system/bin/cmd", "settings", "put", "--lineage", "system", "force_show_navbar", "1", NULL};
        run_exec(c0, 1);
        run_exec(c1, 1);
        run_exec(c2, 1);
        g_overscan_active = 1;
    } else if (!enable && g_overscan_active != 0) {
        char *c2[] = {"/system/bin/cmd", "window", "overscan", "reset", NULL};
        char *c3[] = {"/system/bin/cmd", "settings", "put", "--lineage", "system", "force_show_navbar", "0", NULL};
        char *c4[] = {"/system/bin/cmd", "settings", "delete", "secure", "sysui_nav_bar", NULL};
        run_exec(c2, 1);
        run_exec(c3, 1);
        run_exec(c4, 1);
        g_overscan_active = 0;
    }
}

static void *socket_thread(void *arg)
{
    (void)arg;
    int sfd = -1;
    const char *env_sock = getenv("ANDROID_SOCKET_sviewd");
    if (env_sock) {
        sfd = atoi(env_sock);
    } else {
        sfd = socket(AF_UNIX, SOCK_STREAM, 0);
        if (sfd >= 0) {
            struct sockaddr_un addr;
            memset(&addr, 0, sizeof(addr));
            addr.sun_family = AF_UNIX;
            snprintf(addr.sun_path, sizeof(addr.sun_path), "%s", SOCKET_PATH);
            unlink(SOCKET_PATH);
            if (bind(sfd, (struct sockaddr *)&addr, sizeof(addr)) < 0) {
                close(sfd);
                sfd = -1;
            } else {
                chmod(SOCKET_PATH, 0666);
            }
        }
    }
    if (sfd < 0 || listen(sfd, 4) < 0) {
        fprintf(stderr, "sviewd: socket listen failed\n");
        return NULL;
    }

    while (1) {
        int cfd = accept(sfd, NULL, NULL);
        if (cfd < 0) continue;
        char buf[64];
        ssize_t n = read(cfd, buf, sizeof(buf) - 1);
        if (n > 0) {
            buf[n] = '\0';
            pthread_mutex_lock(&g_lock);
            if (strncmp(buf, "OVERSCAN_ON", 11) == 0 && g_desired_state == 0) {
                set_overscan_mode(1);
            } else if (strncmp(buf, "OVERSCAN_OFF", 12) == 0) {
                set_overscan_mode(0);
            }
            pthread_mutex_unlock(&g_lock);
            ssize_t wr = write(cfd, "OK\n", 3);
            (void)wr;
        }
        close(cfd);
    }
    return NULL;
}

static int read_initial_state(void)
{
    int fd = open(HALL_DETECT_PATH, O_RDONLY);
    if (fd < 0) return -1;
    char buf[32];
    ssize_t n = read(fd, buf, sizeof(buf) - 1);
    close(fd);
    if (n <= 0) return -1;
    buf[n] = '\0';
    if (strncmp(buf, "CLOSE", 5) == 0) return 0;
    if (strncmp(buf, "OPEN", 4) == 0) return 1;
    return -1;
}

static int open_hall_device(void)
{
    char path[64], name[64];
    for (int i = 0; i < 32; i++) {
        snprintf(path, sizeof(path), "/dev/input/event%d", i);
        int fd = open(path, O_RDONLY);
        if (fd < 0) continue;
        memset(name, 0, sizeof(name));
        if (ioctl(fd, EVIOCGNAME(sizeof(name) - 1), name) >= 0 && strcmp(name, "hall") == 0) {
            printf("sviewd: opened %s (%s)\n", path, name);
            fflush(stdout);
            return fd;
        }
        close(fd);
    }
    return -1;
}

static void apply_state(int state)
{
    if (state == 0) {
        printf("sviewd: applying CLOSE (fast S-View ON)\n");
        fflush(stdout);
        write_sysfs(FLIP_MODE_PATH, "1\n");
        write_sysfs(TSP_CMD_PATH, "clear_cover_mode,3,1\n");
        char *ce[] = {"/system/bin/cmd", "package", "enable", "com.slte.sview/.SViewHome", NULL};
        char *ch[] = {"/system/bin/cmd", "package", "set-home-activity", "com.slte.sview/.SViewHome", NULL};
        char *c[] = {"/system/bin/cmd", "activity", "start", "--activity-no-animation", "-n", "com.slte.sview/.SViewActivity", NULL};
        run_exec(ce, 1);
        run_exec(ch, 1);
        run_exec(c, 1);
    } else if (state == 1) {
        printf("sviewd: applying OPEN (fast S-View OFF)\n");
        fflush(stdout);
        write_sysfs(FLIP_MODE_PATH, "0\n");
        write_sysfs(TSP_CMD_PATH, "clear_cover_mode,0\n");
        char *ch[] = {"/system/bin/cmd", "package", "set-home-activity", "com.android.launcher3/.lineage.LineageLauncher", NULL};
        char *cd[] = {"/system/bin/cmd", "package", "disable", "com.slte.sview/.SViewHome", NULL};
        run_exec(ch, 1);
        run_exec(cd, 1);
        pthread_mutex_lock(&g_lock);
        set_overscan_mode(0);
        pthread_mutex_unlock(&g_lock);
        char *cb[] = {"/system/bin/cmd", "activity", "broadcast", "--receiver-foreground", "-a", "com.slte.sview.ACTION_COVER_OPEN", NULL};
        run_exec(cb, 1);
        char *cw[] = {"/system/bin/input", "keyevent", "224", NULL};
        run_exec(cw, 0);
    }
}

static void *worker_thread(void *arg)
{
    (void)arg;
    while (1) {
        pthread_mutex_lock(&g_lock);
        while (g_desired_state < 0 || g_desired_state == g_applied_state) {
            pthread_cond_wait(&g_cond, &g_lock);
        }
        int target = g_desired_state;
        pthread_mutex_unlock(&g_lock);

        apply_state(target);

        pthread_mutex_lock(&g_lock);
        g_applied_state = target;
        pthread_mutex_unlock(&g_lock);
    }
    return NULL;
}

static void set_desired_state(int state)
{
    pthread_mutex_lock(&g_lock);
    if (state != g_desired_state) {
        g_desired_state = state;
        pthread_cond_signal(&g_cond);
    }
    pthread_mutex_unlock(&g_lock);
}

int main(void)
{
    pthread_t tid, sid;
    if (pthread_create(&tid, NULL, worker_thread, NULL) != 0) {
        perror("pthread_create");
        return 1;
    }
    pthread_create(&sid, NULL, socket_thread, NULL);

    char *gp[] = {
        "/system/bin/sh", "-c",
        "pm grant com.slte.sview android.permission.CAMERA; "
        "pm grant com.slte.sview android.permission.READ_EXTERNAL_STORAGE; "
        "pm grant com.slte.sview android.permission.WRITE_EXTERNAL_STORAGE",
        NULL
    };
    run_exec(gp, 0);

    int init_state = read_initial_state();
    if (init_state == 0) {
        set_desired_state(0);
    } else if (init_state == 1) {
        pthread_mutex_lock(&g_lock);
        char *ch[] = {"/system/bin/cmd", "package", "set-home-activity", "com.android.launcher3/.lineage.LineageLauncher", NULL};
        char *cd[] = {"/system/bin/cmd", "package", "disable", "com.slte.sview/.SViewHome", NULL};
        run_exec(ch, 1);
        run_exec(cd, 1);
        set_overscan_mode(0);
        g_desired_state = 1;
        g_applied_state = 1;
        pthread_mutex_unlock(&g_lock);
    }

    while (1) {
        int fd = open_hall_device();
        if (fd < 0) {
            sleep(2);
            continue;
        }
        struct input_event ev;
        while (1) {
            ssize_t n = read(fd, &ev, sizeof(ev));
            if (n < 0) {
                if (errno == EINTR) continue;
                break;
            }
            if (n != (ssize_t)sizeof(ev)) break;
            if (ev.type == EV_SW && ev.code == SW_FLIP) {
                set_desired_state(ev.value ? 1 : 0);
            }
        }
        close(fd);
        sleep(1);
    }
    return 0;
}
