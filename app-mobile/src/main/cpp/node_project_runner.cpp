// A small executable, distributed with the Node plugin as libnode_runner.so.
// Every top-level invocation owns a process group. The supervisor preserves
// Node's real exit status and kills the entire group if its Android owner dies.
#include <dlfcn.h>
#include <errno.h>
#include <fcntl.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/prctl.h>
#include <sys/types.h>
#include <sys/wait.h>
#include <unistd.h>

typedef int (*NodeStartFn)(int, char **);
static volatile sig_atomic_t stopping = 0;

static void ownerDied(int) {
    kill(-getpgrp(), SIGKILL);
    _exit(137);
}

static void stopGroup(int) {
    if (stopping) return;
    stopping = 1;
    signal(SIGTERM, SIG_IGN);
    kill(-getpgrp(), SIGTERM);
}

static int runNode(int argc, char **argv) {
    const char *path = getenv("KOREPLAY_NODE_LIBRARY");
    void *library = dlopen(path && *path ? path : "libnode.so", RTLD_NOW | RTLD_GLOBAL);
    if (!library) {
        fprintf(stderr, "Node.js 运行库加载失败: %s\n", dlerror());
        return 126;
    }
    auto start = reinterpret_cast<NodeStartFn>(dlsym(library, "_ZN4node5StartEiPPc"));
    if (!start) {
        fprintf(stderr, "Node.js 运行库缺少 node::Start: %s\n", dlerror());
        return 126;
    }
    return start(argc, argv);
}

int main(int argc, char **argv) {
    // npm's own child Node invocations stay in the original task's group.
    const char *inherited = getenv("KOREPLAY_PROJECT_GROUP");
    if (inherited && atoi(inherited) == getpgrp()) return runNode(argc, argv);

    const pid_t owner = getppid();
    const char *expectedOwner = getenv("KOREPLAY_OWNER_PID");
    if (expectedOwner && atoi(expectedOwner) != owner) {
        fprintf(stderr, "项目任务宿主已退出，取消启动。\n");
        return 137;
    }
    // Some launchers already make the executable a process-group leader;
    // setsid then returns EPERM, but that existing private group is usable.
    if (setsid() < 0 && getpgrp() != getpid()) {
        fprintf(stderr, "无法创建独立任务进程组: %s\n", strerror(errno));
        return 126;
    }
    signal(SIGUSR2, ownerDied);
    signal(SIGTERM, stopGroup);
    if (prctl(PR_SET_PDEATHSIG, SIGUSR2) != 0 || getppid() != owner) ownerDied(SIGUSR2);
    char group[32];
    snprintf(group, sizeof(group), "%d", getpid());
    setenv("KOREPLAY_PROJECT_GROUP", group, 1);

    int gate[2];
    if (pipe2(gate, O_CLOEXEC) < 0) {
        fprintf(stderr, "无法创建任务启动通道: %s\n", strerror(errno));
        return 126;
    }
    const pid_t child = fork();
    if (child < 0) {
        fprintf(stderr, "无法创建 Node.js 任务进程: %s\n", strerror(errno));
        return 126;
    }
    if (child == 0) {
        close(gate[1]);
        signal(SIGTERM, SIG_DFL);
        signal(SIGUSR2, SIG_DFL);
        const pid_t supervisor = getppid();
        prctl(PR_SET_PDEATHSIG, SIGKILL);
        if (getppid() != supervisor) _exit(137);
        char ready;
        if (read(gate[0], &ready, 1) != 1) _exit(126);
        close(gate[0]);
        const char *shell = getenv("KOREPLAY_RUN_SHELL");
        if (shell && strcmp(shell, "1") == 0) {
            unsetenv("KOREPLAY_RUN_SHELL");
            argv[0] = const_cast<char *>("/system/bin/sh");
            execv(argv[0], argv);
            fprintf(stderr, "Android shell 无法执行: %s\n", strerror(errno));
            _exit(126);
        }
        return runNode(argc, argv);
    }
    close(gate[0]);
    const char *control = getenv("KOREPLAY_TASK_CONTROL");
    if (control && *control) {
        int fd = open(control, O_WRONLY | O_CREAT | O_APPEND | O_CLOEXEC, 0600);
        if (fd >= 0) {
            char message[160];
            int size = snprintf(message, sizeof(message), "{\"kind\":\"started\",\"pid\":%d,\"group\":%d}\n", child, getpid());
            write(fd, message, size);
            close(fd);
        }
    }
    char ready = 1;
    write(gate[1], &ready, 1);
    close(gate[1]);
    int status = 0;
    while (waitpid(child, &status, 0) < 0) {
        if (errno == EINTR) continue;
        fprintf(stderr, "读取 Node.js 退出状态失败: %s\n", strerror(errno));
        return 126;
    }
    if (WIFEXITED(status)) return WEXITSTATUS(status);
    if (WIFSIGNALED(status)) return 128 + WTERMSIG(status);
    return 1;
}
