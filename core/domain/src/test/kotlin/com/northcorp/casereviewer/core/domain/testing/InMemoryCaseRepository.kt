package com.northcorp.casereviewer.core.domain.testing

import com.northcorp.casereviewer.core.domain.di.DispatcherProvider
import com.northcorp.casereviewer.core.domain.di.IdGenerator
import com.northcorp.casereviewer.core.domain.repository.CaseRepository
import com.northcorp.casereviewer.core.model.OnboardingCase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

class InMemoryCaseRepository : CaseRepository {
    private val cases = MutableStateFlow<Map<String, OnboardingCase>>(emptyMap())

    override fun observeCases(): Flow<List<OnboardingCase>> =
        cases.map { map -> map.values.sortedBy { it.customer.fullName } }

    override fun observeCase(id: String): Flow<OnboardingCase?> = cases.map { it[id] }

    override suspend fun getCase(id: String): OnboardingCase? = cases.value[id]

    fun getCaseSnapshot(id: String): OnboardingCase? = cases.value[id]

    override suspend fun upsertCase(case: OnboardingCase) {
        cases.update { it + (case.id to case) }
    }

    override suspend fun countCases(): Int = cases.value.size
}

class TestDispatcherProvider(
    private val dispatcher: CoroutineDispatcher,
) : DispatcherProvider {
    override val io: CoroutineDispatcher = dispatcher
    override val default: CoroutineDispatcher = dispatcher
    override val main: CoroutineDispatcher = dispatcher
}

class SequentialIdGenerator : IdGenerator {
    private var counter = 0

    override fun newId(prefix: String): String {
        counter += 1
        return "$prefix-test-$counter"
    }
}
