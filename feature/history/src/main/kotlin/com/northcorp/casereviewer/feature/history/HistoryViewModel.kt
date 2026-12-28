package com.northcorp.casereviewer.feature.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.northcorp.casereviewer.core.domain.usecase.ObserveAllRunsUseCase
import com.northcorp.casereviewer.core.model.ReviewRunSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class HistoryUiState(
    val isLoading: Boolean = true,
    val runs: List<ReviewRunSummary> = emptyList(),
)

@HiltViewModel
class HistoryViewModel @Inject constructor(
    observeAllRuns: ObserveAllRunsUseCase,
) : ViewModel() {

    val uiState: StateFlow<HistoryUiState> = observeAllRuns()
        .map { runs -> HistoryUiState(isLoading = false, runs = runs) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = HistoryUiState(),
        )
}
