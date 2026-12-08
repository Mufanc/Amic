#include <fcntl.h>
#include <limits.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

static const char fd_prefix[] = "/proc/self/fd/";
static const char apk_link[] = "/memfd:amic.apk (deleted)";

__attribute__((constructor)) static void clear_preload_env() {
    unsetenv("LD_PRELOAD");
}

static bool is_apk(const char *path) {
    char target[sizeof(apk_link)];
    ssize_t length = readlinkat(AT_FDCWD, path, target, sizeof(target));

    return length == (ssize_t)(sizeof(apk_link) - 1) && memcmp(target, apk_link, sizeof(apk_link) - 1) == 0;
}

static int duplicate_apk(const char *path) {
    if (!is_apk(path)) {
        return -1;
    }

    const char *number = path + sizeof(fd_prefix) - 1;

    if (*number < '0' || *number > '9') {
        return -1;
    }

    char *end;
    long fd = strtol(number, &end, 10);

    if (*end != '\0' || fd > INT_MAX) {
        return -1;
    }

    int copy = dup((int)fd);

    if (copy < 0) {
        return -1;
    }

    char copy_path[64];

    snprintf(copy_path, sizeof(copy_path), "%s%d", fd_prefix, copy);

    // Check the duplicate because another thread may have reused the original number.
    if (is_apk(copy_path)) {
        return copy;
    }

    close(copy);

    return -1;
}

extern "C" int open(const char *path, int flags, ...) {
    if (flags == O_RDONLY && strncmp(path, fd_prefix, sizeof(fd_prefix) - 1) == 0) {
        int fd = duplicate_apk(path);

        if (fd >= 0) {
            return fd;
        }
    }

    mode_t mode = 0;

    if ((flags & O_CREAT) || (flags & O_TMPFILE) == O_TMPFILE) {
        va_list args;

        va_start(args, flags);
        mode = (mode_t)va_arg(args, int);
        va_end(args);
    }

    return openat(AT_FDCWD, path, flags, mode);
}
