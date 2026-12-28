package com.northcorp.casereviewer.core.database

import android.content.Context
import androidx.room.Room
import com.northcorp.casereviewer.core.domain.repository.CaseRepository
import com.northcorp.casereviewer.core.domain.repository.ReviewRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): OnboardingReviewDatabase =
        Room.databaseBuilder(
            context,
            OnboardingReviewDatabase::class.java,
            OnboardingReviewDatabase.DATABASE_NAME,
        ).build()

    @Provides
    fun provideCaseDao(database: OnboardingReviewDatabase): CaseDao = database.caseDao()

    @Provides
    fun provideReviewDao(database: OnboardingReviewDatabase): ReviewDao = database.reviewDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class DatabaseBindingsModule {
    @Binds
    @Singleton
    abstract fun bindCaseRepository(impl: RoomCaseRepository): CaseRepository

    @Binds
    @Singleton
    abstract fun bindReviewRepository(impl: RoomReviewRepository): ReviewRepository
}
