package com.example.serverhost.ai

import android.content.Context
import com.example.serverhost.telemetry.DeviceTelemetry
import com.serverhost.core.ai.AiIncidentReport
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
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/**
 * Local rules run continuously. A configured cloud model is called only for new incidents.
 * The model can diagnose and suggest; it cannot execute actions.
 */
class HostAiSupervisor(
    context: Context,
    private val logs: ServerLogBus,
    private val publishStatus: (String) -> Unit,
    private val serverRunning: () -> Boolean,
    private val tunnelConnected: () -> Boolean
) {
    private val appContext = context.applicationContext
    private val telemetry = DeviceTelemetry(appContext)
    private val analyzer = HostHealthAnalyzer()
    private val credentials = AiCredentialVault(appContext)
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
                    val isRunning = serverRunning()
                    val isTunnelConnected = tunnelConnected()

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
                            serverRunning = isRunning,
                            tunnelConnected = isTunnelConnected
                        )
                    )
                    val currentCodes = findings.map { it.code }.toSet()
                    val newFindings = findings.filter { it.code !in activeFindings }
                    newFindings.forEach { finding ->
                        val message = "${finding.message} Рекомендация: ${finding.recommendedAction}"
                        if (finding.severity.name == "CRITICAL") logs.error("ai-supervisor", message)
                        else logs.warn("ai-supervisor", message)
                    }
                    // One cloud request per sample, even when several local rules fire together.
                    val primaryFinding = newFindings.maxByOrNull { it.severity.ordinal }
                    if (primaryFinding != null) {
                        val incidentSummary = newFindings.joinToString(" | ") {
                            "${it.code}: ${it.message}"
                        }.take(1_000)
                        // Local LLM is primary; cloud is only an explicitly configured fallback.
                        scope.launch(Dispatchers.IO) {
                            val localHandled = analyzeLocally(
                                finding = primaryFinding,
                                incidentSummary = incidentSummary,
                                snapshot = snapshot,
                                cpuPercent = effectiveCpu,
                                serverRunning = isRunning,
                                tunnelConnected = isTunnelConnected
                            )
                            if (!localHandled) {
                                analyzeIncidentIfConfigured(
                                    finding = primaryFinding,
                                    incidentSummary = incidentSummary,
                                    snapshot = snapshot,
                                    cpuPercent = effectiveCpu,
                                    serverRunning = isRunning,
                                    tunnelConnected = isTunnelConnected
                                )
                            }
                        }
                    }
                    (activeFindings - currentCodes).forEach { code ->
                        logs.info("ai-supervisor", "Проблема устранена: $code")
                    }
                    activeFindings.clear()
                    activeFindings.addAll(currentCodes)
                    publishStatus(
                        when {
                            findings.isEmpty() -> "Активен · локальная проверка в норме"
                            else -> "Внимание · ${findings.size} проблем: ${findings.first().message}"
                        }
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

    private suspend fun analyzeLocally(
        finding: com.serverhost.core.monitoring.HostFinding,
        incidentSummary: String,
        snapshot: com.example.serverhost.telemetry.DeviceTelemetrySnapshot,
        cpuPercent: Double,
        serverRunning: Boolean,
        tunnelConnected: Boolean
    ): Boolean {
        if (!LocalModelRepository.isInstalled(appContext)) return false
        return try {
            publishStatus("Локальный ИИ загружает модель")
            val metrics = HostMetrics(
                capturedAtEpochMs = snapshot.capturedAtEpochMs,
                availableMemoryMb = snapshot.systemMemoryAvailableMb,
                totalMemoryMb = snapshot.systemMemoryTotalMb,
                appMemoryUsedMb = snapshot.appMemoryUsedMb,
                appMemoryMaximumMb = snapshot.appMemoryMaximumMb,
                freeStorageMb = snapshot.internalStorageFreeMb,
                totalStorageMb = snapshot.internalStorageTotalMb,
                processCpuPercent = cpuPercent,
                serverRunning = serverRunning,
                tunnelConnected = tunnelConnected
            )
            val diagnosis = withTimeoutOrNull(120_000L) {
                LocalIncidentAnalyzer.analyze(appContext, finding, incidentSummary, metrics)
            } ?: throw IllegalStateException("Локальный анализ превысил лимит 120 секунд.")
            if (diagnosis.isNullOrBlank()) return false
            logs.info("local-ai", "Локальный диагноз: ${diagnosis.take(2_000)}")
            publishStatus("Локальный ИИ · анализ завершён")
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (exception: Exception) {
            logs.warn("local-ai", "Локальный ИИ недоступен: ${exception.message ?: exception::class.simpleName}")
            false
        }
    }

    private suspend fun analyzeIncidentIfConfigured(
        finding: com.serverhost.core.monitoring.HostFinding,
        incidentSummary: String,
        snapshot: com.example.serverhost.telemetry.DeviceTelemetrySnapshot,
        cpuPercent: Double,
        serverRunning: Boolean,
        tunnelConnected: Boolean
    ) {
        val preferences = appContext.getSharedPreferences("serverhost_ai_settings", Context.MODE_PRIVATE)
        if (!preferences.getBoolean("cloud_analysis_enabled", false)) return
        val endpoint = preferences.getString("cloud_endpoint", "").orEmpty().trim()
        val model = preferences.getString("cloud_model", "").orEmpty().trim()
        val apiKey = credentials.read()
        if (endpoint.isBlank() || model.isBlank() || apiKey.isNullOrBlank()) {
            publishStatus("Локальный мониторинг · облачный ИИ не настроен")
            return
        }

        val report = AiIncidentReport(
            incidentId = UUID.randomUUID().toString(),
            createdAtEpochMs = snapshot.capturedAtEpochMs,
            findingCode = finding.code,
            severity = finding.severity,
            summary = incidentSummary,
            telemetry = mapOf(
                "availableMemoryMb" to snapshot.systemMemoryAvailableMb.toString(),
                "totalMemoryMb" to snapshot.systemMemoryTotalMb.toString(),
                "appMemoryUsedMb" to snapshot.appMemoryUsedMb.toString(),
                "appMemoryMaximumMb" to snapshot.appMemoryMaximumMb.toString(),
                "freeStorageMb" to snapshot.internalStorageFreeMb.toString(),
                "totalStorageMb" to snapshot.internalStorageTotalMb.toString(),
                "processCpuPercent" to cpuPercent.toString(),
                "serverRunning" to serverRunning.toString(),
                "tunnelConnected" to tunnelConnected.toString(),
                "androidApi" to snapshot.sdkInt.toString()
            ),
            redactedLogExcerpt = emptyList()
        )

        try {
            publishStatus("Локальный мониторинг · ИИ анализирует инцидент")
            val diagnosis = withTimeoutOrNull(25_000L) {
                OpenAiCompatibleIncidentAnalyzer(endpoint, model, apiKey).analyze(report)
            } ?: throw IllegalStateException("AI provider request timed out after 25 seconds.")
            logs.info(
                "ai-analysis",
                "Диагноз (${diagnosis.confidencePercent}%): ${diagnosis.explanation} " +
                    "Основания: ${diagnosis.evidence.joinToString("; ").take(1_000)} " +
                    "Предложение: ${diagnosis.suggestedAction ?: "нет"}"
            )
            publishStatus("Локальный мониторинг · облачный анализ завершён")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (exception: Exception) {
            logs.warn("ai-analysis", "Облачный анализ недоступен: ${exception.message ?: exception::class.simpleName}")
            publishStatus("Локальный мониторинг · облачный ИИ недоступен")
        }
    }

    fun stop() {
        monitorJob?.cancel()
        monitorJob = null
        publishStatus("Остановлен")
    }
}
