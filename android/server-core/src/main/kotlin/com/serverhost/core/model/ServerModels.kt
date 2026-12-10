package com.serverhost.core.model

import kotlinx.serialization.Serializable

@Serializable
data class HealthResponse(
    val status: String,
    val service: String,
    val timestamp: String
)

@Serializable
data class ServerStatusResponse(
    val status: String,
    val host: String,
    val port: Int,
    val activeWebSocketConnections: Int,
    val activeRooms: Int
)

@Serializable
data class RoomSummary(
    val roomId: String,
    val connections: Int
)

@Serializable
data class RoomListResponse(
    val rooms: List<RoomSummary>,
    val totalConnections: Int
)

@Serializable
data class RoomMessage(
    val type: String,
    val roomId: String,
    val playerId: String,
    val payload: String,
    val sentAt: Long
)

@Serializable
data class ApiError(
    val error: String,
    val message: String
)
