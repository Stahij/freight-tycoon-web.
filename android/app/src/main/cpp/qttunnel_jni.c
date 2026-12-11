#include <jni.h>
#include <stdint.h>

extern void* quick_tunnel_start(uint16_t port);
extern const char* quick_tunnel_url(void* ctx);
extern void quick_tunnel_stop(void* ctx);

JNIEXPORT jlong JNICALL
Java_com_example_serverhost_tunnel_CloudflareQuickTunnelNative_nativeStart(
    JNIEnv* env, jobject thiz, jint port) {
    if (port < 1 || port > 65535) return 0;
    return (jlong)(uintptr_t)quick_tunnel_start((uint16_t)port);
}

JNIEXPORT jstring JNICALL
Java_com_example_serverhost_tunnel_CloudflareQuickTunnelNative_nativeUrl(
    JNIEnv* env, jobject thiz, jlong ctx) {
    if (ctx == 0) return NULL;
    const char* url = quick_tunnel_url((void*)(uintptr_t)ctx);
    if (url == NULL) return NULL;
    return (*env)->NewStringUTF(env, url);
}

JNIEXPORT void JNICALL
Java_com_example_serverhost_tunnel_CloudflareQuickTunnelNative_nativeStop(
    JNIEnv* env, jobject thiz, jlong ctx) {
    if (ctx != 0) quick_tunnel_stop((void*)(uintptr_t)ctx);
}
