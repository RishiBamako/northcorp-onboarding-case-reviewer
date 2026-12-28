package com.northcorp.casereviewer.core.domain.agents

import com.northcorp.casereviewer.core.domain.policy.determineRiskVerdict
import com.northcorp.casereviewer.core.model.AgentRole
import com.northcorp.casereviewer.core.model.RiskBand
import com.northcorp.casereviewer.core.model.RiskIndicatorInput
import com.northcorp.casereviewer.core.model.RiskIndicatorOutput
import javax.inject.Inject

class RiskIndicatorAgent @Inject constructor() : SpecialistAgent<RiskIndicatorInput, RiskIndicatorOutput>(
    role = AgentRole.RISK_INDICATOR,
    displayName = "Risk Indicator Agent",
    goal = "Evaluate basic financial-crime and onboarding risk indicators into a banded score.",
    instructions = AgentInstructions.RISK_INDICATOR,
    inputSerializer = RiskIndicatorInput.serializer(),
    outputSerializer = RiskIndicatorOutput.serializer(),
) {
    override fun validateInput(input: RiskIndicatorInput): List<String> = buildList {
        val income = input.employment.annualIncome
        if (income != null && income < 0) add("employment.annualIncome must not be negative")
        val tenure = input.employment.tenureMonths
        if (tenure != null && tenure < 0) add("employment.tenureMonths must not be negative")
    }

    override fun validateOutput(output: RiskIndicatorOutput): List<String> = buildList {
        if (output.riskScore !in 0..100) add("riskScore must be between 0 and 100")
        output.factors.forEachIndexed { index, factor ->
            if (factor.code.isBlank()) add("factors[$index].code must not be blank")
            if (factor.weight < 0) add("factors[$index].weight must not be negative")
        }
    }

    override fun assess(input: RiskIndicatorInput, output: RiskIndicatorOutput): AgentAssessment {
        val decision = determineRiskVerdict(output)
        val confidence = when {
            output.hardStop -> 0.99
            output.band == RiskBand.HIGH -> 0.90
            output.band == RiskBand.MEDIUM -> 0.85
            else -> 0.92
        }
        return AgentAssessment(decision.verdict, confidence, decision.reasons)
    }

    override fun evidence(input: RiskIndicatorInput): List<String> = listOf(
        "riskIndicators",
        "employment.status",
    )
}
