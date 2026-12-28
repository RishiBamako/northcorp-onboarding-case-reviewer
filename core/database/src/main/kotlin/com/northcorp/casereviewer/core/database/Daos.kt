package com.northcorp.casereviewer.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface CaseDao {
    @Query("SELECT * FROM cases ORDER BY customerFullName COLLATE NOCASE ASC, id ASC")
    fun observeAll(): Flow<List<CaseEntity>>

    @Query("SELECT * FROM cases WHERE id = :id")
    fun observeById(id: String): Flow<CaseEntity?>

    @Query("SELECT * FROM cases WHERE id = :id")
    suspend fun getById(id: String): CaseEntity?

    @Upsert
    suspend fun upsert(entity: CaseEntity)

    @Query("SELECT COUNT(*) FROM cases")
    suspend fun count(): Int
}

@Dao
interface ReviewDao {
    @Insert
    suspend fun insertRun(run: ReviewRunEntity)

    @Query("UPDATE review_runs SET status = :status, finishedAt = :finishedAt WHERE id = :runId")
    suspend fun updateRunStatus(runId: String, status: String, finishedAt: String?)

    @Query(
        "UPDATE review_runs SET recommendationDecision = :decision, " +
            "recommendationJson = :recommendationJson, confidence = :confidence WHERE id = :runId",
    )
    suspend fun setRunRecommendation(
        runId: String,
        decision: String,
        recommendationJson: String,
        confidence: Double,
    )

    @Query(
        "UPDATE review_runs SET status = 'FAILED', finishedAt = :at, failureReason = :reason " +
            "WHERE id = :runId AND status = 'RUNNING'",
    )
    suspend fun markRunFailed(runId: String, reason: String, at: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAgentResult(entity: AgentResultEntity)

    @Insert
    suspend fun insertEvent(entity: AuditEventEntity)

    @Insert
    suspend fun insertHumanDecision(entity: HumanDecisionEntity)

    @Insert
    suspend fun insertAction(entity: ActionEntity)

    @Query("SELECT * FROM actions WHERE id = :actionId")
    suspend fun getAction(actionId: String): ActionEntity?

    @Query("SELECT * FROM actions WHERE runId = :runId LIMIT 1")
    suspend fun getActionByRun(runId: String): ActionEntity?

    @Query("SELECT * FROM actions WHERE runId = :runId LIMIT 1")
    fun observeActionByRun(runId: String): Flow<ActionEntity?>

    @Query(
        "UPDATE actions SET status = 'COMMITTED', committedType = :committedType, " +
            "committedBy = :committedBy, idempotencyKey = :idempotencyKey, committedAt = :committedAt " +
            "WHERE id = :actionId AND status = 'PROPOSED' AND idempotencyKey IS NULL",
    )
    suspend fun tryCommitAction(
        actionId: String,
        committedType: String,
        committedBy: String,
        idempotencyKey: String,
        committedAt: String,
    ): Int

    @Query("SELECT * FROM review_runs WHERE id = :runId")
    suspend fun getRun(runId: String): ReviewRunEntity?

    @Query("SELECT * FROM review_runs WHERE id = :runId")
    fun observeRun(runId: String): Flow<ReviewRunEntity?>

    @Query("SELECT * FROM review_runs WHERE caseId = :caseId ORDER BY createdAt DESC")
    fun observeRunsForCase(caseId: String): Flow<List<ReviewRunEntity>>

    @Query(
        "SELECT r.*, c.customerFullName AS caseName FROM review_runs r " +
            "INNER JOIN cases c ON c.id = r.caseId ORDER BY r.createdAt DESC LIMIT 100",
    )
    fun observeRunSummaries(): Flow<List<RunSummaryRow>>

    @Query("SELECT * FROM agent_results WHERE runId = :runId ORDER BY id ASC")
    suspend fun getAgentResults(runId: String): List<AgentResultEntity>

    @Query("SELECT * FROM agent_results WHERE runId = :runId ORDER BY id ASC")
    fun observeAgentResults(runId: String): Flow<List<AgentResultEntity>>

    @Query("SELECT * FROM audit_events WHERE runId = :runId ORDER BY id ASC")
    suspend fun getAuditEvents(runId: String): List<AuditEventEntity>

    @Query("SELECT * FROM audit_events WHERE runId = :runId ORDER BY id ASC")
    fun observeAuditEvents(runId: String): Flow<List<AuditEventEntity>>

    @Query("SELECT * FROM human_decisions WHERE runId = :runId ORDER BY createdAt ASC, id ASC")
    suspend fun getHumanDecisions(runId: String): List<HumanDecisionEntity>

    @Query("SELECT * FROM human_decisions WHERE runId = :runId ORDER BY createdAt ASC, id ASC")
    fun observeHumanDecisions(runId: String): Flow<List<HumanDecisionEntity>>
}
