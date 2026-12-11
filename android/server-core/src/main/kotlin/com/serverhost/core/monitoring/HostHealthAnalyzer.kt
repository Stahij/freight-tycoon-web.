package com.serverhost.core.monitoring

/** Privacy-preserving measurements collected locally by ServerHost. */
data class HostMetrics(
    val capturedAtEpochMs: Long,
    val availableMemoryMb: Long,
    val totalMemoryMb: Long,
    val appMemoryUsedMb: Long,
    val appMemoryMaximumMb: Long,
    val freeStorageMb: Long,
    val totalStorageMb: Long,
    val processCpuPercent: Double,
    val serverRunning: Boolean,
    val tunnelConnected: Boolean
)

enum class FindingSeverity { INFO, WARNING, CRITICAL }

data class HostFinding(
    val code: String,
    val severity: FindingSeverity,
    val message: String,
    val recommendedAction: String
)

/** Deterministic safety layer; it works without internet or a configured LLM. */
class HostHealthAnalyzer(
    private val lowMemoryPercent: Double = 10.0,
    private val lowStoragePercent: Double = 5.0,
    private val lowStorageFloorMb: Long = 512,
    private val highAppMemoryPercent: Double = 85.0,
    private val highCpuPercent: Double = 90.0
) {
    fun evaluate(metrics: HostMetrics): List<HostFinding> = buildList {
        val memoryPercent = percent(metrics.availableMemoryMb, metrics.totalMemoryMb)
        if (memoryPercent != null && memoryPercent < lowMemoryPercent) {
            add(HostFinding(
                code = "system_memory_low",
                severity = if (memoryPercent < 5.0) FindingSeverity.CRITICAL else FindingSeverity.WARNING,
                message = "Свободная оперативная память ${memoryPercent.toInt()}%.",
                recommendedAction = "Остановить ненужные проекты и снизить параллельную нагрузку."
            ))
        }
        val storagePercent = percent(metrics.freeStorageMb, metrics.totalStorageMb)
        if (metrics.freeStorageMb < lowStorageFloorMb ||
            (storagePercent != null && storagePercent < lowStoragePercent)
        ) {
            add(HostFinding(
                code = "storage_low",
                severity = if (metrics.freeStorageMb < 128) FindingSeverity.CRITICAL else FindingSeverity.WARNING,
                message = "Мало свободного места: ${metrics.freeStorageMb} МБ.",
                recommendedAction = "Проверить журналы, архивы и резервные копии; освободить место."
            ))
        }
        val appMemoryPercent = percent(metrics.appMemoryUsedMb, metrics.appMemoryMaximumMb)
        if (appMemoryPercent != null && appMemoryPercent >= highAppMemoryPercent) {
            add(HostFinding(
                code = "app_memory_high",
                severity = FindingSeverity.WARNING,
                message = "Приложение использует ${appMemoryPercent.toInt()}% доступной ему памяти.",
                recommendedAction = "Проверить потребление памяти проектами и ограничить тяжёлые процессы."
            ))
        }
        if (metrics.processCpuPercent >= highCpuPercent) {
            add(HostFinding(
                code = "process_cpu_high",
                severity = FindingSeverity.WARNING,
                message = "Высокая загрузка CPU процессом ServerHost: ${metrics.processCpuPercent.toInt()}%.",
                recommendedAction = "Проверить активные процессы и последние ошибки в журнале."
            ))
        }
        if (!metrics.serverRunning) {
            add(HostFinding(
                code = "server_not_running",
                severity = FindingSeverity.CRITICAL,
                message = "Основной сервер не работает.",
                recommendedAction = "Проверить причину остановки и запустить сервер после устранения ошибки."
            ))
        }
    }

    private fun percent(part: Long, total: Long): Double? =
        if (total <= 0L) null else (part.toDouble() / total.toDouble()) * 100.0
}
