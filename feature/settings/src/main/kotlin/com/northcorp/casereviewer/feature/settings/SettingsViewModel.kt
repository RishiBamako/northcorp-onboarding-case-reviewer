package com.northcorp.casereviewer.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.northcorp.casereviewer.core.domain.di.RemoteLlmConfigured
import com.northcorp.casereviewer.core.domain.repository.SettingsRepository
import com.northcorp.casereviewer.core.model.AgentRole
import com.northcorp.casereviewer.core.model.AppPreferences
import com.northcorp.casereviewer.core.model.AutonomyMode
import com.northcorp.casereviewer.core.model.LlmProviderMode
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val isLoading: Boolean = true,
    val preferences: AppPreferences = AppPreferences(),
    val remoteLlmConfigured: Boolean = false,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    @RemoteLlmConfigured private val remoteLlmConfigured: Boolean,
) : ViewModel() {

    val uiState: StateFlow<SettingsUiState> = settingsRepository.preferences
        .map { preferences ->
            SettingsUiState(
                isLoading = false,
                preferences = preferences,
                remoteLlmConfigured = remoteLlmConfigured,
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SettingsUiState(remoteLlmConfigured = remoteLlmConfigured),
        )

    fun setDefaultAutonomyMode(mode: AutonomyMode) {
        viewModelScope.launch { settingsRepository.setDefaultAutonomyMode(mode) }
    }

    fun setProviderMode(mode: LlmProviderMode) {
        if (mode == LlmProviderMode.REMOTE && !remoteLlmConfigured) return
        viewModelScope.launch { settingsRepository.setProviderMode(mode) }
    }

    fun setSimulatedFailureRole(role: AgentRole?) {
        viewModelScope.launch { settingsRepository.setSimulatedFailureRole(role) }
    }

    fun setActorName(name: String) {
        viewModelScope.launch { settingsRepository.setActorName(name) }
    }

    fun setUseFixedDemoClock(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setUseFixedDemoClock(enabled) }
    }
}
