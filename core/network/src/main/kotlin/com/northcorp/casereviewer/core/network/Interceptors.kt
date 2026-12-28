package com.northcorp.casereviewer.core.network

import java.util.UUID
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Adds the bearer token for OpenAI-compatible providers. The key is supplied at
 * composition time from BuildConfig (env/local.properties) and is never logged.
 */
class AuthInterceptor(
    private val apiKeyProvider: () -> String,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val apiKey = apiKeyProvider()
        if (apiKey.isBlank() || request.header(HEADER_AUTHORIZATION) != null) {
            return chain.proceed(request)
        }
        val authenticated = request.newBuilder()
            .header(HEADER_AUTHORIZATION, "Bearer $apiKey")
            .build()
        return chain.proceed(authenticated)
    }

    companion object {
        const val HEADER_AUTHORIZATION = "Authorization"
    }
}

/**
 * Attaches a correlation id to each outbound LLM request so an execution trace can
 * be tied back to provider logs without exposing request content.
 */
class CorrelationIdInterceptor(
    private val idProvider: () -> String = { UUID.randomUUID().toString() },
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request().newBuilder()
            .header(HEADER_REQUEST_ID, idProvider())
            .header(HEADER_CLIENT, CLIENT_NAME)
            .build()
        return chain.proceed(request)
    }

    companion object {
        const val HEADER_REQUEST_ID = "X-Request-Id"
        const val HEADER_CLIENT = "X-Client-Name"
        const val CLIENT_NAME = "onboarding-case-reviewer-android"
    }
}
