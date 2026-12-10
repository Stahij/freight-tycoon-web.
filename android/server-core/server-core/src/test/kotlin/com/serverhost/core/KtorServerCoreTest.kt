package com.serverhost.core

import com.serverhost.core.logging.ServerLogBus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL
import java.nio.file.Files
import java.util.concurrent.TimeUnit

class KtorServerCoreTest {
    @Test
    fun servesWebRootIndexAndHealthEndpoint() {
        val webRoot = Files.createTempDirectory("serverhost-webroot")
        val expectedHtml = "<!doctype html><title>ServerHost smoke test</title>"
        Files.writeString(webRoot.resolve("index.html"), expectedHtml)

        val port = ServerSocket(0).use { it.localPort }
        val server = KtorServerCore(
            config = ServerHostConfig(
                host = "127.0.0.1",
                port = port,
                webRoot = webRoot
            ),
            logs = ServerLogBus()
        )

        try {
            assertTrue("Server should start", server.start())

            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            var lastFailure: Exception? = null
            var pageResponse: Pair<Int, String>? = null

            while (System.nanoTime() < deadline && pageResponse == null) {
                try {
                    pageResponse = get("http://127.0.0.1:$port/")
                } catch (exception: Exception) {
                    lastFailure = exception
                    Thread.sleep(100)
                }
            }

            assertTrue(
                "HTTP server did not become ready: ${lastFailure?.message}",
                pageResponse != null
            )
            assertEquals(200, pageResponse!!.first)
            assertEquals(expectedHtml, pageResponse!!.second)

            val health = get("http://127.0.0.1:$port/api/health/live")
            assertEquals(200, health.first)
            assertTrue(health.second.contains("\"status\":\"ok\""))
        } finally {
            server.stop()
            webRoot.toFile().deleteRecursively()
        }
    }

    private fun get(url: String): Pair<Int, String> {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 1_000
        connection.readTimeout = 2_000
        connection.requestMethod = "GET"
        return try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream
            else connection.errorStream
            status to stream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
