package com.northcorp.casereviewer.core.domain

import com.northcorp.casereviewer.core.domain.policy.buildFallbackRecommendation
import com.northcorp.casereviewer.core.domain.policy.deriveRecommendation
import com.northcorp.casereviewer.core.domain.policy.determineDocumentVerdict
import com.northcorp.casereviewer.core.domain.policy.determineIdentityVerdict
import com.northcorp.casereviewer.core.domain.policy.determineRiskVerdict
import com.northcorp.casereviewer.core.domain.policy.guardRecommendation
import com.northcorp.casereviewer.core.domain.policy.namesMatch
import com.northcorp.casereviewer.core.model.AgentError
import com.northcorp.casereviewer.core.model.AgentMeta
import com.northcorp.casereviewer.core.model.AgentResult
import com.northcorp.casereviewer.core.model.AgentRole
import com.northcorp.casereviewer.core.model.AgentStatus
import com.northcorp.casereviewer.core.model.DocumentCompletenessOutput
import com.northcorp.casereviewer.core.model.IdentityConsistencyOutput
import com.northcorp.casereviewer.core.model.Recommendation
import com.northcorp.casereviewer.core.model.RecommendationAgentInput
import com.northcorp.casereviewer.core.model.RecommendationBasis
import com.northcorp.casereviewer.core.model.RecommendationOutput
import com.northcorp.casereviewer.core.model.RiskBand
import com.northcorp.casereviewer.core.model.RiskIndicatorOutput
import com.northcorp.casereviewer.core.model.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PolicyTest {

    private val required = listOf("IDENTITY_DOCUMENT", "PROOF_OF_ADDRESS", "SELFIE")

    private fun cleanDocOutput() = DocumentCompletenessOutput(
        requiredKinds = required,
        providedKinds = required,
        missing = emptyList(),
        unreadable = emptyList(),
        expired = emptyList(),
        stale = emptyList(),
        completenessScore = 100,
    )

    private fun cleanIdentityOutput() = IdentityConsistencyOutput(
        nameMatch = true,
        dobMatch = true,
        expired = false,
        addressConsistent = true,
        selfieProvided = true,
        mismatches = emptyList(),
        confidence = 0.95,
    )

    private fun cleanRiskOutput() = RiskIndicatorOutput(
        riskScore = 0,
        band = RiskBand.LOW,
        factors = emptyList(),
        hardStop = false,
    )

    private fun <O> result(
        agent: AgentRole,
        verdict: Verdict,
        output: O?,
        status: AgentStatus = AgentStatus.OK,
        confidence: Double = 0.9,
        reasons: List<String> = listOf("ok"),
        error: AgentError? = null,
    ): AgentResult<O> = AgentResult(
        agent = agent,
        status = status,
        verdict = if (status == AgentStatus.OK) verdict else null,
        confidence = confidence,
        output = output,
        reasons = reasons,
        evidence = emptyList(),
        error = error,
        meta = AgentMeta("2026-12-28T09:00:00Z", "2026-12-28T09:00:00Z", 1, 1, "mock"),
    )

    private fun cleanInput(
        doc: AgentResult<DocumentCompletenessOutput> = result(
            AgentRole.DOCUMENT_COMPLETENESS,
            Verdict.PASS,
            cleanDocOutput(),
            confidence = 0.97,
        ),
        identity: AgentResult<IdentityConsistencyOutput> = result(
            AgentRole.IDENTITY_CONSISTENCY,
            Verdict.PASS,
            cleanIdentityOutput(),
            confidence = 0.95,
        ),
        risk: AgentResult<RiskIndicatorOutput> = result(
            AgentRole.RISK_INDICATOR,
            Verdict.PASS,
            cleanRiskOutput(),
            confidence = 0.92,
        ),
    ) = RecommendationAgentInput(doc, identity, risk)

    @Test
    fun `document verdict fails on missing unreadable or expired and warns on stale`() {
        assertEquals(Verdict.PASS, determineDocumentVerdict(cleanDocOutput()).verdict)
        assertEquals(
            Verdict.WARN,
            determineDocumentVerdict(cleanDocOutput().copy(stale = listOf("PROOF_OF_ADDRESS"))).verdict,
        )
        assertEquals(
            Verdict.FAIL,
            determineDocumentVerdict(cleanDocOutput().copy(missing = listOf("SELFIE"))).verdict,
        )
        assertEquals(
            Verdict.FAIL,
            determineDocumentVerdict(cleanDocOutput().copy(unreadable = listOf("PROOF_OF_ADDRESS"))).verdict,
        )
        assertEquals(
            Verdict.FAIL,
            determineDocumentVerdict(cleanDocOutput().copy(expired = listOf("IDENTITY_DOCUMENT"))).verdict,
        )
    }

    @Test
    fun `identity verdict fails on name dob or expiry and warns on address or selfie`() {
        assertEquals(Verdict.PASS, determineIdentityVerdict(cleanIdentityOutput()).verdict)
        assertEquals(
            Verdict.WARN,
            determineIdentityVerdict(cleanIdentityOutput().copy(selfieProvided = false)).verdict,
        )
        assertEquals(
            Verdict.WARN,
            determineIdentityVerdict(cleanIdentityOutput().copy(addressConsistent = false)).verdict,
        )
        assertEquals(
            Verdict.FAIL,
            determineIdentityVerdict(cleanIdentityOutput().copy(nameMatch = false)).verdict,
        )
        assertEquals(
            Verdict.FAIL,
            determineIdentityVerdict(cleanIdentityOutput().copy(dobMatch = false)).verdict,
        )
        assertEquals(
            Verdict.FAIL,
            determineIdentityVerdict(cleanIdentityOutput().copy(expired = true)).verdict,
        )
    }

    @Test
    fun `risk verdict bands and hard stop`() {
        assertEquals(Verdict.PASS, determineRiskVerdict(cleanRiskOutput()).verdict)
        assertEquals(
            Verdict.WARN,
            determineRiskVerdict(cleanRiskOutput().copy(riskScore = 30, band = RiskBand.MEDIUM)).verdict,
        )
        assertEquals(
            Verdict.FAIL,
            determineRiskVerdict(cleanRiskOutput().copy(riskScore = 70, band = RiskBand.HIGH)).verdict,
        )
        assertEquals(
            Verdict.FAIL,
            determineRiskVerdict(cleanRiskOutput().copy(hardStop = true, riskScore = 60, band = RiskBand.HIGH)).verdict,
        )
    }

    @Test
    fun `recommendation approves only when all upstream results are ok and pass`() {
        val output = deriveRecommendation(cleanInput())
        assertEquals(Recommendation.APPROVE, output.recommendation)
        assertEquals(listOf("RULE_ALL_PASS"), output.policyNotes)
        assertFalse(output.requiresHumanAction)
        assertEquals(3, output.basis.size)
        assertTrue(output.confidence in 0.9..0.97)
    }

    @Test
    fun `warn leads to refer and failed upstream leading to refer`() {
        val warned = deriveRecommendation(
            cleanInput(
                risk = result(
                    AgentRole.RISK_INDICATOR,
                    Verdict.WARN,
                    cleanRiskOutput().copy(riskScore = 25, band = RiskBand.MEDIUM),
                    reasons = listOf("Medium risk band"),
                ),
            ),
        )
        assertEquals(Recommendation.REFER, warned.recommendation)
        assertTrue(warned.policyNotes.contains("RULE_UPSTREAM_WARN"))
        assertTrue(warned.requiresHumanAction)

        val failed = deriveRecommendation(
            cleanInput(
                doc = result(
                    AgentRole.DOCUMENT_COMPLETENESS,
                    Verdict.FAIL,
                    cleanDocOutput().copy(missing = listOf("SELFIE")),
                    reasons = listOf("Missing required documents"),
                ),
            ),
        )
        assertEquals(Recommendation.REFER, failed.recommendation)
        assertTrue(failed.policyNotes.contains("RULE_UPSTREAM_FAIL"))
    }

    @Test
    fun `degraded upstream produces refer and hard stop still rejects`() {
        val degraded = deriveRecommendation(
            cleanInput(
                identity = result(
                    AgentRole.IDENTITY_CONSISTENCY,
                    Verdict.PASS,
                    null,
                    status = AgentStatus.FAILED,
                    confidence = 0.0,
                    reasons = listOf("failed"),
                    error = AgentError("AGENT_TIMEOUT", "timed out", true),
                ),
            ),
        )
        assertEquals(Recommendation.REFER, degraded.recommendation)
        assertTrue(degraded.policyNotes.contains("RULE_DEGRADED_INPUT"))
        assertTrue(degraded.requiresHumanAction)

        val hardStop = deriveRecommendation(
            cleanInput(
                doc = result(
                    AgentRole.DOCUMENT_COMPLETENESS,
                    Verdict.FAIL,
                    null,
                    status = AgentStatus.FAILED,
                    confidence = 0.0,
                    reasons = listOf("failed"),
                ),
                risk = result(
                    AgentRole.RISK_INDICATOR,
                    Verdict.FAIL,
                    cleanRiskOutput().copy(hardStop = true, riskScore = 60, band = RiskBand.HIGH),
                    confidence = 0.99,
                    reasons = listOf("Sanctions hit"),
                ),
            ),
        )
        assertEquals(Recommendation.REJECT, hardStop.recommendation)
        assertTrue(hardStop.policyNotes.contains("RULE_HARD_STOP"))
    }

    @Test
    fun `policy guard overrides an unsafe model draft and records the guard`() {
        val input = cleanInput(
            doc = result(
                AgentRole.DOCUMENT_COMPLETENESS,
                Verdict.FAIL,
                cleanDocOutput().copy(missing = listOf("SELFIE")),
                reasons = listOf("Missing required documents"),
            ),
        )
        val draft = RecommendationOutput(
            recommendation = Recommendation.APPROVE,
            rationale = listOf("Model says approve"),
            basis = listOf(RecommendationBasis(AgentRole.DOCUMENT_COMPLETENESS, "looks fine")),
            confidence = 0.99,
            requiresHumanAction = false,
            policyNotes = listOf("MODEL_NOTE"),
        )
        val guarded = guardRecommendation(draft, input)
        assertEquals(Recommendation.REFER, guarded.recommendation)
        assertTrue(guarded.policyNotes.any { it.startsWith("POLICY_GUARD") })
        assertTrue(guarded.policyNotes.contains("MODEL_NOTE"))
        assertTrue(guarded.requiresHumanAction)
        assertTrue(guarded.confidence < 0.99)
    }

    @Test
    fun `fallback recommendation refers safely or rejects on independent hard stop`() {
        val degradedInput = cleanInput(
            identity = result(
                AgentRole.IDENTITY_CONSISTENCY,
                Verdict.PASS,
                null,
                status = AgentStatus.DEGRADED,
                reasons = listOf("fallback"),
            ),
        )
        val refer = buildFallbackRecommendation(degradedInput, "recommendation failed")
        assertEquals(Recommendation.REFER, refer.recommendation)
        assertTrue(refer.policyNotes.contains("SAFE_FALLBACK"))
        assertTrue(refer.requiresHumanAction)
        assertEquals(0.0, refer.confidence, 0.0001)

        val hardStopInput = cleanInput(
            risk = result(
                AgentRole.RISK_INDICATOR,
                Verdict.FAIL,
                cleanRiskOutput().copy(hardStop = true, riskScore = 60, band = RiskBand.HIGH),
                confidence = 0.99,
                reasons = listOf("Sanctions hit"),
            ),
        )
        val reject = buildFallbackRecommendation(hardStopInput, "recommendation failed")
        assertEquals(Recommendation.REJECT, reject.recommendation)
        assertTrue(reject.policyNotes.contains("SAFE_FALLBACK"))
    }

    @Test
    fun `names match ignores case punctuation and word order`() {
        assertTrue(namesMatch("Avery Sample", "sample, avery"))
        assertTrue(namesMatch("Avery  Sample", "AVERY SAMPLE"))
        assertFalse(namesMatch("Avery Sample", "Avery Samples"))
    }
}
