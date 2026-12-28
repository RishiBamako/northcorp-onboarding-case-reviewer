package com.northcorp.casereviewer.core.domain

import com.northcorp.casereviewer.core.domain.error.ActionGatewayException
import com.northcorp.casereviewer.core.domain.error.ReviewException
import com.northcorp.casereviewer.core.domain.gateway.ActionGateway
import com.northcorp.casereviewer.core.domain.gateway.CommitAuthority
import com.northcorp.casereviewer.core.domain.repository.ReviewRepository
import com.northcorp.casereviewer.core.model.ActionStatus
import com.northcorp.casereviewer.core.model.ActionType
import com.northcorp.casereviewer.core.model.AuditEventType
import com.northcorp.casereviewer.core.model.AutonomyMode
import com.northcorp.casereviewer.core.model.CommittedBy
import com.northcorp.casereviewer.core.model.Recommendation
import com.northcorp.casereviewer.core.model.RecommendationBasis
import com.northcorp.casereviewer.core.model.RecommendationOutput
import com.northcorp.casereviewer.core.model.ReviewRun
import com.northcorp.casereviewer.core.model.RunStatus
import com.northcorp.casereviewer.core.domain.testing.FIXED_CLOCK
import com.northcorp.casereviewer.core.domain.testing.InMemoryCaseRepository
import com.northcorp.casereviewer.core.domain.testing.InMemoryReviewRepository
import com.northcorp.casereviewer.core.domain.testing.expectThrows
import com.northcorp.casereviewer.core.domain.testing.loadSample
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionGatewayTest {

    private class Fixture {
        val caseRepository = InMemoryCaseRepository()
        val reviewRepository = InMemoryReviewRepository(FIXED_CLOCK, caseRepository)
        val gateway = ActionGateway(reviewRepository, FIXED_CLOCK)
    }

    private fun recommendationOutput(
        recommendation: Recommendation,
        requiresHumanAction: Boolean = false,
    ) = RecommendationOutput(
        recommendation = recommendation,
        rationale = listOf("test recommendation"),
        basis = listOf(RecommendationBasis(com.northcorp.casereviewer.core.model.AgentRole.RISK_INDICATOR, "ok")),
        confidence = 0.95,
        requiresHumanAction = requiresHumanAction,
        policyNotes = listOf("TEST"),
    )

    private suspend fun Fixture.seedRun(
        runId: String,
        mode: AutonomyMode,
        status: RunStatus = RunStatus.RUNNING,
        recommendation: RecommendationOutput? = recommendationOutput(Recommendation.APPROVE),
    ): ReviewRun {
        val onboardingCase = loadSample("01-clean-approve")
        caseRepository.upsertCase(onboardingCase)
        val run = ReviewRun(
            id = runId,
            caseId = onboardingCase.id,
            autonomyMode = mode,
            status = status,
            recommendation = recommendation,
            createdAt = FIXED_CLOCK.instant().toString(),
        )
        reviewRepository.insertRun(run)
        return run
    }

    @Test
    fun `auto commit allowed only for clean approve in exception only mode`() = runTest {
        val fixture = Fixture()
        fixture.seedRun("run-auto", AutonomyMode.EXCEPTION_ONLY)
        val action = fixture.gateway.proposeAction("run-auto", ActionType.APPROVE_CASE)
        assertEquals(ActionStatus.PROPOSED, action.status)

        val committed = fixture.gateway.commitAction(action.id, CommitAuthority.AutoPolicy)
        assertEquals(ActionStatus.COMMITTED, committed.status)
        assertEquals(ActionType.APPROVE_CASE, committed.committedType)
        assertEquals(CommittedBy.AUTO_POLICY, committed.committedBy)
        assertEquals("run-auto:commit", committed.idempotencyKey)
        assertNotNull(committed.committedAt)

        val detail = fixture.reviewRepository.getRunDetail("run-auto")!!
        val committedEvent = detail.auditEvents.last { it.type == AuditEventType.ACTION_COMMITTED }
        assertTrue(committedEvent.payloadJson!!.contains("\"overridden\":false"))

        val duplicate = expectThrows(ActionGatewayException::class.java) {
            fixture.gateway.commitAction(action.id, CommitAuthority.AutoPolicy)
        }
        assertEquals("ACTION_ALREADY_FINALISED", duplicate.code)
    }

    @Test
    fun `auto commit blocked in human approval and for non clean recommendations`() = runTest {
        val fixture = Fixture()
        fixture.seedRun("run-human-mode", AutonomyMode.HUMAN_APPROVAL)
        val action1 = fixture.gateway.proposeAction("run-human-mode", ActionType.APPROVE_CASE)
        val blocked1 = expectThrows(ActionGatewayException::class.java) {
            fixture.gateway.commitAction(action1.id, CommitAuthority.AutoPolicy)
        }
        assertEquals("AUTO_COMMIT_NOT_ALLOWED", blocked1.code)
        assertEquals(ActionStatus.PROPOSED, fixture.gateway.let { fixture.reviewRepository.getAction(action1.id) }?.status)

        fixture.seedRun(
            "run-refer",
            AutonomyMode.EXCEPTION_ONLY,
            recommendation = recommendationOutput(Recommendation.REFER, requiresHumanAction = true),
        )
        val action2 = fixture.gateway.proposeAction("run-refer", ActionType.ESCALATE_CASE)
        val blocked2 = expectThrows(ActionGatewayException::class.java) {
            fixture.gateway.commitAction(action2.id, CommitAuthority.AutoPolicy)
        }
        assertEquals("AUTO_COMMIT_NOT_ALLOWED", blocked2.code)

        fixture.seedRun(
            "run-approve-flag",
            AutonomyMode.EXCEPTION_ONLY,
            recommendation = recommendationOutput(Recommendation.APPROVE, requiresHumanAction = true),
        )
        val action3 = fixture.gateway.proposeAction("run-approve-flag", ActionType.APPROVE_CASE)
        val blocked3 = expectThrows(ActionGatewayException::class.java) {
            fixture.gateway.commitAction(action3.id, CommitAuthority.AutoPolicy)
        }
        assertEquals("AUTO_COMMIT_NOT_ALLOWED", blocked3.code)

        val detail = fixture.reviewRepository.getRunDetail("run-human-mode")!!
        assertEquals(1, detail.auditEvents.count { it.type == AuditEventType.ACTION_BLOCKED })
    }

    @Test
    fun `human commit requires awaiting human state and records overrides`() = runTest {
        val fixture = Fixture()
        fixture.seedRun("run-manual", AutonomyMode.HUMAN_APPROVAL)
        val action = fixture.gateway.proposeAction("run-manual", ActionType.APPROVE_CASE)

        val tooEarly = expectThrows(ActionGatewayException::class.java) {
            fixture.gateway.commitAction(
                action.id,
                CommitAuthority.Human("reviewer@example.test", Recommendation.REFER, "not yet"),
            )
        }
        assertEquals("HUMAN_DECISION_NOT_ALLOWED", tooEarly.code)

        fixture.reviewRepository.updateRunStatus("run-manual", RunStatus.AWAITING_HUMAN_DECISION, null)
        val committed = fixture.gateway.commitAction(
            action.id,
            CommitAuthority.Human("reviewer@example.test", Recommendation.REFER, "needs manual review"),
        )
        assertEquals(ActionStatus.COMMITTED, committed.status)
        assertEquals(ActionType.ESCALATE_CASE, committed.committedType)
        assertEquals(CommittedBy.HUMAN, committed.committedBy)

        val detail = fixture.reviewRepository.getRunDetail("run-manual")!!
        val committedEvent = detail.auditEvents.last { it.type == AuditEventType.ACTION_COMMITTED }
        assertTrue(committedEvent.payloadJson!!.contains("\"overridden\":true"))

        val duplicate = expectThrows(ActionGatewayException::class.java) {
            fixture.gateway.commitAction(
                action.id,
                CommitAuthority.Human("reviewer@example.test", Recommendation.APPROVE, null),
            )
        }
        assertEquals("ACTION_ALREADY_FINALISED", duplicate.code)
    }

    @Test
    fun `propose action is idempotent per run and unknown action fails`() = runTest {
        val fixture = Fixture()
        fixture.seedRun("run-idem", AutonomyMode.HUMAN_APPROVAL)
        val first = fixture.gateway.proposeAction("run-idem", ActionType.APPROVE_CASE)
        val second = fixture.gateway.proposeAction("run-idem", ActionType.APPROVE_CASE)
        assertEquals(first.id, second.id)

        val missing = expectThrows(ActionGatewayException::class.java) {
            fixture.gateway.commitAction("does-not-exist", CommitAuthority.AutoPolicy)
        }
        assertEquals("ACTION_NOT_FOUND", missing.code)
    }
}
