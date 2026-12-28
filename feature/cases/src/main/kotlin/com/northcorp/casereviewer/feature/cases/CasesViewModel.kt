package com.northcorp.casereviewer.feature.cases

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.northcorp.casereviewer.core.domain.error.DomainException
import com.northcorp.casereviewer.core.domain.usecase.ImportCaseUseCase
import com.northcorp.casereviewer.core.domain.usecase.ObserveCasesUseCase
import com.northcorp.casereviewer.core.model.OnboardingCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface CasesEvent {
    data class Message(val text: String) : CasesEvent
    data class OpenCase(val caseId: String) : CasesEvent
}

data class CasesUiState(
    val isLoading: Boolean = true,
    val cases: List<OnboardingCase> = emptyList(),
    val isImporting: Boolean = false,
)

@HiltViewModel
class CasesViewModel @Inject constructor(
    observeCases: ObserveCasesUseCase,
    private val importCase: ImportCaseUseCase,
) : ViewModel() {

    private val importing = MutableStateFlow(false)
    private val _events = Channel<CasesEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    val uiState: StateFlow<CasesUiState> = combine(observeCases(), importing) { cases, isImporting ->
        CasesUiState(isLoading = false, cases = cases, isImporting = isImporting)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CasesUiState(),
    )

    fun importJson(rawJson: String) {
        if (importing.value) return
        viewModelScope.launch {
            importing.value = true
            try {
                val imported = importCase(rawJson)
                _events.send(
                    CasesEvent.Message("Imported synthetic case for ${imported.customer.fullName}."),
                )
                _events.send(CasesEvent.OpenCase(imported.id))
            } catch (error: CancellationException) {
                throw error
            } catch (error: DomainException) {
                _events.send(CasesEvent.Message(error.message ?: "Could not import case."))
            } catch (error: Exception) {
                _events.send(CasesEvent.Message(error.message ?: "Could not import case."))
            } finally {
                importing.value = false
            }
        }
    }

    fun showMessage(message: String) {
        viewModelScope.launch { _events.send(CasesEvent.Message(message)) }
    }
}
