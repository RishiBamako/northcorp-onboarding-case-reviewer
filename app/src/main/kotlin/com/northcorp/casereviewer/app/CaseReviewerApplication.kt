package com.northcorp.casereviewer.app

import android.app.Application
import com.northcorp.casereviewer.core.database.SampleCaseSeeder
import com.northcorp.casereviewer.core.domain.di.ApplicationScope
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@HiltAndroidApp
class CaseReviewerApplication : Application() {

    @Inject
    lateinit var sampleCaseSeeder: SampleCaseSeeder

    @Inject
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            runCatching { sampleCaseSeeder.seedIfNeeded() }
        }
    }
}
