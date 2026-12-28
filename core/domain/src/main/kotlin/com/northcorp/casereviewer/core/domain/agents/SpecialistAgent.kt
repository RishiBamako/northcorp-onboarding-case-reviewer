package com.northcorp.casereviewer.core.domain.agents

import com.northcorp.casereviewer.core.domain.error.AgentExecException
import com.northcorp.casereviewer.core.domain.llm.LlmClient
import com.northcorp.casereviewer.core.domain.llm.LlmRequest
import com.northcorp.casereviewer.core.model.AgentRole
import com.northcorp.casereviewer.core.model.AppJson
import com.northcorp.casereviewer.core.model.Verdict
import java.time.Instant
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.encodeToJsonElement

data class AgentContext(
    val runId: String,
    val now: Instant,
    val llmClient: LlmClient,
)

data class AgentOutcome<O>(
    val verdict: Verdict,
    val confidence: Double,
    val output: O,
    val reasons: List<String>,
    val evidence: List<String>,
)

data class AgentAssessment(
    val verdict: Verdict,
    val confidence: Double,
    val reasons: List<String>,
)

/**
 * Base class for every specialised agent.
 *
 * Each agent owns:
 *  - a fixed role / goal / instruction prompt,
 *  - a strongly typed input contract (validated before the model is called),
 *  - a strongly typed output contract (decoded and range-validated after the model replies),
 *  - deterministic post-processing / policy (assessment or guard) and evidence references.
 */
abstract class SpecialistAgent<I, O>(
    val role: AgentRole,
    val displayName: String,
    val goal: String,
    val instructions: String,
    private val inputSerializer: KSerializer<I>,
    private val outputSerializer: KSerializer<O>,
) {
    abstract fun validateInput(input: I): List<String>

    abstract fun validateOutput(output: O): List<String>

    protected abstract fun assess(input: I, output: O): AgentAssessment

    protected open fun postProcess(input: I, draft: O): O = draft

    protected abstract fun evidence(input: I): List<String>

    fun encodeInput(input: I): JsonElement = AppJson.encodeToJsonElement(inputSerializer, input)

    fun encodeOutput(output: O): String = AppJson.encodeToString(outputSerializer, output)

    fun decodeOutput(raw: String): O = AppJson.decodeFromString(outputSerializer, raw)

    suspend fun execute(input: I, ctx: AgentContext): AgentOutcome<O> {
        val inputErrors = validateInput(input)
        if (inputErrors.isNotEmpty()) {
            throw AgentExecException(
                code = "INVALID_INPUT",
                message = "Input validation failed: ${inputErrors.joinToString("; ")}",
                retryable = false,
            )
        }

        val request = LlmRequest(role = role, instructions = instructions, input = encodeInput(input))
        val response = ctx.llmClient.generate(request)

        val draft: O = try {
            decodeOutput(response.rawJson)
        } catch (error: SerializationException) {
            throw AgentExecException(
                code = "INVALID_OUTPUT",
                message = "$displayName output failed schema validation: ${error.message ?: "invalid JSON"}",
                retryable = true,
            )
        } catch (error: IllegalArgumentException) {
            throw AgentExecException(
                code = "INVALID_OUTPUT",
                message = "$displayName output failed schema validation: ${error.message ?: "invalid JSON"}",
                retryable = true,
            )
        }

        val output = postProcess(input, draft)
        val outputErrors = validateOutput(output)
        if (outputErrors.isNotEmpty()) {
            throw AgentExecException(
                code = "INVALID_OUTPUT",
                message = "$displayName output failed validation: ${outputErrors.joinToString("; ")}",
                retryable = true,
            )
        }

        val assessment = assess(input, output)
        return AgentOutcome(
            verdict = assessment.verdict,
            confidence = assessment.confidence,
            output = output,
            reasons = assessment.reasons,
            evidence = evidence(input),
        )
    }
}
