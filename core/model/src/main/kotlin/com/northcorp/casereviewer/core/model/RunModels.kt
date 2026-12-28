package com.northcorp.casereviewer.core.model

import kotlinx.serialization.Serializable

@Serializable
data class ReviewRun(
    val id: String,
    val caseId: String,
    val autonomyMode: AutonomyMode,
    val status: RunStatus,
    val recommendation: RecommendationOutput? = null,
    val failureReason: String? = null,
    val createdAt: String,
    val finishedAt: String? = null,
)

@Serializable
data class StoredAgentResult(
    val agent: AgentRole,
    val status: AgentStatus,
    val verdict: Verdict? = null,
    val confidence: Double,
    val outputJson: String? = null,
    val reasons: List<String>,
    val evidence: List<String>,
    val error: AgentError? = null,
    val meta: AgentMeta,
)

@Serializable
data class AuditEvent(
    val id: Long,
    val runId: String,
    val type: String,
    val payloadJson: String? = null,
    val at: String,
)

@Serializable
data class HumanDecisionRecord(
    val id: String,
    val runId: String,
    val actor: String,
    val decision: Recommendation,
    val reason: String? = null,
    val createdAt: String,
)

@Serializable
data class ActionRecord(
    val id: String,
    val runId: String,
    val proposedType: ActionType,
    val committedType: ActionType? = null,
    val status: ActionStatus,
    val committedBy: CommittedBy? = null,
    val idempotencyKey: String? = null,
    val createdAt: String,
    val committedAt: String? = null,
)

@Serializable
data class ReviewRunDetail(
    val run: ReviewRun,
    val case: OnboardingCase,
    val agentResults: List<StoredAgentResult>,
    val auditEvents: List<AuditEvent>,
    val humanDecisions: List<HumanDecisionRecord>,
    val action: ActionRecord? = null,
    val exceptionReasons: List<String> = emptyList(),
)

@Serializable
data class ReviewRunSummary(
    val run: ReviewRun,
    val caseName: String,
)

@Serializable
data class HumanDecisionInput(
    val decision: Recommendation,
    val actor: String,
    val reason: String? = null,
)

/**
 * Central catalogue of append-only audit/trace event types. Keeping them in one place
 * makes the workflow transitions easy to test and to render in the UI.
 */
object AuditEventType {
    const val RUN_STARTED = "RUN_STARTED"
    const val AGENT_STARTED = "AGENT_STARTED"
    const val AGENT_ATTEMPT_FAILED = "AGENT_ATTEMPT_FAILED"
    const val AGENT_RETRY = "AGENT_RETRY"
    const val AGENT_FALLBACK = "AGENT_FALLBACK"
    const val AGENT_FALLBACK_FAILED = "AGENT_FALLBACK_FAILED"
    const val AGENT_COMPLETED = "AGENT_COMPLETED"
    const val AGENT_DEGRADED = "AGENT_DEGRADED"
    const val AGENT_FAILED = "AGENT_FAILED"
    const val RECOMMENDATION_FALLBACK = "RECOMMENDATION_FALLBACK"
    const val RECOMMENDATION_PRODUCED = "RECOMMENDATION_PRODUCED"
    const val ACTION_PROPOSED = "ACTION_PROPOSED"
    const val ACTION_COMMITTED = "ACTION_COMMITTED"
    const val ACTION_BLOCKED = "ACTION_BLOCKED"
    const val AWAITING_HUMAN_DECISION = "AWAITING_HUMAN_DECISION"
    const val EXCEPTION_ESCALATED = "EXCEPTION_ESCALATED"
    const val AUTO_RESOLVED = "AUTO_RESOLVED"
    const val HUMAN_DECISION_RECORDED = "HUMAN_DECISION_RECORDED"
    const val RUN_COMPLETED = "RUN_COMPLETED"
    const val RUN_FAILED = "RUN_FAILED"
}
