package com.northcorp.casereviewer.core.domain.agents

import com.northcorp.casereviewer.core.domain.policy.guardRecommendation
import com.northcorp.casereviewer.core.domain.policy.verdictForRecommendation
import com.northcorp.casereviewer.core.model.AgentResult
import com.northcorp.casereviewer.core.model.AgentRole
import com.northcorp.casereviewer.core.model.AgentStatus
import com.northcorp.casereviewer.core.model.RecommendationAgentInput
import com.northcorp.casereviewer.core.model.RecommendationOutput
import javax.inject.Inject

class RecommendationAgent @Inject constructor() : SpecialistAgent<RecommendationAgentInput, RecommendationOutput>(
    role = AgentRole.RECOMMENDATION,
    displayName = "Recommendation Agent",
    goal = "Synthesise upstream findings into an explainable Approve / Reject / Refer proposal.",
    instructions = AgentInstructions.RECOMMENDATION,
    inputSerializer = RecommendationAgentInput.serializer(),
    outputSerializer = RecommendationOutput.serializer(),
) {
    override fun validateInput(input: RecommendationAgentInput): List<String> = buildList {
        val upstream = listOf<AgentResult<*>>(
            input.documentCompleteness,
            input.identityConsistency,
            input.riskIndicator,
        )
        if (input.documentCompleteness.agent != AgentRole.DOCUMENT_COMPLETENESS) {
            add("documentCompleteness.agent must be DOCUMENT_COMPLETENESS")
        }
        if (input.identityConsistency.agent != AgentRole.IDENTITY_CONSISTENCY) {
            add("identityConsistency.agent must be IDENTITY_CONSISTENCY")
        }
        if (input.riskIndicator.agent != AgentRole.RISK_INDICATOR) {
            add("riskIndicator.agent must be RISK_INDICATOR")
        }
        upstream.forEachIndexed { index, result ->
            if (result.confidence !in 0.0..1.0) add("upstream[$index].confidence must be between 0 and 1")
            if (result.meta.attempt < 0) add("upstream[$index].meta.attempt must not be negative")
            if (result.status == AgentStatus.OK && result.output == null) {
                add("upstream[$index] is OK but has no output")
            }
        }
    }

    override fun validateOutput(output: RecommendationOutput): List<String> = buildList {
        if (output.confidence !in 0.0..1.0) add("confidence must be between 0 and 1")
        if (output.basis.isEmpty()) add("basis must contain the upstream contributions")
        if (output.rationale.isEmpty()) add("rationale must not be empty")
        if (output.policyNotes.any { it.isBlank() }) add("policyNotes must not contain blank entries")
    }

    override fun postProcess(input: RecommendationAgentInput, draft: RecommendationOutput): RecommendationOutput =
        guardRecommendation(draft, input)

    override fun assess(input: RecommendationAgentInput, output: RecommendationOutput): AgentAssessment =
        AgentAssessment(
            verdict = verdictForRecommendation(output.recommendation),
            confidence = output.confidence,
            reasons = output.rationale,
        )

    override fun evidence(input: RecommendationAgentInput): List<String> = listOf(
        upstreamSummary(input.documentCompleteness),
        upstreamSummary(input.identityConsistency),
        upstreamSummary(input.riskIndicator),
    )

    private fun upstreamSummary(result: AgentResult<*>): String {
        if (result.status != AgentStatus.OK || result.output == null) {
            return "Unavailable (status ${result.status})."
        }
        return "Verdict ${result.verdict}: ${result.reasons.firstOrNull() ?: "No detail."}"
    }
}
