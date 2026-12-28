package com.northcorp.casereviewer.core.model

data class AppPreferences(
    val defaultAutonomyMode: AutonomyMode = AutonomyMode.HUMAN_APPROVAL,
    val providerMode: LlmProviderMode = LlmProviderMode.MOCK,
    val simulatedFailureRole: AgentRole? = null,
    val actorName: String = DEFAULT_ACTOR,
    val useFixedDemoClock: Boolean = true,
    val fixedEvaluationInstant: String = DEMO_EVALUATION_INSTANT,
) {
    companion object {
        const val DEFAULT_ACTOR = "reviewer@northcorp.example"
        const val DEMO_EVALUATION_INSTANT = "2026-12-28T09:00:00Z"
    }
}
