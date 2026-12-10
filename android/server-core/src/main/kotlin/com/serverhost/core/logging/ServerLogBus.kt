package com.serverhost.core.logging

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.time.Instant

enum class ServerLogLevel {
    INFO,
    WARN,
    ERROR,
    WS
}

data class ServerLogEntry(
    val timestamp: String,
    val level: ServerLogLevel,
    val source: String,
    val message: String
)

class ServerLogBus(
    extraBufferCapacity: Int = 256
) {
    private val mutableEvents = MutableSharedFlow<ServerLogEntry>(
        replay = 0,
        extraBufferCapacity = extraBufferCapacity,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    val events: SharedFlow<ServerLogEntry> = mutableEvents.asSharedFlow()

    fun log(
        level: ServerLogLevel,
        source: String,
        message: String
    ) {
        mutableEvents.tryEmit(
            ServerLogEntry(
                timestamp = Instant.now().toString(),
                level = level,
                source = source,
                message = message.take(2_000)
            )
        )
    }

    fun info(source: String, message: String) =
        log(ServerLogLevel.INFO, source, message)

    fun warn(source: String, message: String) =
        log(ServerLogLevel.WARN, source, message)

    fun error(source: String, message: String) =
        log(ServerLogLevel.ERROR, source, message)

    fun websocket(message: String) =
        log(ServerLogLevel.WS, "websocket", message)
}
