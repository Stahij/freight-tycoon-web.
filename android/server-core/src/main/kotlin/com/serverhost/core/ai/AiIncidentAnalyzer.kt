package com.serverhost.core.ai

import com.serverhost.core.monitoring.FindingSeverity

/**
 * Minimized incident data passed to an optional language-model adapter.
 * Never place credentials, request payloads, project files or personal data here.
 */
data class AiIncidentReport(
    val incidentId: String,
    val createdAtEpochMs: Long,
    val findingCode: String,
    val severity: FindingSeverity,
    val summary: String,
    val telemetry: Map<String, String>,
    val redactedLogExcerpt: List<String>
)

data class AiDiagnosis(
    val explanation: String,
    val confidencePercent: Int,
    val evidence: List<String>,
    val suggestedAction: String?
) {
    init {
        require(confidencePercent in 0..100)
        require(explanation.length <= 4_000)
        require(evidence.size <= 20)
        require(evidence.all { it.length <= 500 })
        require(suggestedAction == null || suggestedAction.length <= 1_000)
    }
}

/**
 * Provider-neutral seam for local or remote models. Implementations return suggestions only;
 * ServerHost's policy layer, not the model, decides whether an action is permitted.
 */
fun interface AiIncidentAnalyzer {
    suspend fun analyze(report: AiIncidentReport): AiDiagnosis
}
