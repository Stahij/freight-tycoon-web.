package com.example.serverhost.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.serverhost.ai.HostAiSupervisor
import com.example.serverhost.tunnel.CloudflareTunnelManager
import com.example.serverhost.tunnel.TunnelState
import com.serverhost.core.KtorServerCore
import com.serverhost.core.ServerHostConfig
import com.serverhost.core.logging.ServerLogBus
import com.serverhost.core.telegram.TelegramBotClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

class ServerHostService : Service() {

    companion object {
        const val ACTION_START = "com.example.serverhost.action.START"
        const val ACTION_STOP = "com.example.serverhost.action.STOP"
        const val ACTION_START_TUNNEL = "com.example.serverhost.action.START_TUNNEL"
        const val ACTION_STOP_TUNNEL = "com.example.serverhost.action.STOP_TUNNEL"

        const val EXTRA_PORT = "server_port"

        private const val CHANNEL_ID = "serverhost_service"
        private const val NOTIFICATION_ID = 4101
        private const val DEFAULT_PORT = 8080

        fun start(context: Context, port: Int = DEFAULT_PORT) {
            val intent = Intent(context, ServerHostService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_PORT, port)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, ServerHostService::class.java).apply {
                    action = ACTION_STOP
                }
            )
        }

        fun startTunnel(context: Context) {
            context.startService(
                Intent(context, ServerHostService::class.java).apply {
                    action = ACTION_START_TUNNEL
                }
            )
        }

        fun stopTunnel(context: Context) {
            context.startService(
                Intent(context, ServerHostService::class.java).apply {
                    action = ACTION_STOP_TUNNEL
                }
            )
        }
    }

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(serviceJob + Dispatchers.IO)
    private val lifecycleMutex = Mutex()

    private lateinit var logs: ServerLogBus
    private var server: KtorServerCore? = null
    private var bot: TelegramBotClient? = null
    private var tunnel: CloudflareTunnelManager? = null
    private var aiSupervisor: HostAiSupervisor? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var currentPort: Int = DEFAULT_PORT

    override fun onCreate() {
        super.onCreate()
        logs = ServerLogBus()
        serviceScope.launch {
            logs.events.collect { ServerHostRuntime.appendLog(it) }
        }
        tunnel = CloudflareTunnelManager(applicationContext, filesDir, logs)
        aiSupervisor = HostAiSupervisor(
            context = applicationContext,
            logs = logs,
            publishStatus = ServerHostRuntime::setAiStatus,
            serverRunning = { server?.isRunning() == true },
            tunnelConnected = { tunnel?.state?.value is TunnelState.Connected }
        )
        createNotificationChannel()
        observeTunnelState()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                serviceScope.launch { lifecycleMutex.withLock { shutdownServer() } }
                return START_NOT_STICKY
            }

            ACTION_START_TUNNEL -> {
                serviceScope.launch { lifecycleMutex.withLock { startTunnelInternal() } }
                return START_STICKY
            }

            ACTION_STOP_TUNNEL -> {
                serviceScope.launch { lifecycleMutex.withLock { tunnel?.stop() } }
                return START_STICKY
            }

            ACTION_START, null -> {
                val requestedPort = intent?.getIntExtra(EXTRA_PORT, DEFAULT_PORT) ?: DEFAULT_PORT
                try {
                    enterForeground()
                } catch (exception: Exception) {
                    logs.error("service", "Cannot enter foreground: ${exception.message}")
                    ServerHostRuntime.setHostStatus(HostStatus.ERROR, requestedPort)
                    stopSelf()
                    return START_NOT_STICKY
                }

                serviceScope.launch {
                    lifecycleMutex.withLock {
                        if (server?.isRunning() == true) {
                            if (currentPort != requestedPort) {
                                logs.warn("service", "Port change requested while server is running; keeping port $currentPort")
                            }
                            ServerHostRuntime.setHostStatus(HostStatus.RUNNING, currentPort)
                            aiSupervisor?.start(serviceScope)
                        } else {
                            currentPort = requestedPort
                            startServerInternal()
                        }
                    }
                }
                return START_STICKY
            }

            else -> return START_NOT_STICKY
        }
    }

    private suspend fun startServerInternal() {
        if (server?.isRunning() == true) {
            logs.warn("service", "Server start ignored: already running on port $currentPort")
            ServerHostRuntime.setHostStatus(HostStatus.RUNNING, currentPort)
            return
        }

        ServerHostRuntime.setHostStatus(HostStatus.STARTING, currentPort)
        acquireLocks()
        var candidateBot: TelegramBotClient? = null

        try {
            val preferences = getSharedPreferences("serverhost_config", MODE_PRIVATE)
            val token = preferences.getString("telegram_bot_token", null)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }

            val webhookSecret = preferences.getString("telegram_webhook_secret", null)
                ?.takeIf { it.isNotBlank() }

            candidateBot = token?.let {
                TelegramBotClient(
                    token = it,
                    logs = logs,
                    onUpdate = { update ->
                        logs.info("telegram", "Update received: ${update.keys.asSequence().joinToString()}")
                    }
                )
            }

            val core = KtorServerCore(
                config = ServerHostConfig(
                    host = "0.0.0.0",
                    port = currentPort,
                    webRoot = File(filesDir, "www").toPath(),
                    telegramWebhookSecret = webhookSecret
                ),
                logs = logs,
                telegramBot = candidateBot
            )

            if (!core.start()) {
                candidateBot?.close()
                releaseLocks()
                ServerHostRuntime.setHostStatus(HostStatus.ERROR, currentPort)
                return
            }

            bot = candidateBot
            server = core
            ServerHostRuntime.setHostStatus(HostStatus.RUNNING, currentPort)
            candidateBot?.startLongPolling(serviceScope)
            aiSupervisor?.start(serviceScope)

            updateNotification("Server running on port $currentPort")

            if (preferences.getBoolean("auto_start_tunnel", false)) {
                startTunnelInternal()
            }
        } catch (exception: Exception) {
            logs.error(
                "service",
                "Server startup failed: ${exception.message ?: exception::class.simpleName}"
            )
            candidateBot?.close()
            bot = null
            server?.stop()
            server = null
            releaseLocks()
            ServerHostRuntime.setHostStatus(HostStatus.ERROR, currentPort)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private suspend fun startTunnelInternal() {
        if (server?.isRunning() != true) {
            logs.warn("cloudflare", "Start the local server before starting a tunnel")
            return
        }

        try {
            tunnel?.start(currentPort)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            logs.error("cloudflare", exception.message ?: "Tunnel failed")
            updateNotification("Server running; tunnel unavailable")
        }
    }

    private suspend fun shutdownServer() {
        try {
            aiSupervisor?.stop()
            tunnel?.stop()
            bot?.close()
            bot = null
            server?.stop()
            server = null
            logs.info("service", "Server service stopped")
            ServerHostRuntime.setHostStatus(HostStatus.STOPPED, currentPort)
        } finally {
            releaseLocks()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun enterForeground() {
        val notification = buildNotification("Starting local server…")
        val serviceType = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            else -> 0
        }

        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            serviceType
        )
    }

    private fun buildNotification(message: String): Notification {
        val stopIntent = Intent(this, ServerHostService::class.java).apply {
            action = ACTION_STOP
        }

        val stopPendingIntent = PendingIntent.getService(
            this,
            4102,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle("ServerHost")
            .setContentText(message)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(
                android.R.drawable.ic_media_pause,
                "Emergency stop",
                stopPendingIntent
            )
            .build()
    }

    private fun updateNotification(message: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(message))
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "ServerHost background server",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps the local hosting server running"
                setShowBadge(false)
            }

            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }
    }

    private fun acquireLocks() {
        if (wakeLock?.isHeld != true) {
            val powerManager = getSystemService(PowerManager::class.java)
            wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "ServerHost::CpuWakeLock"
            ).apply {
                setReferenceCounted(false)
                acquire()
            }
        }

        if (wifiLock?.isHeld != true) {
            val wifiManager = applicationContext
                .getSystemService(Context.WIFI_SERVICE) as WifiManager

            @Suppress("DEPRECATION")
            wifiLock = wifiManager.createWifiLock(
                WifiManager.WIFI_MODE_FULL_HIGH_PERF,
                "ServerHost::WifiWakeLock"
            ).apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseLocks() {
        runCatching {
            wakeLock?.takeIf { it.isHeld }?.release()
        }
        wakeLock = null

        runCatching {
            wifiLock?.takeIf { it.isHeld }?.release()
        }
        wifiLock = null
    }

    private fun observeTunnelState() {
        serviceScope.launch {
            tunnel?.state?.collect { state ->
                ServerHostRuntime.setTunnelState(state)
                when (state) {
                    is TunnelState.Connected ->
                        updateNotification("HTTPS tunnel active")
                    is TunnelState.Downloading ->
                        updateNotification("Downloading cloudflared…")
                    is TunnelState.Starting ->
                        updateNotification("Connecting Cloudflare Tunnel…")
                    is TunnelState.Failed ->
                        updateNotification("Tunnel error")
                    TunnelState.Stopped -> Unit
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        runCatching { aiSupervisor?.stop() }
        runCatching { tunnel?.stopImmediately() }
        runCatching { bot?.close() }
        bot = null
        runCatching { server?.stop() }
        server = null
        ServerHostRuntime.setHostStatus(HostStatus.STOPPED, currentPort)
        releaseLocks()
        serviceScope.cancel()
        super.onDestroy()
    }
}
