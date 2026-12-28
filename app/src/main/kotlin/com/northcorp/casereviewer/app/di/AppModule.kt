package com.northcorp.casereviewer.app.di

import com.northcorp.casereviewer.app.BuildConfig
import com.northcorp.casereviewer.core.domain.di.ApplicationScope
import com.northcorp.casereviewer.core.domain.di.DispatcherProvider
import com.northcorp.casereviewer.core.domain.di.IdGenerator
import com.northcorp.casereviewer.core.domain.di.RemoteLlmConfigured
import com.northcorp.casereviewer.core.domain.di.UuidIdGenerator
import com.northcorp.casereviewer.core.domain.llm.DefaultLlmClientRouter
import com.northcorp.casereviewer.core.domain.llm.LlmClientRouter
import com.northcorp.casereviewer.core.domain.llm.MockLlmClient
import com.northcorp.casereviewer.core.domain.orchestrator.OrchestratorConfig
import com.northcorp.casereviewer.core.network.LlmNetworkFactory
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

@Singleton
class AndroidDispatcherProvider @Inject constructor() : DispatcherProvider {
    override val io = Dispatchers.IO
    override val default = Dispatchers.Default
    override val main = Dispatchers.Main.immediate
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AppBindingsModule {
    @Binds
    @Singleton
    abstract fun bindDispatcherProvider(impl: AndroidDispatcherProvider): DispatcherProvider

    @Binds
    @Singleton
    abstract fun bindIdGenerator(impl: UuidIdGenerator): IdGenerator
}

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideClock(): Clock = Clock.systemUTC()

    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(dispatchers: DispatcherProvider): CoroutineScope =
        CoroutineScope(SupervisorJob() + dispatchers.io)

    @Provides
    @Singleton
    fun provideOrchestratorConfig(): OrchestratorConfig = OrchestratorConfig(
        maxRetries = BuildConfig.AGENT_MAX_RETRIES,
        timeoutMs = BuildConfig.AGENT_TIMEOUT_MS,
        retryBackoffMs = BuildConfig.AGENT_RETRY_BACKOFF_MS,
        maxAgentSteps = BuildConfig.AGENT_MAX_STEPS,
        enableMockFallback = true,
    )

    @Provides
    @Singleton
    @RemoteLlmConfigured
    fun provideRemoteLlmConfigured(): Boolean =
        BuildConfig.LLM_BASE_URL.isNotBlank() && BuildConfig.LLM_API_KEY.isNotBlank()

    @Provides
    @Singleton
    fun provideLlmClientRouter(mockClient: MockLlmClient): LlmClientRouter {
        val configured = BuildConfig.LLM_BASE_URL.isNotBlank() && BuildConfig.LLM_API_KEY.isNotBlank()
        val remoteClient = if (configured) {
            LlmNetworkFactory.create(
                baseUrl = BuildConfig.LLM_BASE_URL,
                apiKey = BuildConfig.LLM_API_KEY,
                model = BuildConfig.LLM_MODEL,
                enableLogging = BuildConfig.DEBUG,
            )
        } else {
            null
        }
        return DefaultLlmClientRouter(mockClient = mockClient, remoteClient = remoteClient)
    }
}
