package com.example.serverhost.tunnel

import android.os.Build
import com.serverhost.core.logging.ServerLogBus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

sealed interface TunnelState {
    data object Stopped : TunnelState
    data object Downloading : TunnelState
    data object Starting : TunnelState
    data class Connected(val publicUrl: String) : TunnelState
    data class Failed(val reason: String) : TunnelState
}

class CloudflareTunnelManager(
    private val filesDirectory: File,
    private val logs: ServerLogBus
) {
    companion object {
        private const val RELEASE_API =
            "https://api.github.com/repos/cloudflare/cloudflared/releases/latest"
        private const val CONNECT_TIMEOUT_MS = 20_000
        private const val READ_TIMEOUT_MS = 60_000
        private const val START_TIMEOUT_MS = 90_000L
    }

    private val mutableState = MutableStateFlow<TunnelState>(TunnelState.Stopped)
    val state: StateFlow<TunnelState> = mutableState.asStateFlow()

    @Volatile
    private var process: Process? = null

    @Volatile
    private var readerThread: Thread? = null

    private val stopping = AtomicBoolean(false)

    suspend fun start(localPort: Int): String = withContext(Dispatchers.IO) {
        require(localPort in 1..65_535) { "Invalid local server port." }

        if (process?.isAlive == true) {
            val current = mutableState.value
            if (current is TunnelState.Connected) return@withContext current.publicUrl
            throw IllegalStateException("Cloudflare Tunnel is already starting.")
        }

        stopping.set(false)
        mutableState.value = TunnelState.Downloading

        try {
            val binary = ensureBinary()
            mutableState.value = TunnelState.Starting
            logs.info("cloudflare", "Starting temporary HTTPS tunnel for port $localPort")

            val startedUrl = CompletableDeferred<String>()
            val command = listOf(
                binary.absolutePath,
                "tunnel",
                "--no-autoupdate",
                "--url",
                "http://127.0.0.1:$localPort"
            )

            val child = ProcessBuilder(command)
                .redirectErrorStream(true)
                .start()

            process = child

            val thread = Thread({
                try {
                    BufferedReader(InputStreamReader(child.inputStream)).use { reader ->
                        while (!stopping.get()) {
                            val line = reader.readLine() ?: break
                            logs.info("cloudflare", line.take(1_000))

                            val match = Regex(
                                "https://[a-zA-Z0-9-]+\\.trycloudflare\\.com"
                            ).find(line)

                            if (match != null && !startedUrl.isCompleted) {
                                startedUrl.complete(match.value)
                            }
                        }
                    }

                    if (!startedUrl.isCompleted && !stopping.get()) {
                        startedUrl.completeExceptionally(
                            IllegalStateException(
                                "cloudflared exited before publishing a tunnel URL."
                            )
                        )
                    }
                } catch (exception: Exception) {
                    if (!startedUrl.isCompleted && !stopping.get()) {
                        startedUrl.completeExceptionally(exception)
                    }
                }
            }, "cloudflared-output").apply {
                isDaemon = true
                start()
            }

            readerThread = thread

            val publicUrl = try {
                withTimeout(START_TIMEOUT_MS) { startedUrl.await() }
            } catch (timeout: TimeoutCancellationException) {
                throw IllegalStateException(
                    "Timed out waiting for Cloudflare HTTPS URL. Check cloudflared output."
                )
            }

            mutableState.value = TunnelState.Connected(publicUrl)
            logs.info("cloudflare", "Temporary tunnel connected: $publicUrl")
            publicUrl
        } catch (cancelled: CancellationException) {
            stopProcess()
            mutableState.value = TunnelState.Stopped
            throw cancelled
        } catch (exception: Exception) {
            stopProcess()
            val reason = exception.message ?: exception::class.simpleName ?: "Unknown error"
            mutableState.value = TunnelState.Failed(reason)
            logs.error("cloudflare", "Tunnel start failed: $reason")
            throw exception
        }
    }

    suspend fun stop() = withContext(Dispatchers.IO) {
        stopImmediately()
    }

    fun stopImmediately() {
        stopping.set(true)
        stopProcess()
        mutableState.value = TunnelState.Stopped
        logs.info("cloudflare", "Tunnel stopped")
    }

    private fun ensureBinary(): File {
        val architecture = selectAssetArchitecture()
        val directory = File(filesDirectory, "bin")
        if (!directory.exists() && !directory.mkdirs()) {
            throw IllegalStateException("Cannot create cloudflared binary directory.")
        }

        val binary = File(directory, "cloudflared")
        if (binary.exists() && binary.canExecute() && binary.length() > 1_000_000L) {
            return binary
        }

        val release = fetchLatestRelease()
        val assetName = "cloudflared-linux-$architecture"
        val asset = release.getJSONArray("assets")
            .let { assets ->
                (0 until assets.length())
                    .map { assets.getJSONObject(it) }
                    .firstOrNull { it.optString("name") == assetName }
            } ?: throw IllegalStateException(
                "Official Cloudflare release does not contain $assetName."
            )

        val downloadUrl = asset.getString("browser_download_url")
        val expectedDigest = asset.optString("digest")
            .takeIf { it.startsWith("sha256:") }
            ?.removePrefix("sha256:")

        val temporary = File(directory, "cloudflared.download")
        downloadFile(downloadUrl, temporary)

        if (expectedDigest != null) {
            val actualDigest = sha256(temporary)
            if (!actualDigest.equals(expectedDigest, ignoreCase = true)) {
                temporary.delete()
                throw SecurityException("cloudflared SHA-256 verification failed.")
            }
        }

        if (binary.exists() && !binary.delete()) {
            temporary.delete()
            throw IllegalStateException("Cannot replace old cloudflared binary.")
        }

        if (!temporary.renameTo(binary)) {
            temporary.copyTo(binary, overwrite = true)
            temporary.delete()
        }

        if (!binary.setExecutable(true, true)) {
            throw IllegalStateException("Cannot mark cloudflared as executable.")
        }

        logs.info(
            "cloudflare",
            "Downloaded official cloudflared release ${release.optString("tag_name")} for $architecture"
        )

        verifyExecutable(binary)
        return binary
    }

    private fun selectAssetArchitecture(): String {
        val supported = Build.SUPPORTED_ABIS.toList()
        return when {
            supported.any { it == "arm64-v8a" } -> "arm64"
            supported.any { it == "armeabi-v7a" } -> "arm"
            else -> throw IllegalStateException(
                "Unsupported Android CPU ABI: ${supported.joinToString()}"
            )
        }
    }

    private fun fetchLatestRelease(): JSONObject {
        val connection = (URL(RELEASE_API).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "ServerHost-Android")
        }

        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream
            else connection.errorStream

            val body = stream.bufferedReader().use { it.readText() }
            if (code !in 200..299) {
                throw IllegalStateException("GitHub Releases API returned HTTP $code.")
            }
            return JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }

    private fun downloadFile(url: String, destination: File) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ServerHost-Android")
        }

        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("cloudflared download returned HTTP $code.")
            }

            connection.inputStream.use { input ->
                destination.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > 150L * 1024L * 1024L) {
                            throw IllegalStateException("cloudflared download exceeds 150 MB.")
                        }
                        output.write(buffer, 0, count)
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun verifyExecutable(binary: File) {
        val process = ProcessBuilder(binary.absolutePath, "--version")
            .redirectErrorStream(true)
            .start()

        val output = process.inputStream.bufferedReader().use { it.readText() }
        val exitCode = process.waitFor()

        if (exitCode != 0) {
            throw IllegalStateException(
                "cloudflared cannot execute on this Android build (exit $exitCode): ${output.take(500)}"
            )
        }

        logs.info("cloudflare", "Binary compatibility check passed: ${output.trim().take(200)}")
    }

    private fun stopProcess() {
        val child = process
        process = null

        if (child != null && child.isAlive) {
            child.destroy()
            if (!child.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)) {
                child.destroyForcibly()
                child.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)
            }
        }

        readerThread?.interrupt()
        readerThread = null
    }
}
