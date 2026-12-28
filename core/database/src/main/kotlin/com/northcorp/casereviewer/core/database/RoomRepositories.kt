package com.northcorp.casereviewer.core.database

import android.database.sqlite.SQLiteConstraintException
import com.northcorp.casereviewer.core.domain.repository.CaseRepository
import com.northcorp.casereviewer.core.domain.repository.ReviewRepository
import com.northcorp.casereviewer.core.model.ActionRecord
import com.northcorp.casereviewer.core.model.ActionType
import com.northcorp.casereviewer.core.model.AppJson
import com.northcorp.casereviewer.core.model.CommittedBy
import com.northcorp.casereviewer.core.model.HumanDecisionRecord
import com.northcorp.casereviewer.core.model.OnboardingCase
import com.northcorp.casereviewer.core.model.RecommendationOutput
import com.northcorp.casereviewer.core.model.ReviewRun
import com.northcorp.casereviewer.core.model.ReviewRunDetail
import com.northcorp.casereviewer.core.model.ReviewRunSummary
import com.northcorp.casereviewer.core.model.RunStatus
import com.northcorp.casereviewer.core.model.StoredAgentResult
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject

@Singleton
class RoomCaseRepository @Inject constructor(
    private val caseDao: CaseDao,
) : CaseRepository {
    override fun observeCases(): Flow<List<OnboardingCase>> =
        caseDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override fun observeCase(id: String): Flow<OnboardingCase?> =
        caseDao.observeById(id).map { it?.toDomain() }

    override suspend fun getCase(id: String): OnboardingCase? = caseDao.getById(id)?.toDomain()

    override suspend fun upsertCase(case: OnboardingCase) = caseDao.upsert(case.toEntity())

    override suspend fun countCases(): Int = caseDao.count()
}

@Singleton
class RoomReviewRepository @Inject constructor(
    private val reviewDao: ReviewDao,
    private val caseDao: CaseDao,
    private val clock: Clock,
) : ReviewRepository {

    override suspend fun insertRun(run: ReviewRun) = reviewDao.insertRun(run.toEntity())

    override suspend fun updateRunStatus(runId: String, status: RunStatus, finishedAt: String?) =
        reviewDao.updateRunStatus(runId, status.name, finishedAt)

    override suspend fun setRunRecommendation(runId: String, recommendation: RecommendationOutput) =
        reviewDao.setRunRecommendation(
            runId = runId,
            decision = recommendation.recommendation.name,
            recommendationJson = AppJson.encodeToString(RecommendationOutput.serializer(), recommendation),
            confidence = recommendation.confidence,
        )

    override suspend fun markRunFailed(runId: String, reason: String, at: String) =
        reviewDao.markRunFailed(runId, reason, at)

    override suspend fun insertAgentResult(runId: String, result: StoredAgentResult) =
        reviewDao.insertAgentResult(result.toEntity(runId, clock.instant().toString()))

    override suspend fun appendEvent(runId: String, type: String, payload: JsonObject?) =
        reviewDao.insertEvent(
            AuditEventEntity(
                runId = runId,
                type = type,
                payloadJson = payload?.toString(),
                at = clock.instant().toString(),
            ),
        )

    override suspend fun insertHumanDecision(record: HumanDecisionRecord) =
        reviewDao.insertHumanDecision(record.toEntity())

    override suspend fun getRun(runId: String): ReviewRun? = reviewDao.getRun(runId)?.toDomain()

    override suspend fun getRunDetail(runId: String): ReviewRunDetail? {
        val runEntity = reviewDao.getRun(runId) ?: return null
        val caseEntity = caseDao.getById(runEntity.caseId) ?: return null
        val events = reviewDao.getAuditEvents(runId).map { it.toDomain() }
        return ReviewRunDetail(
            run = runEntity.toDomain(),
            case = caseEntity.toDomain(),
            agentResults = reviewDao.getAgentResults(runId).map { it.toDomain() },
            auditEvents = events,
            humanDecisions = reviewDao.getHumanDecisions(runId).map { it.toDomain() },
            action = reviewDao.getActionByRun(runId)?.toDomain(),
            exceptionReasons = deriveExceptionReasons(events),
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeRunDetail(runId: String): Flow<ReviewRunDetail?> =
        reviewDao.observeRun(runId).flatMapLatest { runEntity ->
            if (runEntity == null) {
                flowOf(null)
            } else {
                val detailsFlow = combine(
                    reviewDao.observeAgentResults(runId),
                    reviewDao.observeAuditEvents(runId),
                    reviewDao.observeHumanDecisions(runId),
                    reviewDao.observeActionByRun(runId),
                ) { results, events, decisions, action ->
                    RunDetailPartial(results, events, decisions, action)
                }
                combine(caseDao.observeById(runEntity.caseId), detailsFlow) { caseEntity, partial ->
                    if (caseEntity == null) {
                        null
                    } else {
                        val events = partial.events.map { it.toDomain() }
                        ReviewRunDetail(
                            run = runEntity.toDomain(),
                            case = caseEntity.toDomain(),
                            agentResults = partial.results.map { it.toDomain() },
                            auditEvents = events,
                            humanDecisions = partial.decisions.map { it.toDomain() },
                            action = partial.action?.toDomain(),
                            exceptionReasons = deriveExceptionReasons(events),
                        )
                    }
                }
            }
        }

    override fun observeRunsForCase(caseId: String): Flow<List<ReviewRun>> =
        reviewDao.observeRunsForCase(caseId).map { runs -> runs.map { it.toDomain() } }

    override fun observeAllRuns(): Flow<List<ReviewRunSummary>> =
        reviewDao.observeRunSummaries().map { rows ->
            rows.map { ReviewRunSummary(run = it.run.toDomain(), caseName = it.caseName) }
        }

    override suspend fun getAction(actionId: String): ActionRecord? =
        reviewDao.getAction(actionId)?.toDomain()

    override suspend fun getActionByRun(runId: String): ActionRecord? =
        reviewDao.getActionByRun(runId)?.toDomain()

    override suspend fun insertAction(action: ActionRecord) =
        reviewDao.insertAction(action.toEntity())

    override suspend fun tryCommitAction(
        actionId: String,
        committedType: ActionType,
        committedBy: CommittedBy,
        idempotencyKey: String,
        committedAt: String,
    ): Boolean = try {
        reviewDao.tryCommitAction(
            actionId = actionId,
            committedType = committedType.name,
            committedBy = committedBy.name,
            idempotencyKey = idempotencyKey,
            committedAt = committedAt,
        ) == 1
    } catch (_: SQLiteConstraintException) {
        false
    }

    private data class RunDetailPartial(
        val results: List<AgentResultEntity>,
        val events: List<AuditEventEntity>,
        val decisions: List<HumanDecisionEntity>,
        val action: ActionEntity?,
    )
}
