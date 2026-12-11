package com.example.serverhost.ai

import android.content.Context
import com.example.serverhost.telemetry.DeviceTelemetry
import com.serverhost.core.logging.ServerLogBus
import com.serverhost.core.monitoring.HostHealthAnalyzer
import com.serverhost.core.monitoring.HostMetrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Always-on local supervisor. A future LLM provider may enrich incident explanations,
 * but it must never replace deterministic safety checks.
 */
class HostAiSupervisor(
    context: Context,
    private val logs: ServerLogBus,
    private val publishStatus: (String) -> Unit,
    private val serverRunning: () -> Boolean
) {
    private val telemetry = DeviceTelemetry(context.applicationContext)
    private val analyzer = HostHealthAnalyzer()
    private var monitorJob: Job? = null

    fun start(scope: CoroutineScope) {
        if (monitorJob?.isActive == true) return
        monitorJob = scope.launch(Dispatchers.IO) {
            logs.info("ai-supervisor", "Локальный мониторинг запущен; интервал 15 секунд")
            publishStatus("Активен · локальный мониторинг")
            val activeFindings = mutableSetOf<String>()
            var previousCpuTimeMs: Long? = null
            var previousUptimeMs: Long? = null
            var highCpuSamples = 0
            try {
                while (currentCoroutineContext().isActive) {
                    val snapshot = withContext(Dispatchers.IO) { telemetry.snapshot() }
                    val previousCpu = previousCpuTimeMs
                    val previousUptime = previousUptimeMs
                    val cpuPercent = if (previousCpu != null && previousUptime != null) {
                        val cpuDelta = (snapshot.processCpuTimeMs - previousCpu).coerceAtLeast(0L)
                        val timeDelta = (snapshot.deviceUptimeMs - previousUptime).coerceAtLeast(1L)
                        ((cpuDelta.toDouble() / timeDelta.toDouble()) * 100.0).coerceIn(0.0, 100.0)
                    } else 0.0
                    previousCpuTimeMs = snapshot.processCpuTimeMs
                    previousUptimeMs = snapshot.deviceUptimeMs
                    highCpuSamples = if (cpuPercent >= 90.0) highCpuSamples + 1 else 0
                    val effectiveCpu = if (highCpuSamples >= 3) cpuPercent else 0.0

                    val findings = analyzer.evaluate(
                        HostMetrics(
                            capturedAtEpochMs = snapshot.capturedAtEpochMs,
                            availableMemoryMb = snapshot.systemMemoryAvailableMb,
                            totalMemoryMb = snapshot.systemMemoryTotalMb,
                            appMemoryUsedMb = snapshot.appMemoryUsedMb,
                            appMemoryMaximumMb = snapshot.appMemoryMaximumMb,
                            freeStorageMb = snapshot.internalStorageFreeMb,
                            totalStorageMb = snapshot.internalStorageTotalMb,
                            processCpuPercent = effectiveCpu,
                            serverRunning = serverRunning(),
                            tunnelConnected = false
                        )
                    )
                    val currentCodes = findings.map { it.code }.toSet()
                    findings.filter { it.code !in activeFindings }.forEach { finding ->
                        val message = "${finding.message} Рекомендация: ${finding.recommendedAction}"
                        if (finding.severity.name == "CRITICAL") {
                            logs.error("ai-supervisor", message)
                        } else {
                            logs.warn("ai-supervisor", message)
                        }
                    }
                    (activeFindings - currentCodes).forEach { code ->
                        logs.info("ai-supervisor", "Проблема устранена: $code")
                    }
                    activeFindings.clear()
                    activeFindings.addAll(currentCodes)
                    publishStatus(
                        if (findings.isEmpty()) "Активен · угроз не обнаружено"
                        else "Внимание · ${findings.size} предупреждений: ${findings.first().message}"
                    )
                    delay(15_000L)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (exception: Exception) {
                logs.error("ai-supervisor", "Ошибка мониторинга: ${exception.message ?: exception::class.simpleName}")
                publishStatus("Ошибка мониторинга")
            }
        }
    }

    fun stop() {
        monitorJob?.cancel()
        monitorJob = null
        publishStatus("Остановлен")
    }
}
