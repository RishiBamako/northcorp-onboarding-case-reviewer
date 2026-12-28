package com.northcorp.casereviewer.feature.review

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.northcorp.casereviewer.core.designsystem.EmptyState
import com.northcorp.casereviewer.core.designsystem.LabeledValue
import com.northcorp.casereviewer.core.designsystem.PillTone
import com.northcorp.casereviewer.core.designsystem.SectionCard
import com.northcorp.casereviewer.core.designsystem.StatusPill
import com.northcorp.casereviewer.core.model.ActionStatus
import com.northcorp.casereviewer.core.model.AutonomyMode
import com.northcorp.casereviewer.core.model.CommittedBy
import com.northcorp.casereviewer.core.model.Recommendation
import com.northcorp.casereviewer.core.model.ReviewRun
import com.northcorp.casereviewer.core.model.ReviewRunDetail
import com.northcorp.casereviewer.core.model.RunStatus
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(
    onBack: () -> Unit,
    viewModel: ReviewViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            launch { snackbarHostState.showSnackbar(message) }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.sharePayloads.collect { payload ->
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Onboarding review run audit export")
                putExtra(Intent.EXTRA_TEXT, payload)
            }
            runCatching { context.startActivity(Intent.createChooser(sendIntent, "Share audit JSON")) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = state.case?.customer?.fullName ?: "Case review",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (state.case != null) {
                            Text(
                                text = state.case?.id.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        when {
            state.isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }

            state.case == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyState(
                        title = "Case not found",
                        message = "This synthetic case no longer exists in the local database.",
                    )
                }
            }

            else -> {
                val onboardingCase = state.case ?: return@Scaffold
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    androidx.compose.material3.PrimaryTabRow(selectedTabIndex = selectedTab) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            text = { Text("Review") },
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = { Text("Case data") },
                        )
                        Tab(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            text = { Text("Audit") },
                        )
                    }
                    when (selectedTab) {
                        0 -> ReviewTab(state = state, viewModel = viewModel)
                        1 -> CaseDataTab(onboardingCase = onboardingCase)
                        else -> AuditTab(state = state, viewModel = viewModel)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewTab(
    state: ReviewUiState,
    viewModel: ReviewViewModel,
) {
    val detail = state.detail
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { RunControlCard(state = state, viewModel = viewModel) }
        if (state.isRunning) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }
        if (detail == null) {
            item {
                EmptyState(
                    icon = Icons.Outlined.FactCheck,
                    title = "No review run selected",
                    message = "Choose an autonomy mode and tap Run review. Recommendations, the action gate and the live trace will appear here.",
                )
            }
        } else {
            item { RunStatusCard(detail = detail) }
            item { RecommendationCard(detail = detail) }
            item { ActionGateCard(detail = detail, state = state, viewModel = viewModel) }
        }
        item { AgentTraceSection(detail = detail, isRunning = state.isRunning) }
        if (state.runs.isNotEmpty()) {
            item {
                RunHistoryList(
                    runs = state.runs,
                    selectedRunId = state.selectedRunId,
                    onSelect = viewModel::selectRun,
                )
            }
        }
        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun RunControlCard(
    state: ReviewUiState,
    viewModel: ReviewViewModel,
) {
    SectionCard(
        title = "Run review",
        subtitle = "Autonomy mode is chosen per run; the default comes from Settings.",
    ) {
        val options = listOf(
            AutonomyMode.HUMAN_APPROVAL to "Human approval",
            AutonomyMode.EXCEPTION_ONLY to "Exception only",
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, (mode, label) ->
                SegmentedButton(
                    selected = state.autonomyMode == mode,
                    onClick = { viewModel.setAutonomyMode(mode) },
                    enabled = !state.isRunning,
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                ) {
                    Text(label)
                }
            }
        }
        Text(
            text = state.autonomyMode.description(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 10.dp),
        )
        Spacer(modifier = Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StatusPill(
                text = "Provider: ${state.preferences.providerMode.name}",
                tone = PillTone.NEUTRAL,
            )
            StatusPill(
                text = if (state.preferences.useFixedDemoClock) "Eval date pinned: 2026-12-28" else "Eval date: device clock",
                tone = PillTone.INFO,
            )
            state.preferences.simulatedFailureRole?.let { role ->
                StatusPill(text = "Fault injection: ${role.name}", tone = PillTone.WARNING)
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Button(
            onClick = viewModel::runReview,
            enabled = !state.isRunning,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            if (state.isRunning) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Review running…")
            } else {
                Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Run review")
            }
        }
    }
}

@Composable
private fun RunStatusCard(detail: ReviewRunDetail) {
    val run = detail.run
    SectionCard(
        title = "Run status",
        trailing = { StatusPill(text = run.status.label(), tone = run.status.tone()) },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LabeledValue(
                label = "Run id",
                value = run.id,
                modifier = Modifier.weight(1f),
            )
            LabeledValue(
                label = "Autonomy mode",
                value = run.autonomyMode.label(),
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LabeledValue(
                label = "Started",
                value = formatTimestamp(run.createdAt),
                modifier = Modifier.weight(1f),
            )
            LabeledValue(
                label = "Finished",
                value = run.finishedAt?.let { formatTimestamp(it) } ?: "In progress",
                modifier = Modifier.weight(1f),
            )
        }
        run.failureReason?.let { failureReason ->
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = failureReason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (run.status == RunStatus.RUNNING) {
            Spacer(modifier = Modifier.height(10.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecommendationCard(detail: ReviewRunDetail) {
    val recommendation = detail.run.recommendation
    SectionCard(
        title = "Recommendation",
        subtitle = "Advisory output synthesised from typed upstream agent results.",
        trailing = {
            if (recommendation != null) {
                StatusPill(text = recommendation.recommendation.name, tone = recommendation.recommendation.tone())
            }
        },
    ) {
        if (recommendation == null) {
            Text(
                text = "No recommendation has been produced yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@SectionCard
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Confidence ${formatConfidence(recommendation.confidence)}",
                style = MaterialTheme.typography.labelLarge,
            )
            Spacer(modifier = Modifier.width(12.dp))
            LinearProgressIndicator(
                progress = { recommendation.confidence.coerceIn(0.0, 1.0).toFloat() },
                modifier = Modifier.weight(1f),
            )
        }
        if (recommendation.requiresHumanAction) {
            Spacer(modifier = Modifier.height(8.dp))
            StatusPill(text = "HUMAN ACTION REQUIRED", tone = PillTone.WARNING)
        }

        Spacer(modifier = Modifier.height(12.dp))
        Text("Basis of recommendation", style = MaterialTheme.typography.titleSmall)
        Spacer(modifier = Modifier.height(4.dp))
        recommendation.rationale.forEach { reason ->
            Text(
                text = "• $reason",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 3.dp),
            )
        }

        if (recommendation.basis.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text("Agent contributions", style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(6.dp))
            recommendation.basis.forEach { basis ->
                Column(modifier = Modifier.padding(bottom = 6.dp)) {
                    Text(
                        text = basis.agent.displayName(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = basis.contribution,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (recommendation.policyNotes.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text("Policy notes", style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                recommendation.policyNotes.forEach { note ->
                    StatusPill(
                        text = note,
                        tone = if (note.startsWith("POLICY_GUARD") || note.contains("SAFE_FALLBACK")) PillTone.WARNING else PillTone.INFO,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionGateCard(
    detail: ReviewRunDetail,
    state: ReviewUiState,
    viewModel: ReviewViewModel,
) {
    val action = detail.action
    SectionCard(
        title = "Action gate",
        subtitle = "Recommendations are advisory. Only the ActionGateway commits an executable action.",
    ) {
        if (action == null) {
            Text(
                text = "No action proposal has been recorded for this run.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@SectionCard
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StatusPill(text = "Proposed: ${action.proposedType.label()}", tone = PillTone.NEUTRAL)
            StatusPill(text = "Status ${action.status.label()}", tone = action.status.tone())
            action.committedBy?.let { committedBy ->
                StatusPill(
                    text = "Committed by ${committedBy.label()}",
                    tone = if (committedBy == CommittedBy.AUTO_POLICY) PillTone.SUCCESS else PillTone.INFO,
                )
            }
        }

        action.committedType?.let { committedType ->
            Spacer(modifier = Modifier.height(8.dp))
            val overrideNote = if (committedType != action.proposedType) {
                " (override of proposal: ${action.proposedType.label()})"
            } else {
                ""
            }
            Text(
                text = "Committed action: ${committedType.label()}$overrideNote",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        action.committedAt?.let { committedAt ->
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Committed at ${formatTimestamp(committedAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (action.committedBy == CommittedBy.AUTO_POLICY) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Auto-resolved under exception_only: the recommendation was a clean APPROVE, every agent result was OK, and no exception reasons were raised.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (detail.exceptionReasons.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("Why human review is required", style = MaterialTheme.typography.titleSmall)
                    Spacer(modifier = Modifier.height(4.dp))
                    detail.exceptionReasons.forEach { reason ->
                        Text(
                            text = "• $reason",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(bottom = 2.dp),
                        )
                    }
                }
            }
        }

        val awaitingHuman = detail.run.status == RunStatus.AWAITING_HUMAN_DECISION ||
            detail.run.status == RunStatus.ESCALATED_AWAITING_HUMAN
        if (awaitingHuman && action.status == ActionStatus.PROPOSED) {
            Spacer(modifier = Modifier.height(14.dp))
            Text("Human decision", style = MaterialTheme.typography.titleSmall)
            Text(
                text = "Your decision is authoritative and is recorded in the append-only audit trail. It may differ from the agent proposal; overrides are flagged.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = state.actor,
                onValueChange = viewModel::setActor,
                label = { Text("Reviewer (actor)") },
                singleLine = true,
                enabled = !state.isSubmitting,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = state.reason,
                onValueChange = viewModel::setReason,
                label = { Text("Reason (optional)") },
                enabled = !state.isSubmitting,
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { viewModel.submitDecision(Recommendation.APPROVE) },
                    enabled = !state.isSubmitting,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Approve")
                }
                OutlinedButton(
                    onClick = { viewModel.submitDecision(Recommendation.REFER) },
                    enabled = !state.isSubmitting,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Refer")
                }
                OutlinedButton(
                    onClick = { viewModel.submitDecision(Recommendation.REJECT) },
                    enabled = !state.isSubmitting,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Reject")
                }
            }
            if (state.isSubmitting) {
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }

        if (detail.humanDecisions.isNotEmpty()) {
            Spacer(modifier = Modifier.height(14.dp))
            Text("Human decisions", style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(6.dp))
            detail.humanDecisions.forEach { decision ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StatusPill(text = decision.decision.name, tone = decision.decision.tone())
                            Text(text = decision.actor, style = MaterialTheme.typography.labelMedium)
                        }
                        decision.reason?.let { reason ->
                            Text(
                                text = "Reason: $reason",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        Text(
                            text = formatTimestamp(decision.createdAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RunHistoryList(
    runs: List<ReviewRun>,
    selectedRunId: String?,
    onSelect: (String) -> Unit,
) {
    SectionCard(
        title = "Run history",
        subtitle = "Tap a run to inspect its recommendation, trace and audit trail.",
    ) {
        runs.forEach { run ->
            val selected = run.id == selectedRunId
            Surface(
                onClick = { onSelect(run.id) },
                shape = RoundedCornerShape(12.dp),
                color = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                },
                border = BorderStroke(
                    width = 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = formatTimestamp(run.createdAt),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        StatusPill(text = run.status.label(), tone = run.status.tone())
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StatusPill(text = run.autonomyMode.label(), tone = PillTone.NEUTRAL)
                        run.recommendation?.let { recommendation ->
                            StatusPill(
                                text = recommendation.recommendation.name,
                                tone = recommendation.recommendation.tone(),
                            )
                            Text(
                                text = "Confidence ${formatConfidence(recommendation.confidence)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
