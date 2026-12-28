package com.northcorp.casereviewer.core.network

import com.northcorp.casereviewer.core.model.AppJson
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

object LlmNetworkFactory {

    fun create(
        baseUrl: String,
        apiKey: String,
        model: String,
        enableLogging: Boolean,
        json: Json = AppJson,
    ): RemoteLlmClient {
        require(baseUrl.isNotBlank()) { "LLM base URL must not be blank" }
        val normalizedBaseUrl = baseUrl.trim().trimEnd('/') + "/"

        val clientBuilder = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .addInterceptor(CorrelationIdInterceptor())
            .addInterceptor(AuthInterceptor { apiKey })

        if (enableLogging) {
            // BASIC logs method/URL/status only: never headers, API keys or synthetic PII payloads.
            clientBuilder.addInterceptor(
                HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC },
            )
        }

        val retrofit = Retrofit.Builder()
            .baseUrl(normalizedBaseUrl)
            .client(clientBuilder.build())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()

        return RemoteLlmClient(
            api = retrofit.create(LlmApi::class.java),
            model = model,
        )
    }
}
