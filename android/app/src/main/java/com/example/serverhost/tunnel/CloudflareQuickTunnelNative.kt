package com.example.serverhost.tunnel

import android.content.Context

/**
 * JNI bridge for the pinned, dual-licensed Rust Quick Tunnel crate.
 * All blocking native calls must be made from Dispatchers.IO.
 */
internal class CloudflareQuickTunnelNative {
    external fun initRustlsPlatformVerifier(context: Context)
    external fun nativeStart(port: Int): Long
    external fun nativeUrl(handle: Long): String?
    external fun nativeStop(handle: Long)

    companion object {
        init {
            System.loadLibrary("dl_cloudflare_quick_tunnel_v2")
            System.loadLibrary("serverhost_jni")
        }
    }
}
