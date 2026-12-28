package com.northcorp.casereviewer.core.domain

import com.northcorp.casereviewer.core.domain.agents.AgentContext
import com.northcorp.casereviewer.core.domain.agents.DocumentCompletenessAgent
import com.northcorp.casereviewer.core.domain.agents.RecommendationAgent
import com.northcorp.casereviewer.core.domain.error.AgentExecException
import com.northcorp.casereviewer.core.domain.llm.LlmRequest
import com.northcorp.casereviewer.core.domain.llm.LlmResponse
import com.northcorp.casereviewer.core.domain.policy.REQUIRED_DOCUMENT_KINDS
import com.northcorp.casereviewer.core.domain.testing.TestLlmClient
import com.northcorp.casereviewer.core.domain.testing.expectThrows
import com.northcorp.casereviewer.core.domain.testing.loadSample
import com.northcorp.casereviewer.core.model.AgentMeta
import com.northcorp.casereviewer.core.model.AgentResult
import com.northcorp.casereviewer.core.model.AgentRole
import com.northcorp.casereviewer.core.model.AgentStatus
import com.northcorp.casereviewer.core.model.AppJson
import com.northcorp.casereviewer.core.model.DocumentCompletenessInput
import com.northcorp.casereviewer.core.model.DocumentCompletenessOutput
import com.northcorp.casereviewer.core.model.IdentityConsistencyOutput
import com.northcorp.casereviewer.core.model.Recommendation
import com.northcorp.casereviewer.core.model.RecommendationAgentInput
import com.northcorp.casereviewer.core.model.RecommendationOutput
import com.northcorp.casereviewer.core.model.RiskBand
import com.northcorp.casereviewer.core.model.RiskIndicatorOutput
import com.northcorp.casereviewer.core.model.Verdict
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentContractTest {

    private val now = "2026-12-28T09:00:00Z"

    private fun validDocumentInput(): DocumentCompletenessInput {
        val sample = loadSample("01-clean-approve")
        return DocumentCompletenessInput(
            requiredKinds = REQUIRED_DOCUMENT_KINDS,
            documents = sample.documents,
            identityExpiryDate = sample.identity.expiryDate,
            proofType = sample.address.proofType,
            proofDate = sample.address.proofDate,
            now = now,
        )
    }

    @Test
    fun `invalid agent input is rejected before the model is called`() = runTest {
        val calls = AtomicInteger(0)
        val client = TestLlmClient("counting") {
            calls.incrementAndGet()
            LlmResponse("counting", "{}")
        }
        val invalidInput = DocumentCompletenessInput(
            requiredKinds = emptyList(),
            documents = emptyList(),
            identityExpiryDate = "not-a-date",
            proofType = loadSample("01-clean-approve").address.proofType,
            proofDate = null,
            now = "not-an-instant",
        )
        val ctx = AgentContext("run-1", Instant.parse(now), client)

        val error = expectThrows(AgentExecException::class.java) {
            DocumentCompletenessAgent().execute(invalidInput, ctx)
        }

        assertEquals("INVALID_INPUT", error.code)
        assertFalse(error.retryable)
        assertEquals(0, calls.get())
    }

    @Test
    fun `malformed and out of range model outputs are retryable invalid output errors`() = runTest {
        val input = validDocumentInput()

        val malformedClient = TestLlmClient("malformed") { LlmResponse("malformed", "{not json") }
        val malformed = expectThrows(AgentExecException::class.java) {
            DocumentCompletenessAgent().execute(input, AgentContext("run-2", Instant.parse(now), malformedClient))
        }
        assertEquals("INVALID_OUTPUT", malformed.code)
        assertTrue(malformed.retryable)

        val outOfRange = DocumentCompletenessOutput(
            requiredKinds = REQUIRED_DOCUMENT_KINDS,
            providedKinds = REQUIRED_DOCUMENT_KINDS,
            missing = emptyList(),
            unreadable = emptyList(),
            expired = emptyList(),
            stale = emptyList(),
            completenessScore = 250,
        )
        val rangeClient = TestLlmClient("range") {
            LlmResponse("range", AppJson.encodeToString(DocumentCompletenessOutput.serializer(), outOfRange))
        }
        val rangeError = expectThrows(AgentExecException::class.java) {
            DocumentCompletenessAgent().execute(input, AgentContext("run-3", Instant.parse(now), rangeClient))
        }
        assertEquals("INVALID_OUTPUT", rangeError.code)
        assertTrue(rangeError.retryable)

        val wrongEnumClient = TestLlmClient("wrong-enum") {
            LlmResponse(
                "wrong-enum",
                """{"riskScore": 10, "band": "EXTREME", "factors": [], "hardStop": false}""",
            )
        }
        val wrongEnumError = expectThrows(AgentExecException::class.java) {
            com.northcorp.casereviewer.core.domain.agents.RiskIndicatorAgent().execute(
                com.northcorp.casereviewer.core.model.RiskIndicatorInput(
                    riskIndicators = loadSample("01-clean-approve").riskIndicators,
                    employment = com.northcorp.casereviewer.core.model.EmploymentRiskInput(
                        status = loadSample("01-clean-approve").employment.status,
                    ),
                ),
                AgentContext("run-4", Instant.parse(now), wrongEnumClient),
            )
        }
        assertEquals("INVALID_OUTPUT", wrongEnumError.code)
        assertTrue(wrongEnumError.retryable)
    }

    @Test
    fun `recommendation agent guards an unsafe approve draft and returns typed refer`() = runTest {
        val meta = AgentMeta(now, now, 1, 1, "scripted")
        val failedDoc = AgentResult<DocumentCompletenessOutput>(
            agent = AgentRole.DOCUMENT_COMPLETENESS,
            status = AgentStatus.FAILED,
            verdict = null,
            confidence = 0.0,
            output = null,
            reasons = listOf("agent failed"),
            evidence = emptyList(),
            meta = meta,
        )
        val identity = AgentResult(
            agent = AgentRole.IDENTITY_CONSISTENCY,
            status = AgentStatus.OK,
            verdict = Verdict.PASS,
            confidence = 0.95,
            output = IdentityConsistencyOutput(
                nameMatch = true,
                dobMatch = true,
                expired = false,
                addressConsistent = true,
                selfieProvided = true,
                mismatches = emptyList(),
                confidence = 0.95,
            ),
            reasons = listOf("Identity details are consistent."),
            evidence = emptyList(),
            meta = meta,
        )
        val risk = AgentResult(
            agent = AgentRole.RISK_INDICATOR,
            status = AgentStatus.OK,
            verdict = Verdict.PASS,
            confidence = 0.92,
            output = RiskIndicatorOutput(
                riskScore = 0,
                band = RiskBand.LOW,
                factors = emptyList(),
                hardStop = false,
            ),
            reasons = listOf("Low risk."),
            evidence = emptyList(),
            meta = meta,
        )
        val input = RecommendationAgentInput(
            documentCompleteness = failedDoc,
            identityConsistency = identity,
            riskIndicator = risk,
        )
        val draft = RecommendationOutput(
            recommendation = Recommendation.APPROVE,
            rationale = listOf("Model draft says approve."),
            basis = emptyList(),
            confidence = 0.99,
            requiresHumanAction = false,
            policyNotes = emptyList(),
        )
        val client = TestLlmClient("draft") { request: LlmRequest ->
            assertTrue(request.input.toString().contains("documentCompleteness"))
            LlmResponse("draft", AppJson.encodeToString(RecommendationOutput.serializer(), draft))
        }

        val outcome = RecommendationAgent().execute(
            input,
            AgentContext("run-5", Instant.parse(now), client),
        )

        assertEquals(Recommendation.REFER, outcome.output.recommendation)
        assertEquals(Verdict.WARN, outcome.verdict)
        assertTrue(outcome.output.requiresHumanAction)
        assertTrue(outcome.output.policyNotes.any { it.startsWith("POLICY_GUARD") })
    }
}
