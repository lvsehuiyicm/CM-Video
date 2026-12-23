// Node.js mobile runtime bridge: starts/stops the embedded libnode runtime in
// a dedicated thread. Load libnode with dlopen and call node::Start(int, char**)
// directly; the mangled name _ZN4node5StartEiPPc is stable across Node 18..24.
// The runtime stays in this process until shutdown.
#include <jni.h>
#include <android/log.h>
#include <dlfcn.h>
#include <cstring>
#include <atomic>
#include <mutex>
#include <thread>

#define LOG_TAG "NodeRuntime"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static std::atomic<bool> g_running{false};
static std::atomic<bool> g_started{false};
static std::mutex g_startMutex;
static std::thread *g_thread = nullptr;
// Java-owned strings are marshalled into a heap block that must outlive the
// node thread: libnode reads argv lazily during startup.
static char **g_argv = nullptr;
static char *g_argvBlock = nullptr;
static int g_argc = 0;

typedef int (*NodeStartFn)(int argc, char *argv[]);

static void nodeThreadMain(NodeStartFn start) {
    LOGI("node thread starting, argc=%d", g_argc);
    int rc = start(g_argc, g_argv);
    g_running.store(false);
    LOGI("node thread exited rc=%d", rc);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_github_tvbox_osc_mobile_node_NodeRuntime_nativeStartNode(
        JNIEnv *env, jclass clazz, jobjectArray args, jstring libraryPath) {
    (void) clazz;
    // Loading the library and publishing argv must be one operation: warmup
    // and a user request can arrive together, but node::Start may run only once.
    std::lock_guard<std::mutex> startLock(g_startMutex);
    if (g_started.load()) {
        LOGI("start requested but runtime already started this process");
        return 1;
    }
    const char *absolutePath = libraryPath ? env->GetStringUTFChars(libraryPath, nullptr) : nullptr;
    void *handle = dlopen(absolutePath ? absolutePath : "libnode.so", RTLD_NOW | RTLD_GLOBAL);
    if (absolutePath) env->ReleaseStringUTFChars(libraryPath, absolutePath);
    if (!handle) {
        LOGE("dlopen libnode.so failed: %s", dlerror());
        return 2;
    }
    auto start = reinterpret_cast<NodeStartFn>(dlsym(handle, "_ZN4node5StartEiPPc"));
    if (!start) {
        LOGE("dlsym node::Start failed: %s", dlerror());
        return 3;
    }

    int argc = env->GetArrayLength(args);
    size_t block = 0;
    for (int i = 0; i < argc; i++) {
        auto js = (jstring) env->GetObjectArrayElement(args, i);
        const char *utf = env->GetStringUTFChars(js, nullptr);
        block += strlen(utf) + 1;
        env->ReleaseStringUTFChars(js, utf);
        env->DeleteLocalRef(js);
    }
    auto argv = new char *[argc + 1];
    auto mem = new char[block ? block : 1];
    size_t pos = 0;
    for (int i = 0; i < argc; i++) {
        auto js = (jstring) env->GetObjectArrayElement(args, i);
        const char *utf = env->GetStringUTFChars(js, nullptr);
        size_t len = strlen(utf);
        memcpy(mem + pos, utf, len + 1);
        argv[i] = mem + pos;
        pos += len + 1;
        env->ReleaseStringUTFChars(js, utf);
        env->DeleteLocalRef(js);
    }
    argv[argc] = nullptr;
    g_argv = argv;
    g_argvBlock = mem;
    g_argc = argc;

    g_running.store(true);
    g_started.store(true);
    g_thread = new std::thread(nodeThreadMain, start);
    LOGI("node start requested");
    return 0;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_github_tvbox_osc_mobile_node_NodeRuntime_nativeIsRunning(
        JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    return g_running.load() ? JNI_TRUE : JNI_FALSE;
}

// node_start never returns on Android once the event loop spins; the runtime
// dies with the process. "Stop" only marks the flag so the Kotlin layer knows
// a same-process restart is pointless.
extern "C" JNIEXPORT void JNICALL
Java_com_github_tvbox_osc_mobile_node_NodeRuntime_nativeMarkStopped(
        JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    g_running.store(false);
}
