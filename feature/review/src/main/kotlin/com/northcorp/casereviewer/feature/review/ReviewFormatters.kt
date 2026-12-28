package com.northcorp.casereviewer.feature.review

import com.northcorp.casereviewer.core.designsystem.PillTone
import com.northcorp.casereviewer.core.model.ActionStatus
import com.northcorp.casereviewer.core.model.ActionType
import com.northcorp.casereviewer.core.model.AgentRole
import com.northcorp.casereviewer.core.model.AgentStatus
import com.northcorp.casereviewer.core.model.AppJson
import com.northcorp.casereviewer.core.model.AutonomyMode
import com.northcorp.casereviewer.core.model.CommittedBy
import com.northcorp.casereviewer.core.model.PrettyJson
import com.northcorp.casereviewer.core.model.Recommendation
import com.northcorp.casereviewer.core.model.RunStatus
import com.northcorp.casereviewer.core.model.Verdict
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonElement

internal fun AgentRole.displayName(): String = when (this) {
    AgentRole.DOCUMENT_COMPLETENESS -> "Document Completeness Agent"
    AgentRole.IDENTITY_CONSISTENCY -> "Identity Consistency Agent"
    AgentRole.RISK_INDICATOR -> "Risk Indicator Agent"
    AgentRole.RECOMMENDATION -> "Recommendation Agent"
}

internal fun AgentRole.goal(): String = when (this) {
    AgentRole.DOCUMENT_COMPLETENESS -> "Verify required documents are present, readable, unexpired and current."
    AgentRole.IDENTITY_CONSISTENCY -> "Cross-check identity document, profile and address evidence."
    AgentRole.RISK_INDICATOR -> "Score financial-crime and onboarding risk indicators into a band."
    AgentRole.RECOMMENDATION -> "Synthesise typed upstream findings into an explainable recommendation."
}

internal fun AgentRole.shortLabel(): String = when (this) {
    AgentRole.DOCUMENT_COMPLETENESS -> "DOCUMENTS"
    AgentRole.IDENTITY_CONSISTENCY -> "IDENTITY"
    AgentRole.RISK_INDICATOR -> "RISK"
    AgentRole.RECOMMENDATION -> "RECOMMENDATION"
}

internal fun AgentStatus.tone(): PillTone = when (this) {
    AgentStatus.OK -> PillTone.SUCCESS
    AgentStatus.DEGRADED -> PillTone.WARNING
    AgentStatus.FAILED -> PillTone.ERROR
}

internal fun Verdict.tone(): PillTone = when (this) {
    Verdict.PASS -> PillTone.SUCCESS
    Verdict.WARN -> PillTone.WARNING
    Verdict.FAIL -> PillTone.ERROR
}

internal fun Recommendation.tone(): PillTone = when (this) {
    Recommendation.APPROVE -> PillTone.SUCCESS
    Recommendation.REJECT -> PillTone.ERROR
    Recommendation.REFER -> PillTone.WARNING
}

internal fun RunStatus.label(): String = when (this) {
    RunStatus.RUNNING -> "RUNNING"
    RunStatus.AWAITING_HUMAN_DECISION -> "AWAITING HUMAN"
    RunStatus.ESCALATED_AWAITING_HUMAN -> "ESCALATED"
    RunStatus.AUTO_RESOLVED -> "AUTO RESOLVED"
    RunStatus.HUMAN_RESOLVED -> "HUMAN RESOLVED"
    RunStatus.FAILED -> "FAILED"
}

internal fun RunStatus.tone(): PillTone = when (this) {
    RunStatus.RUNNING -> PillTone.INFO
    RunStatus.AWAITING_HUMAN_DECISION, RunStatus.ESCALATED_AWAITING_HUMAN -> PillTone.WARNING
    RunStatus.AUTO_RESOLVED, RunStatus.HUMAN_RESOLVED -> PillTone.SUCCESS
    RunStatus.FAILED -> PillTone.ERROR
}

internal fun AutonomyMode.label(): String = when (this) {
    AutonomyMode.HUMAN_APPROVAL -> "Human approval required"
    AutonomyMode.EXCEPTION_ONLY -> "Human review only on exception"
}

internal fun AutonomyMode.description(): String = when (this) {
    AutonomyMode.HUMAN_APPROVAL ->
        "Every run parks at AWAITING_HUMAN_DECISION. The action stays PROPOSED until a reviewer records a decision."
    AutonomyMode.EXCEPTION_ONLY ->
        "Clean APPROVE runs commit automatically via AUTO_POLICY. Anything else escalates with explicit exception reasons."
}

internal fun ActionType.label(): String = when (this) {
    ActionType.APPROVE_CASE -> "Approve case"
    ActionType.REJECT_CASE -> "Reject case"
    ActionType.ESCALATE_CASE -> "Escalate for manual review"
}

internal fun ActionStatus.label(): String = name

internal fun ActionStatus.tone(): PillTone = when (this) {
    ActionStatus.PROPOSED -> PillTone.WARNING
    ActionStatus.COMMITTED -> PillTone.SUCCESS
    ActionStatus.BLOCKED -> PillTone.ERROR
}

internal fun CommittedBy.label(): String = when (this) {
    CommittedBy.HUMAN -> "HUMAN"
    CommittedBy.AUTO_POLICY -> "AUTO_POLICY"
}

internal fun formatTimestamp(iso: String): String = runCatching {
    DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm:ss 'UTC'")
        .withZone(ZoneOffset.UTC)
        .format(Instant.parse(iso))
}.getOrDefault(iso)

internal fun prettyJson(raw: String?): String {
    if (raw.isNullOrBlank()) return "No output recorded."
    return runCatching {
        val element = AppJson.parseToJsonElement(raw)
        PrettyJson.encodeToString(JsonElement.serializer(), element)
    }.getOrDefault(raw)
}

internal fun formatConfidence(confidence: Double): String =
    "${(confidence.coerceIn(0.0, 1.0) * 100.0).roundToInt()}%"

internal fun yesNo(value: Boolean): String = if (value) "Yes" else "No"

internal fun auditTone(eventType: String): PillTone = when {
    eventType.contains("FAILED") || eventType.contains("BLOCKED") -> PillTone.ERROR
    eventType.contains("ESCALATED") || eventType.contains("RETRY") || eventType.contains("FALLBACK") ||
        eventType.contains("DEGRADED") || eventType == "AWAITING_HUMAN_DECISION" -> PillTone.WARNING
    eventType.contains("COMPLETED") || eventType.contains("COMMITTED") || eventType.contains("AUTO_RESOLVED") ->
        PillTone.SUCCESS
    eventType == "RUN_STARTED" || eventType.contains("STARTED") || eventType.contains("PRODUCED") -> PillTone.INFO
    else -> PillTone.NEUTRAL
}
