package com.northcorp.casereviewer.core.domain.llm

import com.northcorp.casereviewer.core.domain.error.ReviewException
import com.northcorp.casereviewer.core.model.AgentRole
import com.northcorp.casereviewer.core.model.LlmProviderMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class LlmRequest(
    val role: AgentRole,
    val instructions: String,
    val input: JsonElement,
)

data class LlmResponse(
    val providerName: String,
    val rawJson: String,
    val model: String? = null,
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
)

/**
 * Boundary between deterministic agent logic and an LLM provider. Implementations
 * return raw JSON text; the agent remains responsible for decoding, schema/range
 * validation and applying deterministic policy.
 */
interface LlmClient {
    val name: String
    suspend fun generate(request: LlmRequest): LlmResponse
}

interface LlmClientRouter {
    fun mock(): LlmClient
    fun remoteOrNull(): LlmClient?
    fun resolve(mode: LlmProviderMode): LlmClient = when (mode) {
        LlmProviderMode.MOCK -> mock()
        LlmProviderMode.REMOTE -> remoteOrNull() ?: throw ReviewException(
            code = "LLM_NOT_CONFIGURED",
            message = "Remote LLM provider is not configured. Set LLM_BASE_URL and LLM_API_KEY (see .env.example) or choose Mock in Settings.",
        )
    }
}

class DefaultLlmClientRouter(
    private val mockClient: LlmClient,
    private val remoteClient: LlmClient?,
) : LlmClientRouter {
    override fun mock(): LlmClient = mockClient
    override fun remoteOrNull(): LlmClient? = remoteClient
}
