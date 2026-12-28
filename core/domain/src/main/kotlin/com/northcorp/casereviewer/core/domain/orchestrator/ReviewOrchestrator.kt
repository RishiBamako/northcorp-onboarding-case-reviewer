package com.northcorp.casereviewer.core.domain.orchestrator

import com.northcorp.casereviewer.core.domain.agents.AgentContext
import com.northcorp.casereviewer.core.domain.agents.AgentRegistry
import com.northcorp.casereviewer.core.domain.agents.SpecialistAgent
import com.northcorp.casereviewer.core.domain.di.DispatcherProvider
import com.northcorp.casereviewer.core.domain.error.ActionGatewayException
import com.northcorp.casereviewer.core.domain.error.AgentExecException
import com.northcorp.casereviewer.core.domain.error.LlmClientException
import com.northcorp.casereviewer.core.domain.error.ReviewException
import com.northcorp.casereviewer.core.domain.gateway.ActionGateway
import com.northcorp.casereviewer.core.domain.gateway.CommitAuthority
import com.northcorp.casereviewer.core.domain.llm.LlmClient
import com.northcorp.casereviewer.core.domain.llm.LlmClientRouter
import com.northcorp.casereviewer.core.domain.policy.REQUIRED_DOCUMENT_KINDS
import com.northcorp.casereviewer.core.domain.policy.buildFallbackRecommendation
import com.northcorp.casereviewer.core.domain.policy.recommendationToActionType
import com.northcorp.casereviewer.core.domain.policy.verdictForRecommendation
import com.northcorp.casereviewer.core.domain.repository.CaseRepository
import com.northcorp.casereviewer.core.domain.repository.ReviewRepository
import com.northcorp.casereviewer.core.domain.util.putBoolean
import com.northcorp.casereviewer.core.domain.util.putNullable
import com.northcorp.casereviewer.core.domain.util.putNumber
import com.northcorp.casereviewer.core.domain.util.stringArray
import com.northcorp.casereviewer.core.domain.validation.CaseValidator
import com.northcorp.casereviewer.core.model.ActionRecord
import com.northcorp.casereviewer.core.model.AgentError
import com.northcorp.casereviewer.core.model.AgentMeta
import com.northcorp.casereviewer.core.model.AgentResult
import com.northcorp.casereviewer.core.model.AgentRole
import com.northcorp.casereviewer.core.model.AgentStatus
import com.northcorp.casereviewer.core.model.AuditEventType
import com.northcorp.casereviewer.core.model.AutonomyMode
import com.northcorp.casereviewer.core.model.DocumentCompletenessInput
import com.northcorp.casereviewer.core.model.DocumentCompletenessOutput
import com.northcorp.casereviewer.core.model.HumanDecisionInput
import com.northcorp.casereviewer.core.model.HumanDecisionRecord
import com.northcorp.casereviewer.core.model.IdentityConsistencyInput
import com.northcorp.casereviewer.core.model.IdentityConsistencyOutput
import com.northcorp.casereviewer.core.model.RecommendationAgentInput
import com.northcorp.casereviewer.core.model.RecommendationOutput
import com.northcorp.casereviewer.core.model.ReviewRun
import com.northcorp.casereviewer.core.model.ReviewRunDetail
import com.northcorp.casereviewer.core.model.RiskIndicatorInput
import com.northcorp.casereviewer.core.model.RiskIndicatorOutput
import com.northcorp.casereviewer.core.model.RunStatus
import com.northcorp.casereviewer.core.model.StoredAgentResult
import java.time.Clock
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Supervisor that owns the onboarding review state machine:
 *  - validates the case and builds typed inputs for each specialist agent,
 *  - executes the three independent checks in parallel,
 *  - feeds only typed [AgentResult] objects into the Recommendation Agent,
 *  - records an append-only audit trail for every transition,
 *  - applies timeout, retry, step-budget and provider-fallback policies,
 *  - routes runs according to the selected autonomy mode,
 *  - never commits executable actions itself (see [ActionGateway]).
 */
class ReviewOrchestrator @Inject constructor(
    private val caseRepository: CaseRepository,
    private val reviewRepository: ReviewRepository,
    private val agents: AgentRegistry,
    private val actionGateway: ActionGateway,
    private val llmClientRouter: LlmClientRouter,
    private val caseValidator: CaseValidator,
    private val clock: Clock,
    private val dispatchers: DispatcherProvider,
    private val config: OrchestratorConfig,
) {

    suspend fun runReview(
        caseId: String,
        autonomyMode: AutonomyMode,
        options: RunOptions = RunOptions(),
    ): ReviewRunDetail {
        val onboardingCase = caseRepository.getCase(caseId)
            ?: throw ReviewException("CASE_NOT_FOUND", "Case $caseId not found")
        val caseErrors = caseValidator.validate(onboardingCase)
        if (caseErrors.isNotEmpty()) {
            throw ReviewException(
                "INVALID_CASE",
                "Case $caseId is invalid: ${caseErrors.joinToString("; ") { "${it.field}: ${it.message}" }}",
            )
        }

        val primaryClient = llmClientRouter.resolve(options.providerMode)
        val fallbackClient = llmClientRouter.mock()
            .takeIf { it.name != primaryClient.name && config.enableMockFallback }

        val evaluationInstant = options.evaluationInstant ?: clock.instant()
        val runId = "run-${UUID.randomUUID()}"
        val startedAt = clock.instant().toString()
        val run = ReviewRun(
            id = runId,
            caseId = caseId,
            autonomyMode = autonomyMode,
            status = RunStatus.RUNNING,
            createdAt = startedAt,
        )
        reviewRepository.insertRun(run)
        reviewRepository.appendEvent(
            runId,
            AuditEventType.RUN_STARTED,
            buildJsonObject {
                put("caseId", caseId)
                put("autonomyMode", autonomyMode.wireName())
                put("provider", primaryClient.name)
                put("evaluationTime", evaluationInstant.toString())
            },
        )

        try {
            val context = AgentContext(runId = runId, now = evaluationInstant, llmClient = primaryClient)
            val stepBudget = AtomicInteger(0)

            val documentInput = DocumentCompletenessInput(
                requiredKinds = REQUIRED_DOCUMENT_KINDS,
                documents = onboardingCase.documents,
                identityExpiryDate = onboardingCase.identity.expiryDate,
                proofType = onboardingCase.address.proofType,
                proofDate = onboardingCase.address.proofDate,
                now = evaluationInstant.toString(),
            )
            val identityInput = IdentityConsistencyInput(
                customer = com.northcorp.casereviewer.core.model.CustomerIdentityInput(
                    fullName = onboardingCase.customer.fullName,
                    dob = onboardingCase.customer.dob,
                ),
                identity = com.northcorp.casereviewer.core.model.IdentityDocumentInput(
                    documentType = onboardingCase.identity.documentType,
                    documentNumber = onboardingCase.identity.documentNumber,
                    nameOnDocument = onboardingCase.identity.nameOnDocument,
                    dobOnDocument = onboardingCase.identity.dobOnDocument,
                    expiryDate = onboardingCase.identity.expiryDate,
                    selfieProvided = onboardingCase.identity.selfieProvided,
                ),
                address = com.northcorp.casereviewer.core.model.AddressConsistencyInput(
                    matchesIdentityAddress = onboardingCase.address.matchesIdentityAddress,
                ),
                now = evaluationInstant.toString(),
            )
            val riskInput = RiskIndicatorInput(
                riskIndicators = onboardingCase.riskIndicators,
                employment = com.northcorp.casereviewer.core.model.EmploymentRiskInput(
                    status = onboardingCase.employment.status,
                    annualIncome = onboardingCase.employment.annualIncome,
                    tenureMonths = onboardingCase.employment.tenureMonths,
                ),
            )

            // Phase 1: the three independent specialist checks run in parallel.
            val (docResult, identityResult, riskResult) = coroutineScope {
                val docDeferred = async(dispatchers.default) {
                    val result = executeAgent(
                        agent = agents.documentCompleteness,
                        input = documentInput,
                        context = context,
                        options = options,
                        primaryClient = primaryClient,
                        fallbackClient = fallbackClient,
                        stepBudget = stepBudget,
                        runId = runId,
                    )
                    finalizeResult(runId, agents.documentCompleteness, result)
                    result
                }
                val identityDeferred = async(dispatchers.default) {
                    val result = executeAgent(
                        agent = agents.identityConsistency,
                        input = identityInput,
                        context = context,
                        options = options,
                        primaryClient = primaryClient,
                        fallbackClient = fallbackClient,
                        stepBudget = stepBudget,
                        runId = runId,
                    )
                    finalizeResult(runId, agents.identityConsistency, result)
                    result
                }
                val riskDeferred = async(dispatchers.default) {
                    val result = executeAgent(
                        agent = agents.riskIndicator,
                        input = riskInput,
                        context = context,
                        options = options,
                        primaryClient = primaryClient,
                        fallbackClient = fallbackClient,
                        stepBudget = stepBudget,
                        runId = runId,
                    )
                    finalizeResult(runId, agents.riskIndicator, result)
                    result
                }
                Triple(docDeferred.await(), identityDeferred.await(), riskDeferred.await())
            }

            // Phase 2: the Recommendation Agent consumes only typed upstream results.
            val recommendationInput = RecommendationAgentInput(
                documentCompleteness = docResult,
                identityConsistency = identityResult,
                riskIndicator = riskResult,
            )
            var recommendationResult = executeAgent(
                agent = agents.recommendation,
                input = recommendationInput,
                context = context,
                options = options,
                primaryClient = primaryClient,
                fallbackClient = fallbackClient,
                stepBudget = stepBudget,
                runId = runId,
            )
            if (recommendationResult.status == AgentStatus.FAILED || recommendationResult.output == null) {
                val fallback = buildFallbackRecommendation(
                    recommendationInput,
                    recommendationResult.error?.message ?: "recommendation agent failed",
                )
                reviewRepository.appendEvent(
                    runId,
                    AuditEventType.RECOMMENDATION_FALLBACK,
                    buildJsonObject {
                        put("reason", recommendationResult.error?.message ?: "recommendation agent failed")
                        putNullable("errorCode", recommendationResult.error?.code)
                        put("appliedRecommendation", fallback.recommendation.name)
                    },
                )
                recommendationResult = recommendationResult.copy(
                    status = AgentStatus.DEGRADED,
                    verdict = verdictForRecommendation(fallback.recommendation),
                    confidence = fallback.confidence,
                    output = fallback,
                    reasons = fallback.rationale,
                    evidence = emptyList(),
                )
            }
            finalizeResult(runId, agents.recommendation, recommendationResult)
            val recommendation = recommendationResult.output
                ?: throw ReviewException(
                    "RECOMMENDATION_MISSING",
                    "Recommendation output was missing after fallback handling",
                )

            reviewRepository.setRunRecommendation(runId, recommendation)
            reviewRepository.appendEvent(
                runId,
                AuditEventType.RECOMMENDATION_PRODUCED,
                buildJsonObject {
                    put("recommendation", recommendation.recommendation.name)
                    putNumber("confidence", recommendation.confidence)
                    putBoolean("requiresHumanAction", recommendation.requiresHumanAction)
                    put("policyNotes", stringArray(recommendation.policyNotes))
                    put("agentStatus", recommendationResult.status.name)
                },
            )

            // The recommendation is only a proposal; the ActionGateway owns execution.
            val proposedType = recommendationToActionType(recommendation.recommendation)
            val action = actionGateway.proposeAction(runId, proposedType)
            val upstream = listOf(docResult, identityResult, riskResult)

            if (autonomyMode == AutonomyMode.HUMAN_APPROVAL) {
                reviewRepository.updateRunStatus(runId, RunStatus.AWAITING_HUMAN_DECISION, null)
                reviewRepository.appendEvent(
                    runId,
                    AuditEventType.AWAITING_HUMAN_DECISION,
                    buildJsonObject {
                        put("reason", "Autonomy mode human_approval requires human sign-off for every recommendation.")
                        put("proposedAction", proposedType.name)
                    },
                )
            } else {
                val exceptionReasons = computeExceptionReasons(
                    upstream = upstream,
                    recommendationResult = recommendationResult,
                    recommendation = recommendation,
                )
                if (exceptionReasons.isEmpty()) {
                    commitAutomatically(
                        runId = runId,
                        action = action,
                        autonomyMode = autonomyMode,
                        recommendation = recommendation,
                    )
                } else {
                    reviewRepository.updateRunStatus(runId, RunStatus.ESCALATED_AWAITING_HUMAN, null)
                    reviewRepository.appendEvent(
                        runId,
                        AuditEventType.EXCEPTION_ESCALATED,
                        buildJsonObject {
                            put("reasons", stringArray(exceptionReasons))
                            put("recommendation", recommendation.recommendation.name)
                            put("mode", autonomyMode.wireName())
                        },
                    )
                }
            }

            return getReviewDetail(runId)
        } catch (error: CancellationException) {
            withContext(NonCancellable) {
                runCatching {
                    val current = reviewRepository.getRun(runId)
                    if (current?.status == RunStatus.RUNNING) {
                        reviewRepository.markRunFailed(runId, "Cancelled before completion", clock.instant().toString())
                    }
                    reviewRepository.appendEvent(
                        runId,
                        AuditEventType.RUN_FAILED,
                        buildJsonObject { put("message", "Cancelled before completion") },
                    )
                }
            }
            throw error
        } catch (error: Exception) {
            val message = error.message ?: error::class.simpleName ?: "Unknown error"
            try {
                val current = reviewRepository.getRun(runId)
                if (current?.status == RunStatus.RUNNING) {
                    reviewRepository.markRunFailed(runId, message, clock.instant().toString())
                }
                reviewRepository.appendEvent(
                    runId,
                    AuditEventType.RUN_FAILED,
                    buildJsonObject { put("message", message) },
                )
            } catch (_: Exception) {
                // Best-effort failure recording; preserve the original error.
            }
            if (error is ReviewException || error is ActionGatewayException) throw error
            throw ReviewException("REVIEW_EXECUTION_FAILED", "Review run failed: $message")
        }
    }

    suspend fun submitHumanDecision(runId: String, input: HumanDecisionInput): ReviewRunDetail {
        val actor = input.actor.trim()
        if (actor.isEmpty() || actor.length > 100) {
            throw ReviewException("INVALID_DECISION", "Actor must be 1-100 characters.")
        }
        val reason = input.reason?.trim()?.takeIf { it.isNotEmpty() }
        if (reason != null && reason.length > 1000) {
            throw ReviewException("INVALID_DECISION", "Reason must be at most 1000 characters.")
        }

        val run = reviewRepository.getRun(runId)
            ?: throw ReviewException("REVIEW_NOT_FOUND", "Review run $runId not found")
        val action = reviewRepository.getActionByRun(runId)
            ?: throw ReviewException("NO_ACTION_PROPOSED", "No action proposal exists for run $runId")
        if (run.status != RunStatus.AWAITING_HUMAN_DECISION && run.status != RunStatus.ESCALATED_AWAITING_HUMAN) {
            throw ReviewException(
                "RUN_NOT_AWAITING_HUMAN",
                "Run $runId is ${run.status} and does not accept a human decision",
            )
        }
        if (action.status != com.northcorp.casereviewer.core.model.ActionStatus.PROPOSED) {
            throw ReviewException(
                "ACTION_ALREADY_FINALISED",
                "Action ${action.id} is already ${action.status}",
            )
        }

        val decisionRecord = HumanDecisionRecord(
            id = "dec-${UUID.randomUUID()}",
            runId = runId,
            actor = actor,
            decision = input.decision,
            reason = reason,
            createdAt = clock.instant().toString(),
        )
        reviewRepository.insertHumanDecision(decisionRecord)
        reviewRepository.appendEvent(
            runId,
            AuditEventType.HUMAN_DECISION_RECORDED,
            buildJsonObject {
                put("decisionId", decisionRecord.id)
                put("actor", actor)
                put("decision", input.decision.name)
                putNullable("reason", reason)
                putBoolean(
                    "matchesRecommendation",
                    run.recommendation?.recommendation == input.decision,
                )
                put("autonomyMode", run.autonomyMode.wireName())
            },
        )

        val committed = actionGateway.commitAction(
            actionId = action.id,
            authority = CommitAuthority.Human(actor = actor, decision = input.decision, reason = reason),
        )

        val finishedAt = clock.instant().toString()
        reviewRepository.updateRunStatus(runId, RunStatus.HUMAN_RESOLVED, finishedAt)
        reviewRepository.appendEvent(
            runId,
            AuditEventType.RUN_COMPLETED,
            buildJsonObject {
                put("runStatus", RunStatus.HUMAN_RESOLVED.name)
                put("actionId", committed.id)
                putNullable("committedType", committed.committedType?.name)
                putNullable("committedBy", committed.committedBy?.name)
                putBoolean("overridden", committed.committedType != action.proposedType)
            },
        )
        return getReviewDetail(runId)
    }

    suspend fun getReviewDetail(runId: String): ReviewRunDetail =
        reviewRepository.getRunDetail(runId)
            ?: throw ReviewException("REVIEW_NOT_FOUND", "Review run $runId not found")

    private suspend fun commitAutomatically(
        runId: String,
        action: ActionRecord,
        autonomyMode: AutonomyMode,
        recommendation: RecommendationOutput,
    ) {
        try {
            val committed = actionGateway.commitAction(action.id, CommitAuthority.AutoPolicy)
            val finishedAt = clock.instant().toString()
            reviewRepository.updateRunStatus(runId, RunStatus.AUTO_RESOLVED, finishedAt)
            reviewRepository.appendEvent(
                runId,
                AuditEventType.AUTO_RESOLVED,
                buildJsonObject {
                    put("actionId", committed.id)
                    putNullable("committedType", committed.committedType?.name)
                    putNullable("committedBy", committed.committedBy?.name)
                },
            )
            reviewRepository.appendEvent(
                runId,
                AuditEventType.RUN_COMPLETED,
                buildJsonObject {
                    put("runStatus", RunStatus.AUTO_RESOLVED.name)
                    putNullable("committedBy", committed.committedBy?.name)
                },
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            val reason = when (error) {
                is ActionGatewayException -> "${error.code}: ${error.message}"
                else -> "Auto-commit failed: ${error.message ?: error::class.simpleName}"
            }
            reviewRepository.updateRunStatus(runId, RunStatus.ESCALATED_AWAITING_HUMAN, null)
            reviewRepository.appendEvent(
                runId,
                AuditEventType.EXCEPTION_ESCALATED,
                buildJsonObject {
                    put(
                        "reasons",
                        stringArray(listOf("Auto-commit was blocked by the action gateway ($reason).")),
                    )
                    put("recommendation", recommendation.recommendation.name)
                    put("mode", autonomyMode.wireName())
                },
            )
        }
    }

    private fun computeExceptionReasons(
        upstream: List<AgentResult<*>>,
        recommendationResult: AgentResult<RecommendationOutput>,
        recommendation: RecommendationOutput,
    ): List<String> {
        val reasons = mutableListOf<String>()
        if (recommendationResult.status != AgentStatus.OK) {
            reasons += "Recommendation agent status is ${recommendationResult.status}" +
                (recommendationResult.error?.let { " (${it.code})" } ?: "") + "."
        }
        val notOk = upstream.filter { it.status != AgentStatus.OK }
        if (notOk.isNotEmpty()) {
            reasons += "Upstream agent(s) not OK: ${notOk.joinToString(", ") { "${it.agent.name} (${it.status})" }}."
        }
        if (recommendation.recommendation != com.northcorp.casereviewer.core.model.Recommendation.APPROVE) {
            reasons += "Recommendation is ${recommendation.recommendation.name}, not APPROVE."
        }
        if (recommendation.requiresHumanAction) {
            reasons += "Recommendation flags that human action is required."
        }
        return reasons
    }

    private suspend fun <O> finalizeResult(
        runId: String,
        agent: SpecialistAgent<*, O>,
        result: AgentResult<O>,
    ) {
        val stored = StoredAgentResult(
            agent = result.agent,
            status = result.status,
            verdict = result.verdict,
            confidence = result.confidence,
            outputJson = result.output?.let { agent.encodeOutput(it) },
            reasons = result.reasons,
            evidence = result.evidence,
            error = result.error,
            meta = result.meta,
        )
        reviewRepository.insertAgentResult(runId, stored)
        val auditType = when (result.status) {
            AgentStatus.OK -> AuditEventType.AGENT_COMPLETED
            AgentStatus.DEGRADED -> AuditEventType.AGENT_DEGRADED
            AgentStatus.FAILED -> AuditEventType.AGENT_FAILED
        }
        reviewRepository.appendEvent(
            runId,
            auditType,
            buildJsonObject {
                put("agent", result.agent.name)
                put("status", result.status.name)
                putNullable("verdict", result.verdict?.name)
                putNumber("confidence", result.confidence)
                put("attempt", result.meta.attempt)
                putNumber("durationMs", result.meta.durationMs)
                putNullable("provider", result.meta.provider)
                val error = result.error
                if (error != null) {
                    put(
                        "error",
                        buildJsonObject {
                            put("code", error.code)
                            put("message", error.message)
                            putBoolean("retryable", error.retryable)
                        },
                    )
                } else {
                    put("error", JsonNull)
                }
            },
        )
    }

    private suspend fun <I, O> executeAgent(
        agent: SpecialistAgent<I, O>,
        input: I,
        context: AgentContext,
        options: RunOptions,
        primaryClient: LlmClient,
        fallbackClient: LlmClient?,
        stepBudget: AtomicInteger,
        runId: String,
    ): AgentResult<O> {
        val inputErrors = agent.validateInput(input)
        if (inputErrors.isNotEmpty()) {
            val at = clock.instant().toString()
            val message = inputErrors.joinToString("; ")
            return AgentResult(
                agent = agent.role,
                status = AgentStatus.FAILED,
                verdict = null,
                confidence = 0.0,
                output = null,
                reasons = listOf("Input validation failed: $message"),
                evidence = emptyList(),
                error = AgentError("INVALID_INPUT", message, false),
                meta = AgentMeta(at, at, 0, 0, context.llmClient.name),
            )
        }

        val maxAttempts = 1 + config.maxRetries
        val overallStartNanos = System.nanoTime()
        val overallStartAt = clock.instant().toString()
        var lastError: AgentExecException? = null
        var attemptsMade = 0

        for (attempt in 1..maxAttempts) {
            if (stepBudget.incrementAndGet() > config.maxAgentSteps) {
                lastError = AgentExecException(
                    "STEP_BUDGET_EXCEEDED",
                    "Agent step budget of ${config.maxAgentSteps} exceeded",
                    false,
                )
                attemptsMade = attempt
                break
            }
            attemptsMade = attempt
            val providerName = context.llmClient.name
            reviewRepository.appendEvent(
                runId,
                AuditEventType.AGENT_STARTED,
                buildJsonObject {
                    put("agent", agent.role.name)
                    put("attempt", attempt)
                    put("provider", providerName)
                },
            )
            val attemptStartAt = clock.instant().toString()
            val attemptStartNanos = System.nanoTime()
            try {
                if (agent.role in options.simulatedFailures) {
                    throw AgentExecException(
                        "SIMULATED_FAILURE",
                        "Simulated failure injected for ${agent.role.name}",
                        true,
                    )
                }
                val outcome = withTimeout(config.timeoutMs) { agent.execute(input, context) }
                val finishedAt = clock.instant().toString()
                val durationMs = ((System.nanoTime() - attemptStartNanos) / 1_000_000).coerceAtLeast(0)
                return AgentResult(
                    agent = agent.role,
                    status = AgentStatus.OK,
                    verdict = outcome.verdict,
                    confidence = outcome.confidence,
                    output = outcome.output,
                    reasons = outcome.reasons,
                    evidence = outcome.evidence,
                    meta = AgentMeta(attemptStartAt, finishedAt, durationMs, attempt, providerName),
                )
            } catch (error: TimeoutCancellationException) {
                lastError = AgentExecException(
                    "AGENT_TIMEOUT",
                    "${agent.role.name} timed out after ${config.timeoutMs}ms",
                    true,
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: AgentExecException) {
                lastError = error
            } catch (error: LlmClientException) {
                lastError = AgentExecException(
                    code = error.code,
                    message = error.message ?: "LLM client error",
                    retryable = error.retryable,
                )
            } catch (error: Throwable) {
                lastError = AgentExecException(
                    code = "AGENT_ERROR",
                    message = error.message ?: error::class.simpleName ?: "Unknown agent error",
                    retryable = true,
                )
            }

            val failure = checkNotNull(lastError)
            reviewRepository.appendEvent(
                runId,
                AuditEventType.AGENT_ATTEMPT_FAILED,
                buildJsonObject {
                    put("agent", agent.role.name)
                    put("attempt", attempt)
                    put(
                        "error",
                        buildJsonObject {
                            put("code", failure.code)
                            put("message", failure.message ?: "")
                            putBoolean("retryable", failure.retryable)
                        },
                    )
                },
            )
            if (attempt < maxAttempts && failure.retryable) {
                val waitMs = config.retryBackoffMs * attempt
                reviewRepository.appendEvent(
                    runId,
                    AuditEventType.AGENT_RETRY,
                    buildJsonObject {
                        put("agent", agent.role.name)
                        put("nextAttempt", attempt + 1)
                        putNumber("waitMs", waitMs)
                    },
                )
                if (waitMs > 0) delay(waitMs)
                continue
            }
            break
        }

        // Graceful degradation: when a remote/primary provider fails, try the
        // deterministic mock before giving up and mark the result DEGRADED.
        if (fallbackClient != null &&
            context.llmClient.name != fallbackClient.name &&
            agent.role !in options.simulatedFailures
        ) {
            val fallbackContext = context.copy(llmClient = fallbackClient)
            val fallbackStartAt = clock.instant().toString()
            val fallbackStartNanos = System.nanoTime()
            try {
                val outcome = withTimeout(config.timeoutMs) { agent.execute(input, fallbackContext) }
                val finishedAt = clock.instant().toString()
                val durationMs = ((System.nanoTime() - fallbackStartNanos) / 1_000_000).coerceAtLeast(0)
                val priorError = lastError
                reviewRepository.appendEvent(
                    runId,
                    AuditEventType.AGENT_FALLBACK,
                    buildJsonObject {
                        put("agent", agent.role.name)
                        put("from", context.llmClient.name)
                        put("to", fallbackClient.name)
                        put("priorError", priorError?.message ?: "unknown")
                    },
                )
                return AgentResult(
                    agent = agent.role,
                    status = AgentStatus.DEGRADED,
                    verdict = outcome.verdict,
                    confidence = outcome.confidence,
                    output = outcome.output,
                    reasons = listOf(
                        "Primary provider unavailable (${priorError?.code ?: "UNKNOWN"}); deterministic fallback used.",
                    ) + outcome.reasons,
                    evidence = outcome.evidence,
                    error = priorError?.let { AgentError(it.code, it.message ?: "", it.retryable) },
                    meta = AgentMeta(
                        startedAt = fallbackStartAt,
                        finishedAt = finishedAt,
                        durationMs = durationMs,
                        attempt = attemptsMade + 1,
                        provider = fallbackClient.name,
                    ),
                )
            } catch (error: TimeoutCancellationException) {
                reviewRepository.appendEvent(
                    runId,
                    AuditEventType.AGENT_FALLBACK_FAILED,
                    buildJsonObject {
                        put("agent", agent.role.name)
                        put("to", fallbackClient.name)
                    },
                )
            } catch (error: CancellationException) {
                throw error
            } catch (_: Throwable) {
                reviewRepository.appendEvent(
                    runId,
                    AuditEventType.AGENT_FALLBACK_FAILED,
                    buildJsonObject {
                        put("agent", agent.role.name)
                        put("to", fallbackClient.name)
                    },
                )
            }
        }

        val finishedAt = clock.instant().toString()
        val overallDurationMs = ((System.nanoTime() - overallStartNanos) / 1_000_000L).coerceAtLeast(0)
        val finalError = lastError ?: AgentExecException("AGENT_FAILED", "${agent.role.name} failed", false)
        return AgentResult(
            agent = agent.role,
            status = AgentStatus.FAILED,
            verdict = null,
            confidence = 0.0,
            output = null,
            reasons = listOf("${agent.displayName} failed after $attemptsMade attempt(s): ${finalError.message}"),
            evidence = emptyList(),
            error = AgentError(finalError.code, finalError.message ?: "", finalError.retryable),
            meta = AgentMeta(
                startedAt = overallStartAt,
                finishedAt = finishedAt,
                durationMs = overallDurationMs,
                attempt = attemptsMade,
                provider = primaryClient.name,
            ),
        )
    }
}
