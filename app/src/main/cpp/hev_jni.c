#include <jni.h>
#include <dlfcn.h>
#include <android/log.h>

#define TAG "SanggarHevJNI"

typedef int (*fn_main_from_file)(const char *config_path, int tun_fd);
typedef void (*fn_quit)(void);

static void *g_lib = NULL;
static fn_main_from_file g_main = NULL;
static fn_quit g_quit = NULL;

static int ensure_loaded(void) {
    if (g_main && g_quit) return 1;
    g_lib = dlopen("libhev-socks5-tunnel.so", RTLD_NOW);
    if (!g_lib) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "dlopen failed: %s", dlerror());
        return 0;
    }
    const char *main_syms[] = {
        "hev_socks5_tunnel_main_from_file",
        "hev_socks5_tunnel_main_from_str",
        "run_hev_socks5_tunnel"
    };
    for (int i = 0; i < 3 && !g_main; i++) {
        g_main = (fn_main_from_file)dlsym(g_lib, main_syms[i]);
        if (g_main) __android_log_print(ANDROID_LOG_INFO, TAG, "resolved main: %s", main_syms[i]);
    }
    const char *quit_syms[] = {
        "hev_socks5_tunnel_quit",
        "stop_hev_socks5_tunnel"
    };
    for (int i = 0; i < 2 && !g_quit; i++) {
        g_quit = (fn_quit)dlsym(g_lib, quit_syms[i]);
    }
    if (!g_main) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "dlsym main failed: %s", dlerror());
        return 0;
    }
    return 1;
}

JNIEXPORT jint JNICALL
Java_com_sanggar_vpn_HevTun_startNative(JNIEnv *env, jobject thiz, jstring config_path, jint tun_fd) {
    if (!ensure_loaded()) return -1;
    const char *path = (*env)->GetStringUTFChars(env, config_path, NULL);
    int res = g_main(path, tun_fd);
    (*env)->ReleaseStringUTFChars(env, config_path, path);
    return res;
}

JNIEXPORT void JNICALL
Java_com_sanggar_vpn_HevTun_stopNative(JNIEnv *env, jobject thiz) {
    if (g_quit) g_quit();
}
