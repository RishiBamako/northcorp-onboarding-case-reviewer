package com.northcorp.casereviewer.core.database

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        CaseEntity::class,
        ReviewRunEntity::class,
        AgentResultEntity::class,
        AuditEventEntity::class,
        HumanDecisionEntity::class,
        ActionEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class OnboardingReviewDatabase : RoomDatabase() {
    abstract fun caseDao(): CaseDao
    abstract fun reviewDao(): ReviewDao

    companion object {
        const val DATABASE_NAME = "onboarding_review.db"
    }
}
