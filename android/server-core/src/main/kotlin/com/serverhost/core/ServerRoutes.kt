package com.serverhost.core

import com.serverhost.core.logging.ServerLogBus
import com.serverhost.core.model.ApiError
import com.serverhost.core.model.HealthResponse
import com.serverhost.core.model.RoomListResponse
import com.serverhost.core.model.RoomMessage
import com.serverhost.core.model.ServerStatusResponse
import com.serverhost.core.realtime.RoomManager
import com.serverhost.core.telegram.TelegramBotClient
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import io.ktor.websocket.close
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID

internal fun Application.configureServerRoutes(
    config: ServerHostConfig,
    logs: ServerLogBus,
    rooms: RoomManager,
    telegramBot: TelegramBotClient?
) {
    routing {
        get("/api/health/live") {
            call.respond(
                HealthResponse(
                    status = "ok",
                    service = "serverhost-ktor",
                    timestamp = Instant.now().toString()
                )
            )
        }

        get("/api/health/ready") {
            call.respond(
                HealthResponse(
                    status = "ready",
                    service = "serverhost-ktor",
                    timestamp = Instant.now().toString()
                )
            )
        }

        get("/api/status") {
            call.respond(
                ServerStatusResponse(
                    status = "running",
                    host = config.host,
                    port = config.port,
                    activeWebSocketConnections = rooms.connectionCount(),
                    activeRooms = rooms.roomCount()
                )
            )
        }

        get("/api/rooms") {
            call.respond(
                RoomListResponse(
                    rooms = rooms.snapshot(),
                    totalConnections = rooms.connectionCount()
                )
            )
        }

        post("/api/telegram/webhook") {
            val bot = telegramBot
            val expectedSecret = config.telegramWebhookSecret

            if (bot == null || expectedSecret.isNullOrBlank()) {
                call.respond(
                    HttpStatusCode.ServiceUnavailable,
                    ApiError(
                        error = "telegram_unavailable",
                        message = "Telegram webhook is not configured."
                    )
                )
                return@post
            }

            val suppliedSecret = call.request.headers[
                "X-Telegram-Bot-Api-Secret-Token"
            ].orEmpty()

            val matches = MessageDigest.isEqual(
                suppliedSecret.toByteArray(Charsets.UTF_8),
                expectedSecret.toByteArray(Charsets.UTF_8)
            )

            if (!matches) {
                call.respond(
                    HttpStatusCode.Unauthorized,
                    ApiError(
                        error = "invalid_webhook_secret",
                        message = "Telegram webhook secret is invalid."
                    )
                )
                return@post
            }

            try {
                val update = call.receive<JsonObject>()
                bot.handleWebhook(update)
                call.respond(mapOf("ok" to true))
            } catch (exception: Exception) {
                logs.error(
                    "telegram",
                    "Webhook processing failed: ${exception.message ?: "unknown"}"
                )
                call.respond(
                    HttpStatusCode.BadRequest,
                    ApiError(
                        error = "invalid_update",
                        message = "Telegram update could not be processed."
                    )
                )
            }
        }

        webSocket("/ws/rooms/{roomId}") {
            val roomId = call.parameters["roomId"].orEmpty()
            if (!rooms.isValidRoomId(roomId)) {
                close(
                    CloseReason(
                        CloseReason.Codes.CANNOT_ACCEPT,
                        "Invalid room ID"
                    )
                )
                return@webSocket
            }

            // Identity is server-assigned; never trust a client-supplied playerId.
            val playerId = UUID.randomUUID().toString()

            try {
                rooms.join(roomId, this)
            } catch (exception: IllegalStateException) {
                close(
                    CloseReason(
                        CloseReason.Codes.TRY_AGAIN_LATER,
                        exception.message?.take(120) ?: "Room capacity reached"
                    )
                )
                return@webSocket
            }

            try {
                send(
                    Frame.Text(
                        Json.encodeToString(
                            RoomMessage(
                                type = "connected",
                                roomId = roomId,
                                playerId = playerId,
                                payload = "connected",
                                sentAt = System.currentTimeMillis()
                            )
                        )
                    )
                )

                val messageWindow = ArrayDeque<Long>()
                for (frame in incoming) {
                    if (frame !is Frame.Text) continue

                    val now = System.currentTimeMillis()
                    while (messageWindow.isNotEmpty() &&
                        now - messageWindow.first() >= 10_000L
                    ) {
                        messageWindow.removeFirst()
                    }
                    if (messageWindow.size >= 30) {
                        close(
                            CloseReason(
                                CloseReason.Codes.VIOLATED_POLICY,
                                "Message rate limit exceeded"
                            )
                        )
                        break
                    }

                    val text = frame.readText()
                    if (text.length > 8_192) {
                        close(
                            CloseReason(
                                CloseReason.Codes.VIOLATED_POLICY,
                                "Message too large"
                            )
                        )
                        break
                    }
                    messageWindow.addLast(now)

                    val message = RoomMessage(
                        type = "message",
                        roomId = roomId,
                        playerId = playerId,
                        payload = text,
                        sentAt = System.currentTimeMillis()
                    )

                    rooms.broadcast(roomId, message)
                }
            } catch (exception: Exception) {
                logs.warn(
                    "websocket",
                    "session ended room=$roomId reason=${exception.message ?: "closed"}"
                )
            } finally {
                rooms.leave(roomId, this)
            }
        }
    }
}
