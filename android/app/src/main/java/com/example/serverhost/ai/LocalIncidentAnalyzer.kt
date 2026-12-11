package com.example.serverhost.ai

import android.content.Context
import com.serverhost.core.monitoring.HostFinding
import com.serverhost.core.monitoring.HostMetrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

object LocalIncidentAnalyzer {
    suspend fun analyze(context: Context, finding: HostFinding, incidentSummary: String, metrics: HostMetrics): String? {
        if (!LocalModelRepository.isInstalled(context)) return null
        if (!LocalLlmNative.isAvailable()) throw IllegalStateException("Нативный движок llama.cpp не найден в APK.")
        return runInference(context, buildPrompt(finding, incidentSummary, metrics))
    }

    suspend fun chat(context: Context, userMessage: String): String {
        require(userMessage.isNotBlank()) { "Сообщение пустое." }
        val safeMessage = userMessage.trim().take(1200)
        if (!LocalModelRepository.isInstalled(context)) {
            throw IllegalStateException("Сначала установи локальную модель Qwen3 0.6B в AI Lab или настройках.")
        }
        if (!LocalLlmNative.isAvailable()) throw IllegalStateException("Нативный движок llama.cpp не найден в APK.")
        val prompt = """<|im_start|>system
Ты — локальный технический помощник Android-хостинга ServerHost. Отвечай по-русски, понятно и предметно. Не выдумывай состояние сервера и не утверждай, что видишь текущие метрики, если они не переданы. Ты не имеешь доступа к инструментам, файлам, сети или управлению приложением. Не проси секреты и токены. Для опасных операций предупреждай о рисках. /no_think<|im_end|>
<|im_start|>user
$safeMessage<|im_end|>
<|im_start|>assistant
"""
        return runInference(context, prompt).ifBlank { "Модель не вернула текст. Попробуй сформулировать запрос короче." }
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
        return runInference(context, prompt)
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
