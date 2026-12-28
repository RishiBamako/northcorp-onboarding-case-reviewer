package com.northcorp.casereviewer.core.domain.usecase

import com.northcorp.casereviewer.core.domain.di.ApplicationScope
import com.northcorp.casereviewer.core.domain.di.DispatcherProvider
import com.northcorp.casereviewer.core.domain.orchestrator.ReviewOrchestrator
import com.northcorp.casereviewer.core.domain.orchestrator.RunOptions
import com.northcorp.casereviewer.core.domain.repository.ReviewRepository
import com.northcorp.casereviewer.core.domain.repository.SettingsRepository
import com.northcorp.casereviewer.core.model.AutonomyMode
import com.northcorp.casereviewer.core.model.HumanDecisionInput
import com.northcorp.casereviewer.core.model.OnboardingCase
import com.northcorp.casereviewer.core.model.PrettyJson
import com.northcorp.casereviewer.core.model.ReviewRun
import com.northcorp.casereviewer.core.model.ReviewRunDetail
import com.northcorp.casereviewer.core.model.ReviewRunSummary
import java.time.Clock
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString

/**
 * Reads user preferences, resolves the evaluation clock and dispatches the workflow on
 * the application scope so that a run is not cancelled if the user navigates away. The
 * Room-backed flows let the UI observe progress live.
 */
class RunReviewUseCase @Inject constructor(
    private val orchestrator: ReviewOrchestrator,
    private val settingsRepository: SettingsRepository,
    private val clock: Clock,
    private val dispatchers: DispatcherProvider,
    @ApplicationScope private val applicationScope: CoroutineScope,
) {
    suspend operator fun invoke(caseId: String, autonomyMode: AutonomyMode): String {
        val preferences = settingsRepository.preferences.first()
        val evaluationInstant = if (preferences.useFixedDemoClock) {
            Instant.parse(preferences.fixedEvaluationInstant)
        } else {
            clock.instant()
        }
        val options = RunOptions(
            providerMode = preferences.providerMode,
            simulatedFailures = preferences.simulatedFailureRole?.let { setOf(it) } ?: emptySet(),
            evaluationInstant = evaluationInstant,
        )
        return applicationScope.async(dispatchers.io) {
            orchestrator.runReview(caseId, autonomyMode, options).run.id
        }.await()
    }
}

class SubmitHumanDecisionUseCase @Inject constructor(
    private val orchestrator: ReviewOrchestrator,
) {
    suspend operator fun invoke(runId: String, input: HumanDecisionInput): ReviewRunDetail =
        orchestrator.submitHumanDecision(runId, input)
}

class ObserveRunDetailUseCase @Inject constructor(
    private val reviewRepository: ReviewRepository,
) {
    operator fun invoke(runId: String): Flow<ReviewRunDetail?> = reviewRepository.observeRunDetail(runId)
}

class ObserveRunsForCaseUseCase @Inject constructor(
    private val reviewRepository: ReviewRepository,
) {
    operator fun invoke(caseId: String): Flow<List<ReviewRun>> = reviewRepository.observeRunsForCase(caseId)
}

class ObserveAllRunsUseCase @Inject constructor(
    private val reviewRepository: ReviewRepository,
) {
    operator fun invoke(): Flow<List<ReviewRunSummary>> = reviewRepository.observeAllRuns()
}

class BuildRunExportUseCase @Inject constructor() {
    operator fun invoke(detail: ReviewRunDetail): String =
        PrettyJson.encodeToString(ReviewRunDetail.serializer(), detail)
}
