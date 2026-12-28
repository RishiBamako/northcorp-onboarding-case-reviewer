package com.northcorp.casereviewer.core.domain.testing

import com.northcorp.casereviewer.core.domain.repository.ReviewRepository
import com.northcorp.casereviewer.core.model.ActionRecord
import com.northcorp.casereviewer.core.model.ActionStatus
import com.northcorp.casereviewer.core.model.ActionType
import com.northcorp.casereviewer.core.model.AppJson
import com.northcorp.casereviewer.core.model.AuditEvent
import com.northcorp.casereviewer.core.model.AuditEventType
import com.northcorp.casereviewer.core.model.CommittedBy
import com.northcorp.casereviewer.core.model.HumanDecisionRecord
import com.northcorp.casereviewer.core.model.RecommendationOutput
import com.northcorp.casereviewer.core.model.ReviewRun
import com.northcorp.casereviewer.core.model.ReviewRunDetail
import com.northcorp.casereviewer.core.model.ReviewRunSummary
import com.northcorp.casereviewer.core.model.RunStatus
import com.northcorp.casereviewer.core.model.StoredAgentResult
import java.time.Clock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Thread-safe in-memory implementation of [ReviewRepository] used by the domain tests.
 * Mirrors the persistence contract of the Room implementation.
 */
class InMemoryReviewRepository(
    private val clock: Clock,
    private val caseRepository: InMemoryCaseRepository,
) : ReviewRepository {

    private val lock = Any()
    private var nextEventId = 1L

    private val runs = MutableStateFlow<Map<String, ReviewRun>>(emptyMap())
    private val agentResults = MutableStateFlow<Map<String, List<StoredAgentResult>>>(emptyMap())
    private val events = MutableStateFlow<Map<String, List<AuditEvent>>>(emptyMap())
    private val decisions = MutableStateFlow<Map<String, List<HumanDecisionRecord>>>(emptyMap())
    private val actions = MutableStateFlow<Map<String, ActionRecord>>(emptyMap())

    override suspend fun insertRun(run: ReviewRun) {
        runs.update { it + (run.id to run) }
    }

    override suspend fun updateRunStatus(runId: String, status: RunStatus, finishedAt: String?) {
        runs.update { map ->
            val current = map[runId] ?: return@update map
            map + (runId to current.copy(status = status, finishedAt = finishedAt ?: current.finishedAt))
        }
    }

    override suspend fun setRunRecommendation(runId: String, recommendation: RecommendationOutput) {
        runs.update { map ->
            val current = map[runId] ?: return@update map
            map + (runId to current.copy(recommendation = recommendation))
        }
    }

    override suspend fun markRunFailed(runId: String, reason: String, at: String) {
        runs.update { map ->
            val current = map[runId] ?: return@update map
            if (current.status != RunStatus.RUNNING) return@update map
            map + (runId to current.copy(status = RunStatus.FAILED, finishedAt = at, failureReason = reason))
        }
    }

    override suspend fun insertAgentResult(runId: String, result: StoredAgentResult) {
        agentResults.update { map ->
            val existing = map[runId].orEmpty().filterNot { it.agent == result.agent }
            map + (runId to (existing + result))
        }
    }

    override suspend fun appendEvent(runId: String, type: String, payload: JsonObject?) {
        synchronized(lock) {
            val event = AuditEvent(
                id = nextEventId++,
                runId = runId,
                type = type,
                payloadJson = payload?.toString(),
                at = clock.instant().toString(),
            )
            events.update { it + (runId to (it[runId].orEmpty() + event)) }
        }
    }

    override suspend fun insertHumanDecision(record: HumanDecisionRecord) {
        decisions.update { it + (record.runId to (it[record.runId].orEmpty() + record)) }
    }

    override suspend fun getRun(runId: String): ReviewRun? = runs.value[runId]

    override suspend fun getRunDetail(runId: String): ReviewRunDetail? = buildDetail(runId)

    override fun observeRunDetail(runId: String): Flow<ReviewRunDetail?> =
        combine(runs, agentResults, events, decisions, actions) { _, _, _, _, _ ->
            buildDetail(runId)
        }

    override fun observeRunsForCase(caseId: String): Flow<List<ReviewRun>> =
        runs.map { map ->
            map.values.filter { it.caseId == caseId }.sortedByDescending { it.createdAt }
        }

    override fun observeAllRuns(): Flow<List<ReviewRunSummary>> =
        runs.map { map ->
            map.values.sortedByDescending { it.createdAt }.map { run ->
                ReviewRunSummary(
                    run = run,
                    caseName = caseRepository.getCaseSnapshot(run.caseId)?.customer?.fullName.orEmpty(),
                )
            }
        }

    override suspend fun getAction(actionId: String): ActionRecord? = actions.value[actionId]

    override suspend fun getActionByRun(runId: String): ActionRecord? =
        actions.value.values.firstOrNull { it.runId == runId }

    override suspend fun insertAction(action: ActionRecord) {
        actions.update { it + (action.id to action) }
    }

    override suspend fun tryCommitAction(
        actionId: String,
        committedType: ActionType,
        committedBy: CommittedBy,
        idempotencyKey: String,
        committedAt: String,
    ): Boolean {
        synchronized(lock) {
            val current = actions.value[actionId] ?: return false
            if (current.status != ActionStatus.PROPOSED || current.idempotencyKey != null) return false
            if (actions.value.values.any { it.idempotencyKey == idempotencyKey && it.id != actionId }) return false
            val updated = current.copy(
                status = ActionStatus.COMMITTED,
                committedType = committedType,
                committedBy = committedBy,
                idempotencyKey = idempotencyKey,
                committedAt = committedAt,
            )
            actions.update { it + (actionId to updated) }
            return true
        }
    }

    private fun buildDetail(runId: String): ReviewRunDetail? {
        val run = runs.value[runId] ?: return null
        val onboardingCase = caseRepository.getCaseSnapshot(run.caseId) ?: return null
        val runEvents = events.value[runId].orEmpty()
        return ReviewRunDetail(
            run = run,
            case = onboardingCase,
            agentResults = agentResults.value[runId].orEmpty(),
            auditEvents = runEvents,
            humanDecisions = decisions.value[runId].orEmpty(),
            action = actions.value.values.firstOrNull { it.runId == runId },
            exceptionReasons = deriveExceptionReasons(runEvents),
        )
    }

    private fun deriveExceptionReasons(runEvents: List<AuditEvent>): List<String> {
        val event = runEvents.lastOrNull { it.type == AuditEventType.EXCEPTION_ESCALATED } ?: return emptyList()
        val payload = event.payloadJson
            ?.let { runCatching { AppJson.parseToJsonElement(it) }.getOrNull() as? JsonObject }
            ?: return emptyList()
        val reasons = payload["reasons"] as? JsonArray ?: return emptyList()
        return reasons.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    }
}
