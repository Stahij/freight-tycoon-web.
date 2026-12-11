package com.example.serverhost.ai

import android.content.Context
import com.serverhost.core.monitoring.HostFinding
import com.serverhost.core.monitoring.HostMetrics
import com.example.serverhost.telemetry.DeviceTelemetrySnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

object LocalIncidentAnalyzer {
    suspend fun analyze(context: Context, finding: HostFinding, incidentSummary: String, metrics: HostMetrics): String? {
        if (!LocalModelRepository.isInstalled(context)) return null
        if (!LocalLlmNative.isAvailable()) throw IllegalStateException("Нативный движок llama.cpp не найден в APK.")
        return sanitizeOutput(runInference(context, buildPrompt(finding, incidentSummary, metrics))).takeIf { it.isNotBlank() }
    }

    suspend fun chat(context: Context, userMessage: String, telemetry: DeviceTelemetrySnapshot, hostStatus: String, tunnelStatus: String): String {
        require(userMessage.isNotBlank()) { "Сообщение пустое." }
        val safeMessage = userMessage.trim().take(1200)
        if (!LocalModelRepository.isInstalled(context)) {
            throw IllegalStateException("Сначала установи локальную модель Qwen3 0.6B в AI Lab или настройках.")
        }
        if (!LocalLlmNative.isAvailable()) throw IllegalStateException("Нативный движок llama.cpp не найден в APK.")
        val telemetryText = String.format(
            Locale.US,
            "Хост: %s; туннель: %s; RAM системы: %d МБ свободно из %d МБ; RAM приложения: %d из %d МБ; хранилище приложения: %d МБ свободно из %d МБ; Android %s (API %d); устройство: %s.",
            hostStatus, tunnelStatus, telemetry.systemMemoryAvailableMb, telemetry.systemMemoryTotalMb,
            telemetry.appMemoryUsedMb, telemetry.appMemoryMaximumMb, telemetry.internalStorageFreeMb,
            telemetry.internalStorageTotalMb, telemetry.androidVersion, telemetry.sdkInt, telemetry.deviceModel
        )
        val prompt = """<|im_start|>system
Ты — локальный технический помощник Android-хостинга ServerHost. Отвечай по-русски, коротко и предметно. Используй факты из блока ТЕКУЩЕЕ СОСТОЯНИЕ. Не называй метрики неизвестными, если они указаны. Не выдумывай CPU, скорость сети или число запросов — этих данных может не быть. Отделяй факты от предположений. Ты не имеешь доступа к инструментам, файлам, сети или управлению приложением. Не проси секреты и токены. Не показывай внутренние рассуждения и теги think. /no_think<|im_end|>
<|im_start|>user
ТЕКУЩЕЕ СОСТОЯНИЕ:
$telemetryText

ВОПРОС:
$safeMessage<|im_end|>
<|im_start|>assistant
"""
        return sanitizeOutput(runInference(context, prompt))
            .ifBlank { "Модель не сформировала видимый ответ. Попробуй задать вопрос короче или запусти самопроверку модели." }
    }

    suspend fun selfTest(context: Context): String {
        if (!LocalModelRepository.isInstalled(context)) throw IllegalStateException("Сначала скачай локальную модель.")
        if (!LocalLlmNative.isAvailable()) throw IllegalStateException("Нативный движок llama.cpp не найден в APK.")
        val prompt = """<|im_start|>system
Ты — локальный диагност ServerHost. Отвечай по-русски, кратко и предметно. Не выдумывай факты и не предлагай опасные команды.<|im_end|>
<|im_start|>user
Проверка связи с моделью. Ответь одной фразой: локальный ИИ работает и готов анализировать состояние Android-хоста. /no_think<|im_end|>
<|im_start|>assistant
"""
        return sanitizeOutput(runInference(context, prompt))
    }

    private fun sanitizeOutput(raw: String): String {
        return raw
            .replace(Regex("(?is)<think>.*?(?:</think>|$)"), "")
            .replace(Regex("(?i)</?think>"), "")
            .replace(Regex("<\\|(?:im_start|im_end|fim_suffix|ghissue)[^>]*\\|>"), "")
            .replace(Regex("(?m)^\\s*(analysis|final)\\s*$"), "")
            .trim()
    }

    private suspend fun runInference(context: Context, prompt: String): String = withContext(Dispatchers.IO) {
        val model = LocalModelRepository.modelFile(context)
        val threads = (Runtime.getRuntime().availableProcessors() - 1).coerceIn(2, 4)
        val loadError = LocalLlmNative.nativeLoadModel(model.absolutePath, threads)
        if (!loadError.isNullOrBlank()) throw IllegalStateException(loadError)
        try {
            LocalLlmNative.nativeGenerate(prompt, 220).trim()
        } finally {
            LocalLlmNative.nativeUnloadModel()
        }
    }

    private fun buildPrompt(finding: HostFinding, incidentSummary: String, metrics: HostMetrics): String {
        val safeSummary = incidentSummary.take(900)
        val telemetry = String.format(
            Locale.US,
            "RAM свободно %d/%d MB; память приложения %d/%d MB; накопитель свободен %d/%d MB; CPU процесса %.1f%%; сервер=%s; туннель=%s.",
            metrics.availableMemoryMb, metrics.totalMemoryMb, metrics.appMemoryUsedMb, metrics.appMemoryMaximumMb,
            metrics.freeStorageMb, metrics.totalStorageMb, metrics.processCpuPercent, metrics.serverRunning, metrics.tunnelConnected
        )
        return """<|im_start|>system
Ты — локальный технический диагност Android-хостинга ServerHost. Анализируй только переданные факты. Отвечай по-русски. Отделяй подтверждённые причины от гипотез. Если данных мало — прямо скажи. Предложи безопасные проверочные действия, но не выдавай команды на удаление файлов, изменение конфигурации или выполнение произвольного кода. Ничего не выполняй. Формат: Диагноз; Уверенность (0–100%); Факты; Следующий безопасный шаг.<|im_end|>
<|im_start|>user
Событие: ${finding.code}
Серьёзность: ${finding.severity}
Описание: ${finding.message}
Локальная рекомендация: ${finding.recommendedAction}
Сводка новых событий: $safeSummary
Телеметрия: $telemetry
Проанализируй причину и следующий безопасный шаг. /no_think<|im_end|>
<|im_start|>assistant
"""
    }
}
