package com.example.serverhost.ai

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

object LocalModelRepository {
    const val MODEL_LABEL = "Qwen3 0.6B · Q4_K_M"
    const val MODEL_BYTES_APPROX = 484_000_000L
    private const val MIN_MODEL_BYTES = 300L * 1024L * 1024L
    private const val MAX_MODEL_BYTES = 800L * 1024L * 1024L
    private const val MODEL_FILE = "qwen3-0.6b-q4_k_m.gguf"
    private const val MODEL_URL =
        "https://huggingface.co/bartowski/Qwen_Qwen3-0.6B-GGUF/resolve/main/Qwen_Qwen3-0.6B-Q4_K_M.gguf?download=true"

    fun modelFile(context: Context): File = File(File(context.filesDir, "models"), MODEL_FILE)
    fun isInstalled(context: Context): Boolean {
        val file = modelFile(context)
        return file.isFile && file.length() >= MIN_MODEL_BYTES
    }

    suspend fun download(context: Context, onProgress: suspend (Long, Long) -> Unit): File =
        withContext(Dispatchers.IO) {
            val directory = File(context.filesDir, "models")
            if (!directory.exists() && !directory.mkdirs()) throw IllegalStateException("Не удалось создать папку моделей.")
            val destination = modelFile(context)
            val temporary = File(directory, "$MODEL_FILE.part")
            val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 20_000
                readTimeout = 45_000
                requestMethod = "GET"
                setRequestProperty("User-Agent", "ServerHost-Android/0.3.0")
            }
            try {
                connection.connect()
                if (connection.responseCode !in 200..299) {
                    throw IllegalStateException("Загрузка модели: HTTP ${connection.responseCode}.")
                }
                val total = connection.contentLengthLong
                if (total > MAX_MODEL_BYTES) throw IllegalStateException("Размер модели превышает 800 МБ.")
                var downloaded = 0L
                BufferedInputStream(connection.inputStream).use { input ->
                    FileOutputStream(temporary).use { output ->
                        val buffer = ByteArray(256 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            downloaded += n
                            if (downloaded > MAX_MODEL_BYTES) throw IllegalStateException("Загрузка превысила лимит 800 МБ.")
                            output.write(buffer, 0, n)
                            if (total > 0) onProgress(downloaded, total)
                        }
                        output.fd.sync()
                    }
                }
                if (downloaded < MIN_MODEL_BYTES || (total > 0 && downloaded != total)) {
                    throw IllegalStateException("Файл модели неполный: загружено $downloaded байт.")
                }
                val magic = ByteArray(4)
                temporary.inputStream().use { if (it.read(magic) != 4) error("Пустой файл модели.") }
                if (!magic.contentEquals(byteArrayOf(71, 71, 85, 70))) {
                    throw IllegalStateException("Файл не прошёл проверку формата GGUF.")
                }
                if (destination.exists() && !destination.delete()) throw IllegalStateException("Не удалось заменить старую модель.")
                if (!temporary.renameTo(destination)) throw IllegalStateException("Не удалось сохранить модель.")
                destination
            } catch (error: Throwable) {
                temporary.delete()
                throw error
            } finally {
                connection.disconnect()
            }
        }

    suspend fun delete(context: Context) = withContext(Dispatchers.IO) {
        val file = modelFile(context)
        if (file.exists() && !file.delete()) throw IllegalStateException("Не удалось удалить файл модели.")
    }
}
