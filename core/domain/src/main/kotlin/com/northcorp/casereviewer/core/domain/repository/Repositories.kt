package com.northcorp.casereviewer.core.domain.repository

import com.northcorp.casereviewer.core.model.ActionRecord
import com.northcorp.casereviewer.core.model.ActionType
import com.northcorp.casereviewer.core.model.AgentRole
import com.northcorp.casereviewer.core.model.AppPreferences
import com.northcorp.casereviewer.core.model.AutonomyMode
import com.northcorp.casereviewer.core.model.CommittedBy
import com.northcorp.casereviewer.core.model.HumanDecisionRecord
import com.northcorp.casereviewer.core.model.LlmProviderMode
import com.northcorp.casereviewer.core.model.OnboardingCase
import com.northcorp.casereviewer.core.model.RecommendationOutput
import com.northcorp.casereviewer.core.model.ReviewRun
import com.northcorp.casereviewer.core.model.ReviewRunDetail
import com.northcorp.casereviewer.core.model.ReviewRunSummary
import com.northcorp.casereviewer.core.model.RunStatus
import com.northcorp.casereviewer.core.model.StoredAgentResult
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonObject

interface CaseRepository {
    fun observeCases(): Flow<List<OnboardingCase>>
    fun observeCase(id: String): Flow<OnboardingCase?>
    suspend fun getCase(id: String): OnboardingCase?
    suspend fun upsertCase(case: OnboardingCase)
    suspend fun countCases(): Int
}

interface ReviewRepository {
    suspend fun insertRun(run: ReviewRun)
    suspend fun updateRunStatus(runId: String, status: RunStatus, finishedAt: String? = null)
    suspend fun setRunRecommendation(runId: String, recommendation: RecommendationOutput)
    suspend fun markRunFailed(runId: String, reason: String, at: String)
    suspend fun insertAgentResult(runId: String, result: StoredAgentResult)
    suspend fun appendEvent(runId: String, type: String, payload: JsonObject? = null)
    suspend fun insertHumanDecision(record: HumanDecisionRecord)
    suspend fun getRun(runId: String): ReviewRun?
    suspend fun getRunDetail(runId: String): ReviewRunDetail?
    fun observeRunDetail(runId: String): Flow<ReviewRunDetail?>
    fun observeRunsForCase(caseId: String): Flow<List<ReviewRun>>
    fun observeAllRuns(): Flow<List<ReviewRunSummary>>
    suspend fun getAction(actionId: String): ActionRecord?
    suspend fun getActionByRun(runId: String): ActionRecord?
    suspend fun insertAction(action: ActionRecord)
    suspend fun tryCommitAction(
        actionId: String,
        committedType: ActionType,
        committedBy: CommittedBy,
        idempotencyKey: String,
        committedAt: String,
    ): Boolean
}

interface SettingsRepository {
    val preferences: Flow<AppPreferences>
    suspend fun setDefaultAutonomyMode(mode: AutonomyMode)
    suspend fun setProviderMode(mode: LlmProviderMode)
    suspend fun setSimulatedFailureRole(role: AgentRole?)
    suspend fun setActorName(name: String)
    suspend fun setUseFixedDemoClock(enabled: Boolean)
}
