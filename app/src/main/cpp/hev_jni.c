#include <jni.h>
#include <dlfcn.h>
#include <android/log.h>
#include <stddef.h>
#include <stdatomic.h>

#define TAG "SanggarHevJNI"

typedef int (*fn_main_from_file)(const char *, int);
typedef void (*fn_quit)(void);
typedef void (*fn_stats)(size_t *, size_t *, size_t *, size_t *);

static void *g_lib = NULL;
static fn_main_from_file g_main = NULL;
static fn_quit g_quit = NULL;
static fn_stats g_stats = NULL;
static atomic_int g_running = 0;

static int ensure_loaded(void) {
    if (g_main && g_quit) return 1;

    if (g_lib) {
        dlclose(g_lib);
        g_lib = NULL;
    }

    dlerror();
    g_lib = dlopen("libhev-socks5-tunnel.so", RTLD_NOW | RTLD_LOCAL);
    if (!g_lib) {
        __android_log_print(ANDROID_LOG_ERROR, TAG,
                            "dlopen failed: %s", dlerror());
        return 0;
    }

    dlerror();
    g_main = (fn_main_from_file)dlsym(
        g_lib, "hev_socks5_tunnel_main_from_file");
    const char *main_error = dlerror();

    dlerror();
    g_quit = (fn_quit)dlsym(
        g_lib, "hev_socks5_tunnel_quit");
    const char *quit_error = dlerror();

    dlerror();
    g_stats = (fn_stats)dlsym(
        g_lib, "hev_socks5_tunnel_stats");
    const char *stats_error = dlerror();

    if (!g_main || !g_quit) {
        __android_log_print(ANDROID_LOG_ERROR, TAG,
                            "Required API missing: main=%s quit=%s",
                            main_error ? main_error : "OK",
                            quit_error ? quit_error : "OK");
        dlclose(g_lib);
        g_lib = NULL;
        g_main = NULL;
        g_quit = NULL;
        g_stats = NULL;
        return 0;
    }

    __android_log_print(ANDROID_LOG_INFO, TAG,
                        "Hev API loaded; stats=%s",
                        g_stats && !stats_error ? "available" : "unavailable");
    return 1;
}

JNIEXPORT jint JNICALL
Java_com_sanggar_vpn_HevTun_startNative(
        JNIEnv *env, jobject thiz, jstring config_path, jint tun_fd) {
    if (!ensure_loaded()) return -1;
    if (!config_path) return -2;

    const char *path = (*env)->GetStringUTFChars(env, config_path, NULL);
    if (!path) return -3;

    __android_log_print(ANDROID_LOG_INFO, TAG,
                        "Starting Hev: fd=%d", tun_fd);

    atomic_store(&g_running, 1);
    int result = g_main(path, tun_fd);
    atomic_store(&g_running, 0);

    (*env)->ReleaseStringUTFChars(env, config_path, path);

    __android_log_print(ANDROID_LOG_INFO, TAG,
                        "Hev main returned: %d", result);
    return result;
}

JNIEXPORT void JNICALL
Java_com_sanggar_vpn_HevTun_stopNative(JNIEnv *env, jobject thiz) {
    if (g_quit && atomic_load(&g_running)) {
        __android_log_print(ANDROID_LOG_INFO, TAG, "Stopping Hev");
        g_quit();
    }
}

JNIEXPORT jlongArray JNICALL
Java_com_sanggar_vpn_HevTun_getStats(JNIEnv *env, jobject thiz) {
    size_t tx_packets = 0;
    size_t tx_bytes = 0;
    size_t rx_packets = 0;
    size_t rx_bytes = 0;

    if (g_stats) {
        g_stats(&tx_packets, &tx_bytes, &rx_packets, &rx_bytes);
    }

    jlong values[4] = {
        (jlong)tx_packets,
        (jlong)tx_bytes,
        (jlong)rx_packets,
        (jlong)rx_bytes
    };

    jlongArray result = (*env)->NewLongArray(env, 4);
    if (result) {
        (*env)->SetLongArrayRegion(env, result, 0, 4, values);
    }
    return result;
}
