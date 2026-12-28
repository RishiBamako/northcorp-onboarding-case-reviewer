package com.northcorp.casereviewer.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.northcorp.casereviewer.core.designsystem.SectionCard
import com.northcorp.casereviewer.core.model.AgentRole
import com.northcorp.casereviewer.core.model.AutonomyMode
import com.northcorp.casereviewer.core.model.LlmProviderMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { padding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        val preferences = state.preferences
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionCard(
                title = "Default autonomy mode",
                subtitle = "Used as the starting selection on the review screen; each run can override it.",
            ) {
                val modes = listOf(
                    AutonomyMode.HUMAN_APPROVAL to "Human approval",
                    AutonomyMode.EXCEPTION_ONLY to "Exception only",
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    modes.forEachIndexed { index, (mode, label) ->
                        SegmentedButton(
                            selected = preferences.defaultAutonomyMode == mode,
                            onClick = { viewModel.setDefaultAutonomyMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                        ) {
                            Text(label)
                        }
                    }
                }
                Text(
                    text = if (preferences.defaultAutonomyMode == AutonomyMode.HUMAN_APPROVAL) {
                        "Every review pauses with a PROPOSED action until a human records a decision."
                    } else {
                        "Clean APPROVE recommendations auto-resolve; anything else escalates with explicit exception reasons."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }

            SectionCard(
                title = "LLM provider",
                subtitle = "Both modes use the same agent contracts, validation and policy guard.",
            ) {
                val providers = listOf(
                    LlmProviderMode.MOCK to "Mock (offline)",
                    LlmProviderMode.REMOTE to "Remote",
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    providers.forEachIndexed { index, (mode, label) ->
                        val enabled = mode != LlmProviderMode.REMOTE || state.remoteLlmConfigured
                        SegmentedButton(
                            selected = preferences.providerMode == mode,
                            onClick = { viewModel.setProviderMode(mode) },
                            enabled = enabled,
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = providers.size),
                        ) {
                            Text(label)
                        }
                    }
                }
                Text(
                    text = if (state.remoteLlmConfigured) {
                        "Remote provider is configured via build-time LLM_BASE_URL / LLM_API_KEY / LLM_MODEL. If it fails after retries, the workflow falls back to the deterministic mock and marks results DEGRADED."
                    } else {
                        "Remote provider is not configured. Set LLM_BASE_URL and LLM_API_KEY in your environment or local.properties (see .env.example) and rebuild to enable it. Mock mode is deterministic and fully offline."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }

            FaultInjectionCard(
                selected = preferences.simulatedFailureRole,
                onSelect = viewModel::setSimulatedFailureRole,
            )

            SectionCard(
                title = "Reviewer identity",
                subtitle = "Recorded as the actor on human decisions. Self-declared in this demo (no authentication).",
            ) {
                OutlinedTextField(
                    value = preferences.actorName,
                    onValueChange = viewModel::setActorName,
                    label = { Text("Actor name / email") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            SectionCard(
                title = "Evaluation clock",
                subtitle = "Date-sensitive checks use this instant so bundled sample cases stay reproducible.",
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.setUseFixedDemoClock(!preferences.useFixedDemoClock) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Pin evaluation date to 28 Dec 2026", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "Fixed instant: ${preferences.fixedEvaluationInstant}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = preferences.useFixedDemoClock,
                        onCheckedChange = viewModel::setUseFixedDemoClock,
                    )
                }
                Text(
                    text = if (preferences.useFixedDemoClock) {
                        "Active: 90-day proof-of-address freshness and document expiry are evaluated against the fixed date."
                    } else {
                        "Inactive: the device clock is used. Old synthetic samples may show stale/expired findings over time."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            SectionCard(
                title = "Data & security",
                subtitle = "Guardrails built into this demo",
            ) {
                listOf(
                    "Synthetic data only: imported cases must have isSynthetic=true; real customer data must never be entered.",
                    "All case, run, trace and audit data is stored locally in the Room (SQLite) database.",
                    "Recommendations are advisory. Only the ActionGateway can commit an action, and every commit is audited.",
                    "Remote LLM keys are read at build time and never shown or stored in app preferences.",
                ).forEach { line ->
                    Text(
                        text = "• $line",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FaultInjectionCard(
    selected: AgentRole?,
    onSelect: (AgentRole?) -> Unit,
) {
    SectionCard(
        title = "Fault injection (demo)",
        subtitle = "Injects a retryable failure for the selected agent in the next run to demonstrate retries, fallback and escalation.",
    ) {
        val options = listOf<Pair<AgentRole?, String>>(
            null to "None",
            AgentRole.DOCUMENT_COMPLETENESS to "Document agent",
            AgentRole.IDENTITY_CONSISTENCY to "Identity agent",
            AgentRole.RISK_INDICATOR to "Risk agent",
            AgentRole.RECOMMENDATION to "Recommendation agent",
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            options.forEach { (role, label) ->
                FilterChip(
                    selected = selected == role,
                    onClick = { onSelect(role) },
                    label = { Text(label) },
                )
            }
        }
        if (selected != null) {
            Text(
                text = "Active: ${selected.name} will fail after retries; a failed specialist degrades the recommendation to REFER, and a failed recommendation agent uses the safe policy fallback.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}
