package com.example.serverhost.service

import com.example.serverhost.tunnel.TunnelState
import com.serverhost.core.logging.ServerLogEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class HostStatus { STOPPED, STARTING, RUNNING, ERROR }

object ServerHostRuntime {
    private val mutableHostStatus = MutableStateFlow(HostStatus.STOPPED)
    val hostStatus = mutableHostStatus.asStateFlow()

    private val mutableTunnelState = MutableStateFlow<TunnelState>(TunnelState.Stopped)
    val tunnelState = mutableTunnelState.asStateFlow()

    private val mutableLogs = MutableStateFlow<List<ServerLogEntry>>(emptyList())
    val logs = mutableLogs.asStateFlow()

    private val mutableAiStatus = MutableStateFlow("Ожидание запуска хоста")
    val aiStatus = mutableAiStatus.asStateFlow()

    fun setAiStatus(status: String) {
        mutableAiStatus.value = status
    }

    @Volatile var localPort: Int = ServerHostServiceContract.DEFAULT_PORT
        private set

    fun setHostStatus(status: HostStatus, port: Int = localPort) {
        localPort = port
        mutableHostStatus.value = status
    }

    fun setTunnelState(state: TunnelState) {
        mutableTunnelState.value = state
    }

    fun appendLog(entry: ServerLogEntry) {
        mutableLogs.value = (mutableLogs.value + entry).takeLast(250)
    }
}
