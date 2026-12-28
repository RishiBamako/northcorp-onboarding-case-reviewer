package com.northcorp.casereviewer.core.domain.testing

import com.northcorp.casereviewer.core.domain.agents.AgentRegistry
import com.northcorp.casereviewer.core.domain.agents.DocumentCompletenessAgent
import com.northcorp.casereviewer.core.domain.agents.IdentityConsistencyAgent
import com.northcorp.casereviewer.core.domain.agents.RecommendationAgent
import com.northcorp.casereviewer.core.domain.agents.RiskIndicatorAgent
import com.northcorp.casereviewer.core.domain.error.LlmClientException
import com.northcorp.casereviewer.core.domain.gateway.ActionGateway
import com.northcorp.casereviewer.core.domain.llm.DefaultLlmClientRouter
import com.northcorp.casereviewer.core.domain.llm.LlmClient
import com.northcorp.casereviewer.core.domain.llm.LlmClientRouter
import com.northcorp.casereviewer.core.domain.llm.LlmRequest
import com.northcorp.casereviewer.core.domain.llm.LlmResponse
import com.northcorp.casereviewer.core.domain.llm.MockLlmClient
import com.northcorp.casereviewer.core.domain.orchestrator.OrchestratorConfig
import com.northcorp.casereviewer.core.domain.orchestrator.ReviewOrchestrator
import com.northcorp.casereviewer.core.domain.validation.CaseValidator
import com.northcorp.casereviewer.core.model.AgentRole
import com.northcorp.casereviewer.core.model.AppJson
import com.northcorp.casereviewer.core.model.OnboardingCase
import com.northcorp.casereviewer.core.model.Recommendation
import com.northcorp.casereviewer.core.model.RecommendationOutput
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.serialization.encodeToString
import org.junit.Assert.fail

val FIXED_CLOCK: Clock = Clock.fixed(Instant.parse("2026-12-28T09:00:00Z"), ZoneOffset.UTC)

fun loadSampleRaw(name: String): String =
    object {}.javaClass.classLoader!!.getResource("$name.json")?.readText()
        ?: error("Missing test resource sample-data/$name.json")

fun loadSample(name: String): OnboardingCase =
    AppJson.decodeFromString(OnboardingCase.serializer(), loadSampleRaw(name))

class TestLlmClient(
    override val name: String,
    private val handler: suspend (LlmRequest) -> LlmResponse,
) : LlmClient {
    override suspend fun generate(request: LlmRequest): LlmResponse = handler(request)
}

private fun mock(): MockLlmClient = MockLlmClient()

fun scriptedClient(
    name: String = "scripted",
    handler: suspend (LlmRequest, MockLlmClient) -> LlmResponse?,
): LlmClient {
    val delegate = mock()
    return TestLlmClient(name) { request ->
        handler(request, delegate) ?: delegate.generate(request)
    }
}

fun alwaysFailClient(
    role: AgentRole,
    code: String = "LLM_UNAVAILABLE",
    retryable: Boolean = true,
    name: String = "scripted",
): LlmClient = scriptedClient(name) { request, _ ->
    if (request.role == role) throw LlmClientException(code, "Scripted failure for $role", retryable)
    null
}

fun failTimesClient(
    role: AgentRole,
    times: Int,
    code: String = "LLM_UNAVAILABLE",
    retryable: Boolean = true,
): LlmClient {
    val calls = AtomicInteger(0)
    return scriptedClient { request, _ ->
        if (request.role == role && calls.incrementAndGet() <= times) {
            throw LlmClientException(code, "Transient failure #${calls.get()} for $role", retryable)
        }
        null
    }
}

fun malformedTimesClient(
    role: AgentRole,
    times: Int,
): LlmClient {
    val calls = AtomicInteger(0)
    return scriptedClient { request, _ ->
        if (request.role == role && calls.incrementAndGet() <= times) {
            LlmResponse(providerName = "scripted", rawJson = "{ this is not valid JSON")
        } else {
            null
        }
    }
}

fun hangingClient(
    role: AgentRole,
    delayMs: Long = 60_000,
): LlmClient = scriptedClient { request, _ ->
    if (request.role == role) delay(delayMs)
    null
}

fun approveDraftRecommendationClient(): LlmClient = scriptedClient { request, _ ->
    if (request.role != AgentRole.RECOMMENDATION) {
        null
    } else {
        val draft = RecommendationOutput(
            recommendation = Recommendation.APPROVE,
            rationale = listOf("Model draft says approve everything."),
            basis = emptyList(),
            confidence = 0.99,
            requiresHumanAction = false,
            policyNotes = emptyList(),
        )
        LlmResponse(
            providerName = "scripted",
            rawJson = AppJson.encodeToString(RecommendationOutput.serializer(), draft),
        )
    }
}

class Harness(
    val clock: Clock,
    val caseRepository: InMemoryCaseRepository,
    val reviewRepository: InMemoryReviewRepository,
    val actionGateway: ActionGateway,
    val agents: AgentRegistry,
    val orchestrator: ReviewOrchestrator,
    val router: LlmClientRouter,
) {
    suspend fun seed(case: OnboardingCase): OnboardingCase {
        caseRepository.upsertCase(case)
        return case
    }

    suspend fun seedSample(name: String): OnboardingCase = seed(loadSample(name))
}

fun createHarness(
    dispatcher: CoroutineDispatcher,
    clock: Clock = FIXED_CLOCK,
    router: LlmClientRouter = DefaultLlmClientRouter(mockClient = MockLlmClient(), remoteClient = null),
    config: OrchestratorConfig = OrchestratorConfig(
        maxRetries = 2,
        timeoutMs = 1_000,
        retryBackoffMs = 0,
        maxAgentSteps = 30,
        enableMockFallback = true,
    ),
): Harness {
    val caseRepository = InMemoryCaseRepository()
    val reviewRepository = InMemoryReviewRepository(clock, caseRepository)
    val actionGateway = ActionGateway(reviewRepository, clock)
    val agents = AgentRegistry(
        documentCompleteness = DocumentCompletenessAgent(),
        identityConsistency = IdentityConsistencyAgent(),
        riskIndicator = RiskIndicatorAgent(),
        recommendation = RecommendationAgent(),
    )
    val orchestrator = ReviewOrchestrator(
        caseRepository = caseRepository,
        reviewRepository = reviewRepository,
        agents = agents,
        actionGateway = actionGateway,
        llmClientRouter = router,
        caseValidator = CaseValidator(),
        clock = clock,
        dispatchers = TestDispatcherProvider(dispatcher),
        config = config,
    )
    return Harness(
        clock = clock,
        caseRepository = caseRepository,
        reviewRepository = reviewRepository,
        actionGateway = actionGateway,
        agents = agents,
        orchestrator = orchestrator,
        router = router,
    )
}

suspend fun <T : Throwable> expectThrows(type: Class<T>, block: suspend () -> Unit): T {
    try {
        block()
    } catch (error: Throwable) {
        if (type.isInstance(error)) return type.cast(error)
        throw error
    }
    fail("Expected ${type.simpleName} to be thrown")
    throw AssertionError("unreachable")
}
