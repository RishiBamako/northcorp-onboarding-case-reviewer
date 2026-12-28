package com.northcorp.casereviewer.core.domain

import com.northcorp.casereviewer.core.domain.error.ReviewException
import com.northcorp.casereviewer.core.domain.llm.DefaultLlmClientRouter
import com.northcorp.casereviewer.core.domain.llm.LlmClientRouter
import com.northcorp.casereviewer.core.domain.llm.MockLlmClient
import com.northcorp.casereviewer.core.domain.orchestrator.OrchestratorConfig
import com.northcorp.casereviewer.core.domain.orchestrator.RunOptions
import com.northcorp.casereviewer.core.domain.testing.FIXED_CLOCK
import com.northcorp.casereviewer.core.domain.testing.Harness
import com.northcorp.casereviewer.core.domain.testing.alwaysFailClient
import com.northcorp.casereviewer.core.domain.testing.approveDraftRecommendationClient
import com.northcorp.casereviewer.core.domain.testing.createHarness
import com.northcorp.casereviewer.core.domain.testing.expectThrows
import com.northcorp.casereviewer.core.domain.testing.failTimesClient
import com.northcorp.casereviewer.core.domain.testing.hangingClient
import com.northcorp.casereviewer.core.domain.testing.loadSample
import com.northcorp.casereviewer.core.domain.testing.malformedTimesClient
import com.northcorp.casereviewer.core.model.ActionStatus
import com.northcorp.casereviewer.core.model.ActionType
import com.northcorp.casereviewer.core.model.AgentError
import com.northcorp.casereviewer.core.model.AgentResult
import com.northcorp.casereviewer.core.model.AgentRole
import com.northcorp.casereviewer.core.model.AgentStatus
import com.northcorp.casereviewer.core.model.AuditEventType
import com.northcorp.casereviewer.core.model.AutonomyMode
import com.northcorp.casereviewer.core.model.CommittedBy
import com.northcorp.casereviewer.core.model.HumanDecisionInput
import com.northcorp.casereviewer.core.model.LlmProviderMode
import com.northcorp.casereviewer.core.model.Recommendation
import com.northcorp.casereviewer.core.model.RunStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OrchestratorTest {

    private fun testConfig(
        maxRetries: Int = 2,
        timeoutMs: Long = 1_000,
        retryBackoffMs: Long = 0,
        maxAgentSteps: Int = 30,
        enableMockFallback: Boolean = true,
    ) = OrchestratorConfig(
        maxRetries = maxRetries,
        timeoutMs = timeoutMs,
        retryBackoffMs = retryBackoffMs,
        maxAgentSteps = maxAgentSteps,
        enableMockFallback = enableMockFallback,
    )

    private fun TestScope.newHarness(
        router: LlmClientRouter = DefaultLlmClientRouter(MockLlmClient(), null),
        config: OrchestratorConfig = testConfig(),
    ): Harness = createHarness(
        dispatcher = StandardTestDispatcher(testScheduler),
        clock = FIXED_CLOCK,
        router = router,
        config = config,
    )

    @Test
    fun `clean case auto resolves in exception only and commits via action gateway`() = runTest {
        val harness = newHarness()
        val onboardingCase = harness.seedSample("01-clean-approve")

        val detail = harness.orchestrator.runReview(onboardingCase.id, AutonomyMode.EXCEPTION_ONLY)

        assertEquals(RunStatus.AUTO_RESOLVED, detail.run.status)
        assertEquals(Recommendation.APPROVE, detail.run.recommendation?.recommendation)
        assertFalse(detail.run.recommendation!!.requiresHumanAction)
        assertEquals(4, detail.agentResults.size)
        assertTrue(detail.agentResults.all { it.status == AgentStatus.OK })

        val action = detail.action
        assertNotNull(action)
        assertEquals(ActionStatus.COMMITTED, action?.status)
        assertEquals(CommittedBy.AUTO_POLICY, action?.committedBy)
        assertEquals(ActionType.APPROVE_CASE, action?.committedType)
        assertEquals("${detail.run.id}:commit", action?.idempotencyKey)
        assertNotNull(detail.run.finishedAt)

        val eventTypes = detail.auditEvents.map { it.type }
        listOf(
            AuditEventType.RUN_STARTED,
            AuditEventType.AGENT_COMPLETED,
            AuditEventType.RECOMMENDATION_PRODUCED,
            AuditEventType.ACTION_PROPOSED,
            AuditEventType.ACTION_COMMITTED,
            AuditEventType.AUTO_RESOLVED,
            AuditEventType.RUN_COMPLETED,
        ).forEach { required ->
            assertTrue("Expected audit event $required in $eventTypes", required in eventTypes)
        }
        assertTrue(detail.exceptionReasons.isEmpty())
    }

    @Test
    fun `human approval parks every run until a human decision commits the action`() = runTest {
        val harness = newHarness()
        val onboardingCase = harness.seedSample("01-clean-approve")

        val detail = harness.orchestrator.runReview(onboardingCase.id, AutonomyMode.HUMAN_APPROVAL)

        assertEquals(RunStatus.AWAITING_HUMAN_DECISION, detail.run.status)
        assertEquals(ActionStatus.PROPOSED, detail.action?.status)
        assertEquals(ActionType.APPROVE_CASE, detail.action?.proposedType)
        assertTrue(detail.auditEvents.none { it.type == AuditEventType.ACTION_COMMITTED })
        assertNull(detail.run.finishedAt)

        val invalidActor = expectThrows(ReviewException::class.java) {
            harness.orchestrator.submitHumanDecision(
                detail.run.id,
                HumanDecisionInput(decision = Recommendation.APPROVE, actor = "   "),
            )
        }
        assertEquals("INVALID_DECISION", invalidActor.code)

        val resolved = harness.orchestrator.submitHumanDecision(
            detail.run.id,
            HumanDecisionInput(
                decision = Recommendation.REFER,
                actor = "reviewer@example.test",
                reason = "Manual escalation",
            ),
        )
        assertEquals(RunStatus.HUMAN_RESOLVED, resolved.run.status)
        assertEquals(ActionStatus.COMMITTED, resolved.action?.status)
        assertEquals(CommittedBy.HUMAN, resolved.action?.committedBy)
        assertEquals(ActionType.ESCALATE_CASE, resolved.action?.committedType)
        assertEquals(1, resolved.humanDecisions.size)
        assertEquals("reviewer@example.test", resolved.humanDecisions.first().actor)
        assertEquals(Recommendation.REFER, resolved.humanDecisions.first().decision)

        val committedEvent = resolved.auditEvents.last { it.type == AuditEventType.ACTION_COMMITTED }
        assertTrue(committedEvent.payloadJson!!.contains("\"overridden\":true"))

        val duplicate = expectThrows(ReviewException::class.java) {
            harness.orchestrator.submitHumanDecision(
                detail.run.id,
                HumanDecisionInput(decision = Recommendation.APPROVE, actor = "reviewer@example.test"),
            )
        }
        assertEquals("RUN_NOT_AWAITING_HUMAN", duplicate.code)
    }

    @Test
    fun `exception only escalates every non clean sample without committing`() = runTest {
        val harness = newHarness()
        val expectations = listOf(
            "02-missing-documents" to Recommendation.REFER,
            "03-identity-mismatch" to Recommendation.REFER,
            "04-sanctions-hard-stop" to Recommendation.REJECT,
            "05-medium-risk-refer" to Recommendation.REFER,
        )

        expectations.forEach { (sampleName, expectedRecommendation) ->
            val onboardingCase = harness.seedSample(sampleName)
            val detail = harness.orchestrator.runReview(onboardingCase.id, AutonomyMode.EXCEPTION_ONLY)

            assertEquals(sampleName, expectedRecommendation, detail.run.recommendation?.recommendation)
            assertEquals(sampleName, RunStatus.ESCALATED_AWAITING_HUMAN, detail.run.status)
            assertEquals(sampleName, ActionStatus.PROPOSED, detail.action?.status)
            assertTrue("$sampleName should expose exception reasons", detail.exceptionReasons.isNotEmpty())
            assertTrue(
                "$sampleName must not auto commit",
                detail.auditEvents.none { it.type == AuditEventType.ACTION_COMMITTED },
            )
            val escalated = detail.auditEvents.last { it.type == AuditEventType.EXCEPTION_ESCALATED }
            assertTrue(escalated.payloadJson!!.contains("\"reasons\""))
        }
    }

    @Test
    fun `failing upstream agent retries then degrades recommendation to refer`() = runTest {
        val failing = alwaysFailClient(AgentRole.RISK_INDICATOR)
        val harness = newHarness(router = DefaultLlmClientRouter(failing, null))
        val onboardingCase = harness.seedSample("01-clean-approve")

        val detail = harness.orchestrator.runReview(onboardingCase.id, AutonomyMode.EXCEPTION_ONLY)

        val risk = detail.agentResults.single { it.agent == AgentRole.RISK_INDICATOR }
        assertEquals(AgentStatus.FAILED, risk.status)
        assertEquals("LLM_UNAVAILABLE", risk.error?.code)
        assertEquals(3, risk.meta.attempt)
        assertNull(risk.outputJson)
        assertNull(risk.verdict)

        val recommendation = detail.run.recommendation!!
        assertEquals(Recommendation.REFER, recommendation.recommendation)
        assertTrue(recommendation.policyNotes.contains("RULE_DEGRADED_INPUT"))
        assertTrue(recommendation.requiresHumanAction)

        assertEquals(RunStatus.ESCALATED_AWAITING_HUMAN, detail.run.status)
        assertEquals(ActionStatus.PROPOSED, detail.action?.status)
        val riskEvents = detail.auditEvents.filter { it.payloadJson?.contains("RISK_INDICATOR") == true }
        assertEquals(2, riskEvents.count { it.type == AuditEventType.AGENT_RETRY })
        assertEquals(3, riskEvents.count { it.type == AuditEventType.AGENT_ATTEMPT_FAILED })
        assertTrue(detail.auditEvents.any { it.type == AuditEventType.AGENT_FAILED })
        assertTrue(detail.exceptionReasons.any { it.contains("RISK_INDICATOR") })
    }

    @Test
    fun `transient agent failure is retried and succeeds on second attempt`() = runTest {
        val flaky = failTimesClient(AgentRole.RISK_INDICATOR, times = 1)
        val harness = newHarness(router = DefaultLlmClientRouter(flaky, null))
        val onboardingCase = harness.seedSample("01-clean-approve")

        val detail = harness.orchestrator.runReview(onboardingCase.id, AutonomyMode.EXCEPTION_ONLY)

        val risk = detail.agentResults.single { it.agent == AgentRole.RISK_INDICATOR }
        assertEquals(AgentStatus.OK, risk.status)
        assertEquals(2, risk.meta.attempt)
        assertEquals("PASS", risk.verdict?.name)
        assertEquals(RunStatus.AUTO_RESOLVED, detail.run.status)
        assertEquals(Recommendation.APPROVE, detail.run.recommendation?.recommendation)
        assertEquals(
            1,
            detail.auditEvents.count {
                it.type == AuditEventType.AGENT_RETRY && it.payloadJson?.contains("RISK_INDICATOR") == true
            },
        )
    }

    @Test
    fun `malformed model output is rejected and retried as an invalid output error`() = runTest {
        val harness = newHarness(
            router = DefaultLlmClientRouter(malformedTimesClient(AgentRole.DOCUMENT_COMPLETENESS, times = 1), null),
        )
        val onboardingCase = harness.seedSample("01-clean-approve")

        val detail = harness.orchestrator.runReview(onboardingCase.id, AutonomyMode.EXCEPTION_ONLY)

        val document = detail.agentResults.single { it.agent == AgentRole.DOCUMENT_COMPLETENESS }
        assertEquals(AgentStatus.OK, document.status)
        assertEquals(2, document.meta.attempt)
        assertTrue(
            detail.auditEvents.any {
                it.type == AuditEventType.AGENT_ATTEMPT_FAILED &&
                    it.payloadJson?.contains("INVALID_OUTPUT") == true
            },
        )
        assertEquals(RunStatus.AUTO_RESOLVED, detail.run.status)
    }

    @Test
    fun `persistently malformed output fails the agent and escalates safely`() = runTest {
        val harness = newHarness(
            router = DefaultLlmClientRouter(malformedTimesClient(AgentRole.DOCUMENT_COMPLETENESS, times = 10), null),
        )
        val onboardingCase = harness.seedSample("01-clean-approve")

        val detail = harness.orchestrator.runReview(onboardingCase.id, AutonomyMode.EXCEPTION_ONLY)

        val document = detail.agentResults.single { it.agent == AgentRole.DOCUMENT_COMPLETENESS }
        assertEquals(AgentStatus.FAILED, document.status)
        assertEquals("INVALID_OUTPUT", document.error?.code)
        assertEquals(3, document.meta.attempt)
        assertEquals(Recommendation.REFER, detail.run.recommendation?.recommendation)
        assertEquals(RunStatus.ESCALATED_AWAITING_HUMAN, detail.run.status)
    }

    @Test
    fun `hanging agent times out and workflow continues with refer`() = runTest {
        val harness = newHarness(
            router = DefaultLlmClientRouter(hangingClient(AgentRole.RISK_INDICATOR), null),
            config = testConfig(timeoutMs = 100),
        )
        val onboardingCase = harness.seedSample("01-clean-approve")

        val detail = harness.orchestrator.runReview(onboardingCase.id, AutonomyMode.EXCEPTION_ONLY)

        val risk = detail.agentResults.single { it.agent == AgentRole.RISK_INDICATOR }
        assertEquals(AgentStatus.FAILED, risk.status)
        assertEquals("AGENT_TIMEOUT", risk.error?.code)
        assertEquals(3, risk.meta.attempt)
        assertEquals(Recommendation.REFER, detail.run.recommendation?.recommendation)
        assertEquals(RunStatus.ESCALATED_AWAITING_HUMAN, detail.run.status)
    }

    @Test
    fun `remote provider failure falls back to deterministic mock and marks result degraded`() = runTest {
        val failingRemote = alwaysFailClient(AgentRole.RISK_INDICATOR)
        val harness = newHarness(router = DefaultLlmClientRouter(MockLlmClient(), failingRemote))
        val onboardingCase = harness.seedSample("01-clean-approve")

        val detail = harness.orchestrator.runReview(
            onboardingCase.id,
            AutonomyMode.EXCEPTION_ONLY,
            RunOptions(providerMode = LlmProviderMode.REMOTE),
        )

        val risk = detail.agentResults.single { it.agent == AgentRole.RISK_INDICATOR }
        assertEquals(AgentStatus.DEGRADED, risk.status)
        assertEquals("mock", risk.meta.provider)
        assertEquals(4, risk.meta.attempt)
        assertEquals("LLM_UNAVAILABLE", risk.error?.code)
        assertTrue(risk.reasons.first().contains("deterministic fallback used"))
        assertNotNull(risk.outputJson)

        assertTrue(detail.auditEvents.any { it.type == AuditEventType.AGENT_FALLBACK })
        assertTrue(detail.auditEvents.any { it.type == AuditEventType.AGENT_DEGRADED })
        val recommendation = detail.run.recommendation!!
        assertEquals(Recommendation.REFER, recommendation.recommendation)
        assertTrue(recommendation.policyNotes.contains("RULE_DEGRADED_INPUT"))
        assertEquals(RunStatus.ESCALATED_AWAITING_HUMAN, detail.run.status)
    }

    @Test
    fun `recommendation agent failure uses safe fallback refer or rejects on hard stop`() = runTest {
        val failing = alwaysFailClient(AgentRole.RECOMMENDATION)
        val harness = newHarness(router = DefaultLlmClientRouter(failing, null))

        val cleanCase = harness.seedSample("01-clean-approve")
        val cleanDetail = harness.orchestrator.runReview(cleanCase.id, AutonomyMode.EXCEPTION_ONLY)
        val cleanRecResult = cleanDetail.agentResults.single { it.agent == AgentRole.RECOMMENDATION }
        assertEquals(AgentStatus.DEGRADED, cleanRecResult.status)
        assertEquals("WARN", cleanRecResult.verdict?.name)
        assertEquals(Recommendation.REFER, cleanDetail.run.recommendation?.recommendation)
        assertTrue(cleanDetail.run.recommendation!!.policyNotes.contains("SAFE_FALLBACK"))
        assertTrue(cleanDetail.auditEvents.any { it.type == AuditEventType.RECOMMENDATION_FALLBACK })
        assertEquals(RunStatus.ESCALATED_AWAITING_HUMAN, cleanDetail.run.status)
        assertEquals(ActionStatus.PROPOSED, cleanDetail.action?.status)

        val sanctionsCase = harness.seedSample("04-sanctions-hard-stop")
        val sanctionsDetail = harness.orchestrator.runReview(sanctionsCase.id, AutonomyMode.EXCEPTION_ONLY)
        assertEquals(Recommendation.REJECT, sanctionsDetail.run.recommendation?.recommendation)
        assertTrue(sanctionsDetail.run.recommendation!!.policyNotes.contains("SAFE_FALLBACK"))
        assertEquals("FAIL", sanctionsDetail.agentResults.single { it.agent == AgentRole.RECOMMENDATION }.verdict?.name)
        assertEquals(RunStatus.ESCALATED_AWAITING_HUMAN, sanctionsDetail.run.status)
    }

    @Test
    fun `policy guard overrides an unsafe approve draft from the model`() = runTest {
        val harness = newHarness(router = DefaultLlmClientRouter(approveDraftRecommendationClient(), null))
        val onboardingCase = harness.seedSample("02-missing-documents")

        val detail = harness.orchestrator.runReview(onboardingCase.id, AutonomyMode.EXCEPTION_ONLY)

        val recommendation = detail.run.recommendation!!
        assertEquals(Recommendation.REFER, recommendation.recommendation)
        assertTrue(recommendation.policyNotes.any { it.startsWith("POLICY_GUARD") })
        assertTrue(recommendation.requiresHumanAction)
        assertEquals(RunStatus.ESCALATED_AWAITING_HUMAN, detail.run.status)
        assertEquals(ActionStatus.PROPOSED, detail.action?.status)
    }

    @Test
    fun `simulated failure injection is retried and escalated`() = runTest {
        val harness = newHarness()
        val onboardingCase = harness.seedSample("01-clean-approve")

        val detail = harness.orchestrator.runReview(
            onboardingCase.id,
            AutonomyMode.EXCEPTION_ONLY,
            RunOptions(simulatedFailures = setOf(AgentRole.IDENTITY_CONSISTENCY)),
        )

        val identity = detail.agentResults.single { it.agent == AgentRole.IDENTITY_CONSISTENCY }
        assertEquals(AgentStatus.FAILED, identity.status)
        assertEquals("SIMULATED_FAILURE", identity.error?.code)
        assertEquals(3, identity.meta.attempt)
        assertEquals(Recommendation.REFER, detail.run.recommendation?.recommendation)
        assertEquals(RunStatus.ESCALATED_AWAITING_HUMAN, detail.run.status)
    }

    @Test
    fun `step budget is an explicit termination condition`() = runTest {
        val harness = newHarness(config = testConfig(maxAgentSteps = 2))
        val onboardingCase = harness.seedSample("01-clean-approve")

        val detail = harness.orchestrator.runReview(onboardingCase.id, AutonomyMode.EXCEPTION_ONLY)

        assertTrue(detail.agentResults.any { it.error?.code == "STEP_BUDGET_EXCEEDED" })
        assertEquals(Recommendation.REFER, detail.run.recommendation?.recommendation)
        assertEquals(RunStatus.ESCALATED_AWAITING_HUMAN, detail.run.status)
    }

    @Test
    fun `unknown and non synthetic cases are rejected before a run starts`() = runTest {
        val harness = newHarness()
        val base = loadSample("01-clean-approve")
        harness.seed(base.copy(id = "not-synthetic", isSynthetic = false))

        val invalid = expectThrows(ReviewException::class.java) {
            harness.orchestrator.runReview("not-synthetic", AutonomyMode.EXCEPTION_ONLY)
        }
        assertEquals("INVALID_CASE", invalid.code)

        val missing = expectThrows(ReviewException::class.java) {
            harness.orchestrator.runReview("does-not-exist", AutonomyMode.EXCEPTION_ONLY)
        }
        assertEquals("CASE_NOT_FOUND", missing.code)
    }
}
