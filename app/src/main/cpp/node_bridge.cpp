// Runs Node.js (nodejs-mobile's libnode.so) inside a dedicated Android process.
// Only one Node instance can live in a process, so the Kotlin side (runtime/NodeHostService) starts every job in a
// fresh ":nodeN" process. stdout/stderr are redirected to pipe file descriptors owned by Kotlin.
#include <jni.h>
#include <android/log.h>
#include <unistd.h>
#include <stdlib.h>
#include <string.h>
#include <string>
#include <vector>

#define TAG "BloomNodeNative"

#ifdef BLOOM_HAS_NODE
namespace node { int Start(int argc, char* argv[]); }
#endif

namespace {
std::string str(JNIEnv* env, jstring s) {
    if (!s) return {};
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string r = c ? c : "";
    if (c) env->ReleaseStringUTFChars(s, c);
    return r;
}
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_bloomcode_ide_runtime_NodeNative_isBundled(JNIEnv*, jclass) {
#ifdef BLOOM_HAS_NODE
    return JNI_TRUE;
#else
    return JNI_FALSE;
#endif
}

/** Blocks until Node exits and returns its exit code (or -1 when Node is not bundled). */
extern "C" JNIEXPORT jint JNICALL
Java_com_bloomcode_ide_runtime_NodeNative_run(JNIEnv* env, jclass, jobjectArray jargv, jstring jcwd,
                                              jobjectArray jenv, jint outFd, jint errFd) {
#ifndef BLOOM_HAS_NODE
    (void)env; (void)jargv; (void)jcwd; (void)jenv; (void)outFd; (void)errFd;
    return -1;
#else
    const std::string cwd = str(env, jcwd);
    if (!cwd.empty() && chdir(cwd.c_str()) != 0) {
        __android_log_print(ANDROID_LOG_WARN, TAG, "chdir failed");
    }
    const jsize envCount = jenv ? env->GetArrayLength(jenv) : 0;
    for (jsize i = 0; i + 1 < envCount; i += 2) {
        const std::string k = str(env, (jstring)env->GetObjectArrayElement(jenv, i));
        const std::string v = str(env, (jstring)env->GetObjectArrayElement(jenv, i + 1));
        if (!k.empty()) setenv(k.c_str(), v.c_str(), 1);
    }
    if (outFd >= 0) dup2(outFd, STDOUT_FILENO);
    if (errFd >= 0) dup2(errFd, STDERR_FILENO);

    // Node requires argv to be one contiguous block of memory.
    std::vector<std::string> args;
    args.push_back("node");
    const jsize n = jargv ? env->GetArrayLength(jargv) : 0;
    for (jsize i = 0; i < n; i++) args.push_back(str(env, (jstring)env->GetObjectArrayElement(jargv, i)));
    size_t total = 0;
    for (auto& a : args) total += a.size() + 1;
    std::vector<char> block(total);
    std::vector<char*> argv;
    size_t off = 0;
    for (auto& a : args) {
        memcpy(block.data() + off, a.c_str(), a.size() + 1);
        argv.push_back(block.data() + off);
        off += a.size() + 1;
    }
    argv.push_back(nullptr);
    return node::Start((int)args.size(), argv.data());
#endif
}
