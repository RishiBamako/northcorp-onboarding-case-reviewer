package com.northcorp.casereviewer.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.northcorp.casereviewer.core.domain.repository.SettingsRepository
import com.northcorp.casereviewer.core.model.AgentRole
import com.northcorp.casereviewer.core.model.AppPreferences
import com.northcorp.casereviewer.core.model.AutonomyMode
import com.northcorp.casereviewer.core.model.LlmProviderMode
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "reviewer_settings")

@Singleton
class SettingsDataStoreRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) : SettingsRepository {

    private object Keys {
        val defaultAutonomyMode = stringPreferencesKey("default_autonomy_mode")
        val providerMode = stringPreferencesKey("provider_mode")
        val simulatedFailureRole = stringPreferencesKey("simulated_failure_role")
        val actorName = stringPreferencesKey("actor_name")
        val useFixedDemoClock = booleanPreferencesKey("use_fixed_demo_clock")
    }

    override val preferences: Flow<AppPreferences> = context.settingsDataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { prefs ->
            AppPreferences(
                defaultAutonomyMode = prefs[Keys.defaultAutonomyMode]
                    .enumOrDefault(AutonomyMode.HUMAN_APPROVAL),
                providerMode = prefs[Keys.providerMode]
                    .enumOrDefault(LlmProviderMode.MOCK),
                simulatedFailureRole = prefs[Keys.simulatedFailureRole]
                    ?.takeIf { it.isNotBlank() }
                    ?.let { runCatching { enumValueOf<AgentRole>(it) }.getOrNull() },
                actorName = prefs[Keys.actorName]
                    ?.takeIf { it.isNotBlank() }
                    ?: AppPreferences.DEFAULT_ACTOR,
                useFixedDemoClock = prefs[Keys.useFixedDemoClock] ?: true,
                fixedEvaluationInstant = AppPreferences.DEMO_EVALUATION_INSTANT,
            )
        }

    override suspend fun setDefaultAutonomyMode(mode: AutonomyMode) {
        context.settingsDataStore.edit { it[Keys.defaultAutonomyMode] = mode.name }
    }

    override suspend fun setProviderMode(mode: LlmProviderMode) {
        context.settingsDataStore.edit { it[Keys.providerMode] = mode.name }
    }

    override suspend fun setSimulatedFailureRole(role: AgentRole?) {
        context.settingsDataStore.edit { prefs ->
            if (role == null) prefs.remove(Keys.simulatedFailureRole) else prefs[Keys.simulatedFailureRole] = role.name
        }
    }

    override suspend fun setActorName(name: String) {
        context.settingsDataStore.edit { it[Keys.actorName] = name }
    }

    override suspend fun setUseFixedDemoClock(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.useFixedDemoClock] = enabled }
    }

    private inline fun <reified E : Enum<E>> String?.enumOrDefault(default: E): E =
        this?.let { runCatching { enumValueOf<E>(it) }.getOrNull() } ?: default
}
