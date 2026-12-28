package com.northcorp.casereviewer.core.network

import com.northcorp.casereviewer.core.domain.error.LlmClientException
import com.northcorp.casereviewer.core.domain.llm.LlmClient
import com.northcorp.casereviewer.core.domain.llm.LlmRequest
import com.northcorp.casereviewer.core.domain.llm.LlmResponse
import java.io.IOException
import retrofit2.HttpException

/**
 * OpenAI-compatible chat-completions adapter. It returns raw JSON text and never
 * interprets domain policy: the calling agent decodes/validates and the policy guard
 * disposes. HTTP/network failures are classified as retryable or permanent.
 */
class RemoteLlmClient(
    private val api: LlmApi,
    private val model: String,
    override val name: String = PROVIDER_NAME,
) : LlmClient {

    override suspend fun generate(request: LlmRequest): LlmResponse {
        val systemPrompt = buildString {
            append(request.instructions)
            append("\nReturn only a single JSON object that matches the requested shape. ")
            append("Do not wrap it in markdown, code fences or commentary.")
        }
        val body = ChatCompletionRequest(
            model = model,
            messages = listOf(
                ChatMessage(role = "system", content = systemPrompt),
                ChatMessage(role = "user", content = request.input.toString()),
            ),
            temperature = 0.0,
        )

        val response = try {
            api.chatCompletions(body)
        } catch (error: HttpException) {
            val code = error.code()
            val retryable = code == 408 || code == 429 || code >= 500
            throw LlmClientException(
                code = if (retryable) "LLM_HTTP_RETRYABLE" else "LLM_HTTP_ERROR",
                message = "LLM provider returned HTTP $code",
                retryable = retryable,
            )
        } catch (error: IOException) {
            throw LlmClientException(
                code = "LLM_NETWORK_ERROR",
                message = error.message ?: "Network error calling LLM provider",
                retryable = true,
            )
        }

        val content = response.choices.firstOrNull()?.message?.content?.takeIf { it.isNotBlank() }
            ?: throw LlmClientException(
                code = "LLM_EMPTY_RESPONSE",
                message = "LLM provider returned no content",
                retryable = true,
            )

        return LlmResponse(
            providerName = name,
            rawJson = stripJsonFences(content),
            model = response.model ?: model,
            promptTokens = response.usage?.promptTokens,
            completionTokens = response.usage?.completionTokens,
        )
    }

    private fun stripJsonFences(content: String): String {
        val trimmed = content.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val body = trimmed.substringAfter('\n', "")
        return body.substringBeforeLast("```").trim()
    }

    companion object {
        const val PROVIDER_NAME = "openai-compatible"
    }
}
