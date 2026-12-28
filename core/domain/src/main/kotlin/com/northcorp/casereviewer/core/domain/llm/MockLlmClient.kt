package com.northcorp.casereviewer.core.domain.llm

import com.northcorp.casereviewer.core.domain.policy.deriveRecommendation
import com.northcorp.casereviewer.core.model.AgentRole
import com.northcorp.casereviewer.core.model.AppJson
import com.northcorp.casereviewer.core.model.DocumentCompletenessInput
import com.northcorp.casereviewer.core.model.DocumentCompletenessOutput
import com.northcorp.casereviewer.core.model.IdentityConsistencyInput
import com.northcorp.casereviewer.core.model.IdentityConsistencyOutput
import com.northcorp.casereviewer.core.model.RecommendationAgentInput
import com.northcorp.casereviewer.core.model.RecommendationOutput
import com.northcorp.casereviewer.core.model.RiskIndicatorInput
import com.northcorp.casereviewer.core.model.RiskIndicatorOutput
import javax.inject.Inject
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.decodeFromJsonElement

/**
 * Deterministic, rule-based "AI" provider. It is the default and works fully offline;
 * the workflow, retries, schema validation and policy guard are identical when the
 * remote provider is selected. It returns raw JSON so agents still exercise the exact
 * same validation path as a real model.
 */
class MockLlmClient @Inject constructor() : LlmClient {

    override val name: String = "mock"

    override suspend fun generate(request: LlmRequest): LlmResponse {
        val raw = when (request.role) {
            AgentRole.DOCUMENT_COMPLETENESS -> {
                val input = AppJson.decodeFromJsonElement(DocumentCompletenessInput.serializer(), request.input)
                AppJson.encodeToString(DocumentCompletenessOutput.serializer(), computeDocumentCompleteness(input))
            }
            AgentRole.IDENTITY_CONSISTENCY -> {
                val input = AppJson.decodeFromJsonElement(IdentityConsistencyInput.serializer(), request.input)
                AppJson.encodeToString(IdentityConsistencyOutput.serializer(), computeIdentityConsistency(input))
            }
            AgentRole.RISK_INDICATOR -> {
                val input = AppJson.decodeFromJsonElement(RiskIndicatorInput.serializer(), request.input)
                AppJson.encodeToString(RiskIndicatorOutput.serializer(), computeRiskIndicators(input))
            }
            AgentRole.RECOMMENDATION -> {
                val input = AppJson.decodeFromJsonElement(RecommendationAgentInput.serializer(), request.input)
                AppJson.encodeToString(RecommendationOutput.serializer(), deriveRecommendation(input))
            }
        }
        return LlmResponse(providerName = name, rawJson = raw)
    }
}
