package com.serverhost.core.telegram

import com.serverhost.core.logging.ServerLogBus
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

class TelegramBotClient(
    private val token: String,
    private val logs: ServerLogBus,
    private val onUpdate: suspend (JsonObject) -> Unit,
    private val client: HttpClient = HttpClient(CIO)
) {
    private var pollingJob: Job? = null
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = false
    }

    init {
        require(token.isNotBlank()) {
            "Telegram bot token must not be empty."
        }
    }

    fun startLongPolling(scope: CoroutineScope): Boolean {
        if (pollingJob?.isActive == true) return false

        pollingJob = scope.launch {
            var offset: Long? = null
            var retryDelayMs = 1_000L

            logs.info("telegram", "Long polling started")

            while (isActive) {
                try {
                    val updates = getUpdates(offset)
                    for (update in updates) {
                        val updateId = update["update_id"]?.let {
                            runCatching { it.jsonPrimitive.longOrNull }.getOrNull()
                        }
                        if (updateId != null) {
                            offset = updateId + 1L
                        }
                        onUpdate(update)
                    }
                    retryDelayMs = 1_000L
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (exception: Exception) {
                    logs.error(
                        "telegram",
                        "Long polling failed: ${exception.message ?: exception::class.simpleName}"
                    )
                    delay(retryDelayMs)
                    retryDelayMs = (retryDelayMs * 2L).coerceAtMost(30_000L)
                }
            }
        }

        return true
    }

    fun stopLongPolling() {
        pollingJob?.cancel()
        pollingJob = null
        logs.info("telegram", "Long polling stopped")
    }

    suspend fun handleWebhook(update: JsonObject) {
        onUpdate(update)
        logs.info("telegram", "Webhook update processed")
    }

    suspend fun sendMessage(
        chatId: String,
        text: String,
        miniAppUrl: String? = null
    ) {
        require(chatId.isNotBlank()) { "Telegram chat ID is required." }
        require(text.isNotBlank()) { "Telegram message text is required." }

        val payload = buildJsonObject {
            put("chat_id", JsonPrimitive(chatId))
            put("text", JsonPrimitive(text.take(4_000)))

            if (!miniAppUrl.isNullOrBlank()) {
                put(
                    "reply_markup",
                    buildJsonObject {
                        put(
                            "inline_keyboard",
                            buildJsonArray {
                                add(
                                    buildJsonArray {
                                        add(
                                            buildJsonObject {
                                                put("text", JsonPrimitive("Open Mini App"))
                                                put(
                                                    "web_app",
                                                    buildJsonObject {
                                                        put("url", JsonPrimitive(miniAppUrl))
                                                    }
                                                )
                                            }
                                        )
                                    }
                                )
                            }
                        )
                    }
                )
            }
        }

        callApi("sendMessage", payload)
    }

    suspend fun setWebhook(
        webhookUrl: String,
        secretToken: String
    ) {
        require(webhookUrl.startsWith("https://")) {
            "Telegram webhook URL must use HTTPS."
        }
        require(secretToken.matches(Regex("[A-Za-z0-9_-]{1,256}"))) {
            "Telegram webhook secret must contain 1-256 allowed characters."
        }

        val payload = buildJsonObject {
            put("url", JsonPrimitive(webhookUrl))
            put("secret_token", JsonPrimitive(secretToken))
            put(
                "allowed_updates",
                buildJsonArray {
                    add(JsonPrimitive("message"))
                    add(JsonPrimitive("callback_query"))
                }
            )
        }

        callApi("setWebhook", payload)
        logs.info("telegram", "Webhook configured")
    }

    private suspend fun getUpdates(offset: Long?): List<JsonObject> {
        val payload = buildJsonObject {
            put("timeout", JsonPrimitive(25))
            put("allowed_updates", buildJsonArray {
                add(JsonPrimitive("message"))
                add(JsonPrimitive("callback_query"))
            })
            if (offset != null) put("offset", JsonPrimitive(offset))
        }

        val result = callApi("getUpdates", payload)
        return (result as? JsonArray)
            ?.map { it.jsonObject }
            .orEmpty()
    }

    private suspend fun callApi(
        method: String,
        payload: JsonObject
    ): JsonElement {
        val response = client.post(
            "https://api.telegram.org/bot$token/$method"
        ) {
            contentType(ContentType.Application.Json)
            setBody(payload.toString())
        }

        val responseText = response.bodyAsText()
        val responseJson = runCatching {
            json.parseToJsonElement(responseText).jsonObject
        }.getOrElse {
            throw IllegalStateException(
                "Telegram returned an invalid response for $method."
            )
        }

        val ok = responseJson["ok"]?.toString() == "true"
        if (response.status.value !in 200..299 || !ok) {
            val description = responseJson["description"]?.toString()
                ?.trim('"')
                ?.take(300)
                ?: "HTTP ${response.status.value}"

            throw IllegalStateException(
                "Telegram API $method failed: $description"
            )
        }

        return responseJson["result"] ?: JsonNull
    }

    fun close() {
        stopLongPolling()
        client.close()
    }
}
