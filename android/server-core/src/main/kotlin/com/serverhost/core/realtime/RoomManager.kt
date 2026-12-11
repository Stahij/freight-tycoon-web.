package com.serverhost.core.realtime

import com.serverhost.core.logging.ServerLogBus
import com.serverhost.core.model.RoomMessage
import com.serverhost.core.model.RoomSummary
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.websocket.Frame
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap

class RoomManager(
    private val logs: ServerLogBus,
    private val json: Json = Json,
    private val maxConnections: Int = 256,
    private val maxConnectionsPerRoom: Int = 32
) {
    init {
        require(maxConnections > 0) { "Maximum connections must be positive." }
        require(maxConnectionsPerRoom > 0) { "Maximum room size must be positive." }
    }
    private val rooms =
        ConcurrentHashMap<String, MutableSet<DefaultWebSocketServerSession>>()

    @Synchronized
    fun join(
        roomId: String,
        session: DefaultWebSocketServerSession
    ): Int {
        val existing = rooms[roomId]
        val roomSize = existing?.size ?: 0
        if (roomSize >= maxConnectionsPerRoom) {
            throw IllegalStateException("Room is full.")
        }
        if (connectionCount() >= maxConnections) {
            throw IllegalStateException("Server connection limit reached.")
        }

        val members = rooms.computeIfAbsent(roomId) {
            ConcurrentHashMap.newKeySet()
        }
        members.add(session)
        val count = members.size
        logs.websocket("session joined room=$roomId members=$count")
        return count
    }

    fun leave(
        roomId: String,
        session: DefaultWebSocketServerSession
    ) {
        val members = rooms[roomId] ?: return
        members.remove(session)
        val count = members.size

        if (count == 0) {
            rooms.remove(roomId, members)
        }

        logs.websocket("session left room=$roomId members=$count")
    }

    suspend fun broadcast(
        roomId: String,
        message: RoomMessage
    ) {
        val members = rooms[roomId] ?: return
        val encoded = json.encodeToString(message)
        val failed = ArrayList<DefaultWebSocketServerSession>()

        for (session in members) {
            try {
                session.send(Frame.Text(encoded))
            } catch (exception: Exception) {
                failed.add(session)
                logs.warn(
                    "websocket",
                    "broadcast failed room=$roomId reason=${exception.message ?: "unknown"}"
                )
            }
        }

        if (failed.isNotEmpty()) {
            members.removeAll(failed.toSet())
            if (members.isEmpty()) {
                rooms.remove(roomId, members)
            }
        }
    }

    fun roomCount(): Int = rooms.size

    fun connectionCount(): Int =
        rooms.values.sumOf { it.size }

    fun snapshot(): List<RoomSummary> =
        rooms.entries
            .map { (roomId, sessions) ->
                RoomSummary(
                    roomId = roomId,
                    connections = sessions.size
                )
            }
            .sortedBy { it.roomId }

    fun isValidRoomId(value: String): Boolean =
        value.length in 1..64 &&
            value.all { it.isLetterOrDigit() || it == '-' || it == '_' }
}
