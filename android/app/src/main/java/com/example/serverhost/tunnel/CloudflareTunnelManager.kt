package com.example.serverhost.tunnel

import android.content.Context
import com.serverhost.core.logging.ServerLogBus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

sealed interface TunnelState {
    data object Stopped : TunnelState
    data object Downloading : TunnelState
    data object Starting : TunnelState
    data class Connected(val publicUrl: String) : TunnelState
    data class Failed(val reason: String) : TunnelState
}

class CloudflareTunnelManager(
    context: Context,
    @Suppress("UNUSED_PARAMETER") filesDirectory: File,
    private val logs: ServerLogBus
) {
    private val appContext = context.applicationContext
    private val native = CloudflareQuickTunnelNative()
    private val verifierInitialized = AtomicBoolean(false)

    private val mutableState = MutableStateFlow<TunnelState>(TunnelState.Stopped)
    val state: StateFlow<TunnelState> = mutableState.asStateFlow()

    @Volatile
    private var nativeHandle: Long = 0L

    suspend fun start(localPort: Int): String = withContext(Dispatchers.IO) {
        require(localPort in 1..65_535) { "Invalid local server port." }

        val existing = nativeHandle
        if (existing != 0L) {
            val current = mutableState.value
            if (current is TunnelState.Connected) return@withContext current.publicUrl
            throw IllegalStateException("Cloudflare Quick Tunnel is already running.")
        }

        mutableState.value = TunnelState.Starting
        logs.info("cloudflare", "Initializing native Quick Tunnel for port $localPort")

        try {
            if (verifierInitialized.compareAndSet(false, true)) {
                try {
                    native.initRustlsPlatformVerifier(appContext)
                } catch (exception: Exception) {
                    verifierInitialized.set(false)
                    throw IllegalStateException(
                        "Android TLS platform verifier initialization failed: ${exception.message}",
                        exception
                    )
                }
            }

            // The native start call blocks until Cloudflare registers the tunnel.
            val handle = native.nativeStart(localPort)
            if (handle == 0L) {
                throw IllegalStateException(
                    "Native Quick Tunnel failed to connect. Inspect qttunnel logcat output."
                )
            }

            val publicUrl = native.nativeUrl(handle)
                ?.takeIf { it.startsWith("https://") && it.endsWith(".trycloudflare.com") }
                ?: run {
                    native.nativeStop(handle)
                    throw IllegalStateException("Native Quick Tunnel returned an invalid public URL.")
                }

            nativeHandle = handle
            mutableState.value = TunnelState.Connected(publicUrl)
            logs.info("cloudflare", "Native Quick Tunnel connected: $publicUrl")
            publicUrl
        } catch (exception: Exception) {
            mutableState.value = TunnelState.Failed(
                exception.message ?: exception::class.simpleName ?: "Unknown native tunnel error"
            )
            logs.error("cloudflare", "Native Quick Tunnel failed: ${exception.message}")
            throw exception
        }
    }

    suspend fun stop() = withContext(Dispatchers.IO) {
        stopImmediately()
    }

    fun stopImmediately() {
        val handle = nativeHandle
        nativeHandle = 0L
        if (handle != 0L) {
            runCatching { native.nativeStop(handle) }
                .onFailure { logs.error("cloudflare", "Native tunnel stop failed: ${it.message}") }
        }
        mutableState.value = TunnelState.Stopped
        logs.info("cloudflare", "Native Quick Tunnel stopped")
    }
}
