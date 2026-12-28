package com.northcorp.casereviewer.core.network

import com.northcorp.casereviewer.core.domain.error.LlmClientException
import com.northcorp.casereviewer.core.domain.llm.LlmRequest
import com.northcorp.casereviewer.core.model.AgentRole
import com.northcorp.casereviewer.core.model.AppJson
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class RemoteLlmClientTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun client(apiKey: String = "test-key"): RemoteLlmClient =
        LlmNetworkFactory.create(
            baseUrl = server.url("/v1").toString(),
            apiKey = apiKey,
            model = "test-model",
            enableLogging = false,
        )

    private fun request(): LlmRequest = LlmRequest(
        role = AgentRole.RISK_INDICATOR,
        instructions = "Return the risk analysis JSON.",
        input = buildJsonObject { put("sanctionsHit", false) },
    )

    private fun successResponse(content: String): MockResponse = MockResponse()
        .setResponseCode(200)
        .addHeader("Content-Type", "application/json")
        .setBody(
            """
            {
              "id": "cmpl-1",
              "model": "test-model-2026",
              "choices": [
                {
                  "index": 0,
                  "message": { "role": "assistant", "content": ${quote(content)} },
                  "finish_reason": "stop"
                }
              ],
              "usage": { "prompt_tokens": 12, "completion_tokens": 8, "total_tokens": 20 }
            }
            """.trimIndent(),
        )

    private fun quote(value: String): String = "\"" + value
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n") + "\""

    @Test
    fun `attaches auth and correlation headers and parses openai compatible response`() = runBlocking {
        server.enqueue(successResponse("""{"riskScore":0,"band":"LOW","factors":[],"hardStop":false}"""))

        val response = client().generate(request())

        assertEquals("openai-compatible", response.providerName)
        assertEquals("test-model-2026", response.model)
        assertEquals("""{"riskScore":0,"band":"LOW","factors":[],"hardStop":false}""", response.rawJson)
        assertEquals(12, response.promptTokens)
        assertEquals(8, response.completionTokens)

        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)
        assertEquals("/v1/chat/completions", recorded.path)
        assertEquals("Bearer test-key", recorded.getHeader("Authorization"))
        assertNotNull(recorded.getHeader("X-Request-Id"))
        assertEquals("onboarding-case-reviewer-android", recorded.getHeader("X-Client-Name"))

        val body = recorded.body.readUtf8()
        val parsedBody = AppJson.decodeFromString(ChatCompletionRequest.serializer(), body)
        assertEquals("test-model", parsedBody.model)
        assertEquals("json_object", parsedBody.responseFormat.type)
        assertEquals(2, parsedBody.messages.size)
        assertTrue(parsedBody.messages[0].content.contains("Return the risk analysis JSON."))
        assertEquals("""{"sanctionsHit":false}""", parsedBody.messages[1].content)
    }

    @Test
    fun `strips markdown code fences around json content`() = runBlocking {
        server.enqueue(successResponse("```json\n{\"recommendation\":\"REFER\"}\n```"))

        val response = client().generate(request())

        assertEquals("""{"recommendation":"REFER"}""", response.rawJson)
    }

    @Test
    fun `does not add authorization header when api key is blank`() = runBlocking {
        server.enqueue(successResponse("{}"))

        client(apiKey = "").generate(request())

        val recorded = server.takeRequest()
        assertNull(recorded.getHeader("Authorization"))
    }

    @Test
    fun `server errors and rate limits are classified as retryable`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(500))
        val serverError = expectLlmError { client().generate(request()) }
        assertEquals("LLM_HTTP_RETRYABLE", serverError.code)
        assertTrue(serverError.retryable)

        server.enqueue(MockResponse().setResponseCode(429))
        val rateLimited = expectLlmError { client().generate(request()) }
        assertEquals("LLM_HTTP_RETRYABLE", rateLimited.code)
        assertTrue(rateLimited.retryable)
    }

    @Test
    fun `client errors are permanent and empty content is retryable`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401))
        val unauthorized = expectLlmError { client().generate(request()) }
        assertEquals("LLM_HTTP_ERROR", unauthorized.code)
        assertTrue(!unauthorized.retryable)

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "application/json")
                .setBody("""{"id":"cmpl-2","choices":[]}"""),
        )
        val empty = expectLlmError { client().generate(request()) }
        assertEquals("LLM_EMPTY_RESPONSE", empty.code)
        assertTrue(empty.retryable)
    }

    private suspend fun expectLlmError(block: suspend () -> Unit): LlmClientException {
        try {
            block()
        } catch (error: LlmClientException) {
            return error
        }
        fail("Expected LlmClientException")
        throw AssertionError("unreachable")
    }
}
