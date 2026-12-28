package com.northcorp.casereviewer.feature.review

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.northcorp.casereviewer.core.domain.error.DomainException
import com.northcorp.casereviewer.core.domain.repository.SettingsRepository
import com.northcorp.casereviewer.core.domain.usecase.BuildRunExportUseCase
import com.northcorp.casereviewer.core.domain.usecase.ObserveCaseUseCase
import com.northcorp.casereviewer.core.domain.usecase.ObserveRunDetailUseCase
import com.northcorp.casereviewer.core.domain.usecase.ObserveRunsForCaseUseCase
import com.northcorp.casereviewer.core.domain.usecase.RunReviewUseCase
import com.northcorp.casereviewer.core.domain.usecase.SubmitHumanDecisionUseCase
import com.northcorp.casereviewer.core.model.AppPreferences
import com.northcorp.casereviewer.core.model.AutonomyMode
import com.northcorp.casereviewer.core.model.HumanDecisionInput
import com.northcorp.casereviewer.core.model.OnboardingCase
import com.northcorp.casereviewer.core.model.Recommendation
import com.northcorp.casereviewer.core.model.ReviewRun
import com.northcorp.casereviewer.core.model.ReviewRunDetail
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ReviewUiState(
    val isLoading: Boolean = true,
    val case: OnboardingCase? = null,
    val runs: List<ReviewRun> = emptyList(),
    val selectedRunId: String? = null,
    val detail: ReviewRunDetail? = null,
    val preferences: AppPreferences = AppPreferences(),
    val autonomyMode: AutonomyMode = AutonomyMode.HUMAN_APPROVAL,
    val isRunning: Boolean = false,
    val isSubmitting: Boolean = false,
    val actor: String = "",
    val reason: String = "",
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ReviewViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val observeCase: ObserveCaseUseCase,
    private val observeRunsForCase: ObserveRunsForCaseUseCase,
    private val runReview: RunReviewUseCase,
    private val observeRunDetail: ObserveRunDetailUseCase,
    private val submitHumanDecision: SubmitHumanDecisionUseCase,
    private val buildRunExport: BuildRunExportUseCase,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val caseId: String = checkNotNull(savedStateHandle.get<String>("caseId")) {
        "caseId navigation argument is required"
    }
    private val initialRunId: String? = savedStateHandle.get<String>("runId")

    private val selectedRunId = MutableStateFlow(initialRunId)
    private val autonomyMode = MutableStateFlow(AutonomyMode.HUMAN_APPROVAL)
    private val isRunning = MutableStateFlow(false)
    private val isSubmitting = MutableStateFlow(false)
    private val actor = MutableStateFlow("")
    private val reason = MutableStateFlow("")

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    private val _sharePayloads = Channel<String>(Channel.BUFFERED)
    val sharePayloads = _sharePayloads.receiveAsFlow()

    private data class Content(
        val case: OnboardingCase?,
        val runs: List<ReviewRun>,
        val detail: ReviewRunDetail?,
        val preferences: AppPreferences,
    )

    private data class Controls(
        val autonomyMode: AutonomyMode,
        val isRunning: Boolean,
        val isSubmitting: Boolean,
        val actor: String,
        val reason: String,
    )

    private val contentFlow = combine(
        observeCase(caseId),
        observeRunsForCase(caseId),
        selectedRunId.flatMapLatest { runId ->
            if (runId == null) flowOf(null) else observeRunDetail(runId)
        },
        settingsRepository.preferences,
    ) { onboardingCase, runs, detail, preferences ->
        Content(onboardingCase, runs, detail, preferences)
    }

    private val controlsFlow = combine(
        autonomyMode,
        isRunning,
        isSubmitting,
        actor,
        reason,
    ) { mode, running, submitting, actorName, decisionReason ->
        Controls(mode, running, submitting, actorName, decisionReason)
    }

    val uiState: StateFlow<ReviewUiState> = combine(contentFlow, controlsFlow) { content, controls ->
        ReviewUiState(
            isLoading = false,
            case = content.case,
            runs = content.runs,
            selectedRunId = selectedRunId.value,
            detail = content.detail,
            preferences = content.preferences,
            autonomyMode = controls.autonomyMode,
            isRunning = controls.isRunning,
            isSubmitting = controls.isSubmitting,
            actor = controls.actor,
            reason = controls.reason,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ReviewUiState(),
    )

    init {
        viewModelScope.launch {
            val preferences = settingsRepository.preferences.first()
            autonomyMode.value = preferences.defaultAutonomyMode
            if (actor.value.isBlank()) actor.value = preferences.actorName
        }
        viewModelScope.launch {
            observeRunsForCase(caseId).collect { runs ->
                val current = selectedRunId.value
                if (current == null || runs.none { it.id == current }) {
                    selectedRunId.value = runs.firstOrNull()?.id
                }
            }
        }
    }

    fun setAutonomyMode(mode: AutonomyMode) {
        if (!isRunning.value) autonomyMode.value = mode
    }

    fun setActor(value: String) {
        actor.value = value
    }

    fun setReason(value: String) {
        reason.value = value
    }

    fun selectRun(runId: String) {
        selectedRunId.value = runId
    }

    fun runReview() {
        if (isRunning.value) return
        viewModelScope.launch {
            isRunning.value = true
            try {
                val runId = runReview(caseId, autonomyMode.value)
                selectedRunId.value = runId
            } catch (error: CancellationException) {
                throw error
            } catch (error: DomainException) {
                _messages.send(error.message ?: "Review failed.")
            } catch (error: Exception) {
                _messages.send(error.message ?: "Review failed.")
            } finally {
                isRunning.value = false
            }
        }
    }

    fun submitDecision(decision: Recommendation) {
        if (isSubmitting.value) return
        val runId = selectedRunId.value
        if (runId == null) {
            viewModelScope.launch { _messages.send("No review run selected.") }
            return
        }
        val reviewer = actor.value.trim()
        if (reviewer.isEmpty()) {
            viewModelScope.launch { _messages.send("Enter the reviewer actor name before submitting a decision.") }
            return
        }
        val trimmedReason = reason.value.trim().takeIf { it.isNotEmpty() }
        viewModelScope.launch {
            isSubmitting.value = true
            try {
                submitHumanDecision(
                    runId,
                    HumanDecisionInput(decision = decision, actor = reviewer, reason = trimmedReason),
                )
                reason.value = ""
                _messages.send("Decision recorded: ${decision.name}. Action committed by HUMAN.")
            } catch (error: CancellationException) {
                throw error
            } catch (error: DomainException) {
                _messages.send(error.message ?: "Could not record the decision.")
            } catch (error: Exception) {
                _messages.send(error.message ?: "Could not record the decision.")
            } finally {
                isSubmitting.value = false
            }
        }
    }

    fun buildAndShareExport() {
        val detail = uiState.value.detail
        if (detail == null) {
            viewModelScope.launch { _messages.send("No run selected to export.") }
            return
        }
        _sharePayloads.trySend(buildRunExport(detail))
    }
}
