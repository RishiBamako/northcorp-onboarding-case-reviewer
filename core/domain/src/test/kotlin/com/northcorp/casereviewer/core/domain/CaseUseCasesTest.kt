package com.northcorp.casereviewer.core.domain

import com.northcorp.casereviewer.core.domain.error.ReviewException
import com.northcorp.casereviewer.core.domain.error.ValidationException
import com.northcorp.casereviewer.core.domain.testing.FIXED_CLOCK
import com.northcorp.casereviewer.core.domain.testing.InMemoryCaseRepository
import com.northcorp.casereviewer.core.domain.testing.SequentialIdGenerator
import com.northcorp.casereviewer.core.domain.testing.TestDispatcherProvider
import com.northcorp.casereviewer.core.domain.testing.expectThrows
import com.northcorp.casereviewer.core.domain.testing.loadSample
import com.northcorp.casereviewer.core.domain.testing.loadSampleRaw
import com.northcorp.casereviewer.core.domain.usecase.CreateCaseUseCase
import com.northcorp.casereviewer.core.domain.usecase.ImportCaseUseCase
import com.northcorp.casereviewer.core.domain.validation.CaseValidator
import com.northcorp.casereviewer.core.model.AppJson
import com.northcorp.casereviewer.core.model.CaseSource
import com.northcorp.casereviewer.core.model.OnboardingCase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CaseUseCasesTest {

    private class Fixture(dispatcher: CoroutineDispatcher) {
        val caseRepository = InMemoryCaseRepository()
        val validator = CaseValidator()
        val idGenerator = SequentialIdGenerator()
        private val dispatchers = TestDispatcherProvider(dispatcher)
        val importCase = ImportCaseUseCase(caseRepository, validator, idGenerator, FIXED_CLOCK, dispatchers)
        val createCase = CreateCaseUseCase(caseRepository, validator, idGenerator, FIXED_CLOCK, dispatchers)
    }

    @Test
    fun `import rejects missing or false synthetic flag and malformed json`() = runTest {
        val fixture = Fixture(UnconfinedTestDispatcher(testScheduler))

        val falseRaw = AppJson.encodeToString(
            OnboardingCase.serializer(),
            loadSample("01-clean-approve").copy(isSynthetic = false),
        )
        val falseResult = expectThrows(ReviewException::class.java) { fixture.importCase(falseRaw) }
        assertEquals("SYNTHETIC_DATA_REQUIRED", falseResult.code)

        val raw = loadSampleRaw("01-clean-approve")
        val jsonObject = AppJson.parseToJsonElement(raw) as JsonObject
        val missingFlagRaw = JsonObject(jsonObject.filterKeys { it != "isSynthetic" }).toString()
        val missingResult = expectThrows(ReviewException::class.java) { fixture.importCase(missingFlagRaw) }
        assertEquals("SYNTHETIC_DATA_REQUIRED", missingResult.code)

        val malformed = expectThrows(ReviewException::class.java) { fixture.importCase("{not json") }
        assertEquals("INVALID_CASE_JSON", malformed.code)

        val schemaInvalid = expectThrows(ReviewException::class.java) { fixture.importCase("{\"isSynthetic\": true}") }
        assertEquals("INVALID_CASE_JSON", schemaInvalid.code)
    }

    @Test
    fun `import saves valid case and resolves id collision`() = runTest {
        val fixture = Fixture(UnconfinedTestDispatcher(testScheduler))
        val existing = loadSample("01-clean-approve")
        fixture.caseRepository.upsertCase(existing)

        val imported = fixture.importCase(loadSampleRaw("01-clean-approve"))

        assertNotEquals(existing.id, imported.id)
        assertTrue(imported.id.startsWith("case-test-"))
        assertEquals(CaseSource.IMPORTED, imported.source)
        assertTrue(imported.isSynthetic)
        assertEquals(2, fixture.caseRepository.countCases())
    }

    @Test
    fun `import rejects domain validation errors`() = runTest {
        val fixture = Fixture(UnconfinedTestDispatcher(testScheduler))
        val invalid = loadSample("01-clean-approve").copy(
            customer = loadSample("01-clean-approve").customer.copy(email = "not-an-email"),
        )
        val raw = AppJson.encodeToString(OnboardingCase.serializer(), invalid)

        val error = expectThrows(ValidationException::class.java) { fixture.importCase(raw) }

        assertTrue(error.errors.any { it.field == "customer.email" })
        assertEquals(0, fixture.caseRepository.countCases())
    }

    @Test
    fun `create assigns id and manual source and validates fields`() = runTest {
        val fixture = Fixture(UnconfinedTestDispatcher(testScheduler))
        val created = fixture.createCase(loadSample("01-clean-approve").copy(id = ""))
        assertTrue(created.id.startsWith("case-test-"))
        assertEquals(CaseSource.MANUAL, created.source)
        assertTrue(created.isSynthetic)
        assertEquals(1, fixture.caseRepository.countCases())

        val invalid = loadSample("01-clean-approve").copy(
            id = "",
            address = loadSample("01-clean-approve").address.copy(proofDate = "31-12-2026"),
        )
        val error = expectThrows(ValidationException::class.java) { fixture.createCase(invalid) }
        assertTrue(error.errors.any { it.field == "address.proofDate" })
    }

    @Test
    fun `all bundled sample cases are synthetic valid and complete`() {
        val validator = CaseValidator()
        val names = listOf(
            "01-clean-approve",
            "02-missing-documents",
            "03-identity-mismatch",
            "04-sanctions-hard-stop",
            "05-medium-risk-refer",
        )
        names.forEach { name ->
            val sample = loadSample(name)
            assertTrue("$name must be synthetic", sample.isSynthetic)
            assertTrue("$name validation: ${validator.validate(sample)}", validator.validate(sample).isEmpty())
            assertTrue("$name must contain documents", sample.documents.isNotEmpty())
            assertTrue("$name must have a customer", sample.customer.fullName.isNotBlank())
        }
    }
}
