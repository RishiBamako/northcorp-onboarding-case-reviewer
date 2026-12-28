package com.northcorp.casereviewer.core.network

import retrofit2.http.Body
import retrofit2.http.POST

interface LlmApi {
    @POST("chat/completions")
    suspend fun chatCompletions(@Body request: ChatCompletionRequest): ChatCompletionResponse
}
