package com.northcorp.casereviewer.core.database

import android.content.Context
import com.northcorp.casereviewer.core.domain.repository.CaseRepository
import com.northcorp.casereviewer.core.domain.validation.CaseValidator
import com.northcorp.casereviewer.core.model.AppJson
import com.northcorp.casereviewer.core.model.CaseSource
import com.northcorp.casereviewer.core.model.OnboardingCase
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.decodeFromString

/**
 * Seeds the bundled synthetic sample cases from `sample-data/` (merged into app assets)
 * on first launch. Existing data is never overwritten.
 */
@Singleton
class SampleCaseSeeder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val caseRepository: CaseRepository,
    private val caseValidator: CaseValidator,
) {
    suspend fun seedIfNeeded() {
        if (caseRepository.countCases() > 0) return
        val files = context.assets.list("")
            ?.filter { it.endsWith(".json") }
            ?.sorted()
            .orEmpty()
        files.forEach { file ->
            val raw = runCatching {
                context.assets.open(file).bufferedReader().use { it.readText() }
            }.getOrNull() ?: return@forEach
            val parsed = runCatching {
                AppJson.decodeFromString(OnboardingCase.serializer(), raw)
            }.getOrNull() ?: return@forEach
            val case = parsed.copy(source = CaseSource.SAMPLE, isSynthetic = true)
            if (caseValidator.validate(case).isEmpty()) {
                caseRepository.upsertCase(case)
            }
        }
    }
}
