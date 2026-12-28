package com.northcorp.casereviewer.core.domain.di

import java.util.UUID
import javax.inject.Inject
import javax.inject.Qualifier
import kotlinx.coroutines.CoroutineDispatcher

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class RemoteLlmConfigured

interface DispatcherProvider {
    val io: CoroutineDispatcher
    val default: CoroutineDispatcher
    val main: CoroutineDispatcher
}

fun interface IdGenerator {
    fun newId(prefix: String): String
}

class UuidIdGenerator @Inject constructor() : IdGenerator {
    override fun newId(prefix: String): String = "$prefix-${UUID.randomUUID()}"
}
