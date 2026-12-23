#include <jni.h>
#include <signal.h>
#include <unistd.h>
#include <errno.h>

extern "C" JNIEXPORT jboolean JNICALL
Java_com_github_tvbox_osc_mobile_node_projects_NativeProjectSignals_nativeSignalGroup(
        JNIEnv *, jclass, jint group, jint signal) {
    // Only task-owned groups are passed by the runtime. Never signal our own
    // group, init, or a negative caller-controlled ID.
    if (group <= 1 || group == getpgrp() || (signal != SIGTERM && signal != SIGKILL)) return JNI_FALSE;
    return kill(-group, signal) == 0 || errno == ESRCH ? JNI_TRUE : JNI_FALSE;
}
