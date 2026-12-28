package com.northcorp.casereviewer.core.domain.usecase

import com.northcorp.casereviewer.core.domain.di.DispatcherProvider
import com.northcorp.casereviewer.core.domain.di.IdGenerator
import com.northcorp.casereviewer.core.domain.error.ReviewException
import com.northcorp.casereviewer.core.domain.error.ValidationException
import com.northcorp.casereviewer.core.domain.repository.CaseRepository
import com.northcorp.casereviewer.core.domain.validation.CaseValidator
import com.northcorp.casereviewer.core.model.AppJson
import com.northcorp.casereviewer.core.model.CaseSource
import com.northcorp.casereviewer.core.model.OnboardingCase
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

class ObserveCasesUseCase @Inject constructor(
    private val caseRepository: CaseRepository,
) {
    operator fun invoke(): Flow<List<OnboardingCase>> = caseRepository.observeCases()
}

class ObserveCaseUseCase @Inject constructor(
    private val caseRepository: CaseRepository,
) {
    operator fun invoke(caseId: String): Flow<OnboardingCase?> = caseRepository.observeCase(caseId)
}

class GetCaseUseCase @Inject constructor(
    private val caseRepository: CaseRepository,
) {
    suspend operator fun invoke(caseId: String): OnboardingCase? = caseRepository.getCase(caseId)
}

class CreateCaseUseCase @Inject constructor(
    private val caseRepository: CaseRepository,
    private val caseValidator: CaseValidator,
    private val idGenerator: IdGenerator,
    private val clock: Clock,
    private val dispatchers: DispatcherProvider,
) {
    suspend operator fun invoke(draft: OnboardingCase): OnboardingCase = withContext(dispatchers.io) {
        val case = draft.copy(
            id = idGenerator.newId("case"),
            isSynthetic = true,
            createdAt = clock.instant().toString(),
            source = CaseSource.MANUAL,
        )
        val errors = caseValidator.validate(case)
        if (errors.isNotEmpty()) throw ValidationException(errors)
        caseRepository.upsertCase(case)
        case
    }
}

class ImportCaseUseCase @Inject constructor(
    private val caseRepository: CaseRepository,
    private val caseValidator: CaseValidator,
    private val idGenerator: IdGenerator,
    private val clock: Clock,
    private val dispatchers: DispatcherProvider,
) {
    suspend operator fun invoke(rawJson: String): OnboardingCase = withContext(dispatchers.io) {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            throw ReviewException("INVALID_CASE_JSON", "Case JSON is empty.")
        }
        val element = try {
            AppJson.parseToJsonElement(trimmed)
        } catch (error: SerializationException) {
            throw ReviewException(
                "INVALID_CASE_JSON",
                "Case JSON could not be parsed: ${error.message ?: "malformed JSON"}",
            )
        }
        val obj = element as? JsonObject
            ?: throw ReviewException("INVALID_CASE_JSON", "Case JSON must be an object.")
        val syntheticFlag = (obj["isSynthetic"] as? JsonPrimitive)?.booleanOrNull == true
        if (!syntheticFlag) {
            throw ReviewException(
                "SYNTHETIC_DATA_REQUIRED",
                "Only synthetic cases with isSynthetic=true can be imported.",
            )
        }

        val parsed = try {
            AppJson.decodeFromString(OnboardingCase.serializer(), trimmed)
        } catch (error: SerializationException) {
            throw ReviewException(
                "INVALID_CASE_JSON",
                "Case JSON does not match the expected schema: ${error.message ?: "invalid input"}",
            )
        }

        val requestedId = parsed.id.takeIf { it.isNotBlank() } ?: idGenerator.newId("case")
        val finalId = if (caseRepository.getCase(requestedId) == null) {
            requestedId
        } else {
            idGenerator.newId("case")
        }
        val case = parsed.copy(
            id = finalId,
            isSynthetic = true,
            createdAt = parsed.createdAt ?: clock.instant().toString(),
            source = CaseSource.IMPORTED,
        )
        val errors = caseValidator.validate(case)
        if (errors.isNotEmpty()) throw ValidationException(errors)
        caseRepository.upsertCase(case)
        case
    }
}
