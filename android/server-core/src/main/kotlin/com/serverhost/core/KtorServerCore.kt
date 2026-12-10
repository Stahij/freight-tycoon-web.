package com.serverhost.core

import com.serverhost.core.logging.ServerLogBus
import com.serverhost.core.realtime.RoomManager
import com.serverhost.core.telegram.TelegramBotClient
import io.ktor.http.ContentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.call
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.install
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.ContentTransformationException
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import io.ktor.server.request.httpMethod
import io.ktor.server.request.uri
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.http.content.default
import io.ktor.server.http.content.staticFiles
import io.ktor.server.cio.CIO
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean

data class ServerHostConfig(
    val host: String = "0.0.0.0",
    val port: Int = 8080,
    val webRoot: Path,
    val telegramWebhookSecret: String? = null
) {
    init {
        require(port in 1..65_535) {
            "Server port must be between 1 and 65535."
        }
        require(host.isNotBlank()) {
            "Server host must not be blank."
        }
    }
}

class KtorServerCore(
    private val config: ServerHostConfig,
    val logs: ServerLogBus = ServerLogBus(),
    val rooms: RoomManager = RoomManager(logs),
    private val telegramBot: TelegramBotClient? = null
) {
    private var engine: EmbeddedServer<*, *>? = null
    private val running = AtomicBoolean(false)

    @Synchronized
    fun start(): Boolean {
        if (!running.compareAndSet(false, true)) {
            logs.warn("server", "Start ignored: server is already running")
            return false
        }

        try {
            Files.createDirectories(config.webRoot)
            val indexFile = config.webRoot.resolve("index.html")

            if (Files.notExists(indexFile)) {
                Files.writeString(
                    indexFile,
                    defaultIndexHtml(),
                    Charsets.UTF_8
                )
            }

            engine = embeddedServer(
                factory = CIO,
                host = config.host,
                port = config.port
            ) {
                configureServerApplication()
            }.start(wait = false)

            logs.info(
                "server",
                "Ktor CIO listening on ${config.host}:${config.port}"
            )
            return true
        } catch (exception: Exception) {
            running.set(false)
            engine = null
            logs.error(
                "server",
                "Server start failed: ${exception.message ?: exception::class.simpleName}"
            )
            throw exception
        }
    }

    @Synchronized
    fun stop(
        gracePeriodMillis: Long = 1_000,
        timeoutMillis: Long = 3_000
    ): Boolean {
        val current = engine ?: return false

        return try {
            current.stop(
                gracePeriodMillis = gracePeriodMillis,
                timeoutMillis = timeoutMillis
            )
            engine = null
            running.set(false)
            logs.info("server", "Ktor server stopped")
            true
        } catch (exception: Exception) {
            logs.error(
                "server",
                "Server stop failed: ${exception.message ?: exception::class.simpleName}"
            )
            false
        }
    }

    fun isRunning(): Boolean = running.get()

    private fun Application.configureServerApplication() {
        install(ContentNegotiation) {
            json(
                Json {
                    prettyPrint = false
                    ignoreUnknownKeys = true
                    isLenient = false
                    encodeDefaults = true
                }
            )
        }

        install(WebSockets) {
            pingPeriodMillis = 20_000
            timeoutMillis = 30_000
            maxFrameSize = 8_192
            masking = false
        }

        install(CallLogging)

        install(StatusPages) {
            exception<BadRequestException> { call, cause ->
                logs.warn("http", "Bad request: ${cause.message ?: "invalid request"}")
                call.respond(
                    io.ktor.http.HttpStatusCode.BadRequest,
                    com.serverhost.core.model.ApiError(
                        error = "bad_request",
                        message = "The request could not be parsed."
                    )
                )
            }

            exception<ContentTransformationException> { call, cause ->
                logs.warn("http", "Invalid request body: ${cause.message ?: "invalid body"}")
                call.respond(
                    io.ktor.http.HttpStatusCode.BadRequest,
                    com.serverhost.core.model.ApiError(
                        error = "invalid_body",
                        message = "The request body is invalid."
                    )
                )
            }

            exception<Throwable> { call, cause ->
                logs.error(
                    "http",
                    "Unhandled request error: ${cause.message ?: cause::class.simpleName}"
                )
                call.respond(
                    io.ktor.http.HttpStatusCode.InternalServerError,
                    com.serverhost.core.model.ApiError(
                        error = "internal_error",
                        message = "An internal server error occurred."
                    )
                )
            }
        }

        intercept(ApplicationCallPipeline.Call) {
            logs.info(
                "http",
                "${call.request.httpMethod.value} ${call.request.uri}"
            )
            proceed()
        }

        configureServerRoutes(
            config = config,
            logs = logs,
            rooms = rooms,
            telegramBot = telegramBot
        )

        routing {
            staticFiles("/", config.webRoot.toFile()) {
                default("index.html")
            }
        }
    }

    private fun defaultIndexHtml(): String =
        """
        <!doctype html>
        <html lang="en">
        <head>
          <meta charset="utf-8">
          <meta name="viewport" content="width=device-width,initial-scale=1">
          <meta name="theme-color" content="#101827">
          <title>ServerHost</title>
          <style>
            :root { color-scheme: dark; font-family: system-ui, sans-serif; }
            body { margin: 0; min-height: 100vh; display: grid; place-items: center;
              background: #101827; color: #e5edf7; }
            main { max-width: 34rem; padding: 2rem; text-align: center; }
            .status { color: #4ade80; font-weight: 700; }
          </style>
        </head>
        <body>
          <main>
            <h1>ServerHost is online</h1>
            <p class="status">HTTP server is responding.</p>
            <p>Upload your Telegram Mini App files from the hosting dashboard.</p>
          </main>
        </body>
        </html>
        """.trimIndent()
}
