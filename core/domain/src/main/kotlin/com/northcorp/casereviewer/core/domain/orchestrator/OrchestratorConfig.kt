package com.northcorp.casereviewer.core.domain.orchestrator

import com.northcorp.casereviewer.core.model.AgentRole
import com.northcorp.casereviewer.core.model.AutonomyMode
import com.northcorp.casereviewer.core.model.LlmProviderMode
import java.time.Instant

data class OrchestratorConfig(
    val maxRetries: Int = 2,
    val timeoutMs: Long = 15_000,
    val retryBackoffMs: Long = 150,
    val maxAgentSteps: Int = 30,
    val enableMockFallback: Boolean = true,
)

data class RunOptions(
    val providerMode: LlmProviderMode = LlmProviderMode.MOCK,
    val simulatedFailures: Set<AgentRole> = emptySet(),
    val evaluationInstant: Instant? = null,
)

fun AutonomyMode.wireName(): String = when (this) {
    AutonomyMode.HUMAN_APPROVAL -> "human_approval"
    AutonomyMode.EXCEPTION_ONLY -> "exception_only"
}
