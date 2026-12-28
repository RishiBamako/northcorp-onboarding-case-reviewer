package com.northcorp.casereviewer.core.domain.agents

import javax.inject.Inject

class AgentRegistry @Inject constructor(
    val documentCompleteness: DocumentCompletenessAgent,
    val identityConsistency: IdentityConsistencyAgent,
    val riskIndicator: RiskIndicatorAgent,
    val recommendation: RecommendationAgent,
)
