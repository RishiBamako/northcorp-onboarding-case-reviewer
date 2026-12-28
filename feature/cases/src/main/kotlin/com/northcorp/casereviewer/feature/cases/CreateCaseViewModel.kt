package com.northcorp.casereviewer.feature.cases

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.northcorp.casereviewer.core.domain.error.DomainException
import com.northcorp.casereviewer.core.domain.error.ValidationException
import com.northcorp.casereviewer.core.domain.usecase.CreateCaseUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CreateCaseUiState(
    val form: CreateCaseForm = CreateCaseForm(),
    val isSaving: Boolean = false,
    val errors: List<String> = emptyList(),
    val createdCaseId: String? = null,
)

@HiltViewModel
class CreateCaseViewModel @Inject constructor(
    private val createCase: CreateCaseUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow(CreateCaseUiState())
    val uiState: StateFlow<CreateCaseUiState> = _uiState.asStateFlow()

    fun update(transform: (CreateCaseForm) -> CreateCaseForm) {
        _uiState.update { it.copy(form = transform(it.form), errors = emptyList()) }
    }

    fun submit() {
        val current = _uiState.value
        if (current.isSaving) return
        val form = current.form
        val parsingErrors = mutableListOf<String>()

        var annualIncome: Double? = null
        val incomeText = form.annualIncome.trim()
        if (incomeText.isNotEmpty()) {
            val parsed = incomeText.toDoubleOrNull()
            if (parsed == null) parsingErrors += "employment.annualIncome: Annual income must be a number." else annualIncome = parsed
        }

        var tenureMonths: Int? = null
        val tenureText = form.tenureMonths.trim()
        if (tenureText.isNotEmpty()) {
            val parsed = tenureText.toIntOrNull()
            if (parsed == null) parsingErrors += "employment.tenureMonths: Tenure must be a whole number of months." else tenureMonths = parsed
        }

        var priorRejections = 0
        val priorText = form.priorRejections.trim()
        if (priorText.isNotEmpty()) {
            val parsed = priorText.toIntOrNull()
            if (parsed == null) parsingErrors += "riskIndicators.priorRejections: Prior rejections must be a whole number." else priorRejections = parsed
        }

        if (parsingErrors.isNotEmpty()) {
            _uiState.update { it.copy(errors = parsingErrors) }
            return
        }

        val draft = form.toOnboardingCase(
            annualIncome = annualIncome,
            tenureMonths = tenureMonths,
            priorRejections = priorRejections,
        )
        _uiState.update { it.copy(isSaving = true, errors = emptyList()) }
        viewModelScope.launch {
            try {
                val created = createCase(draft)
                _uiState.update { it.copy(isSaving = false, createdCaseId = created.id) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: ValidationException) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        errors = error.errors.map { validationError -> "${validationError.field}: ${validationError.message}" },
                    )
                }
            } catch (error: DomainException) {
                _uiState.update { it.copy(isSaving = false, errors = listOf(error.message ?: "Could not create case.")) }
            } catch (error: Exception) {
                _uiState.update { it.copy(isSaving = false, errors = listOf(error.message ?: "Could not create case.")) }
            }
        }
    }

    fun consumeCreatedCase() {
        _uiState.update { it.copy(createdCaseId = null) }
    }
}
