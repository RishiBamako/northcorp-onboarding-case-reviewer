package com.northcorp.casereviewer.feature.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.northcorp.casereviewer.core.designsystem.EmptyState
import com.northcorp.casereviewer.core.designsystem.PillTone
import com.northcorp.casereviewer.core.designsystem.StatusPill
import com.northcorp.casereviewer.core.model.Recommendation
import com.northcorp.casereviewer.core.model.ReviewRunSummary
import com.northcorp.casereviewer.core.model.RunStatus
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    onBack: () -> Unit,
    onOpenReview: (caseId: String, runId: String) -> Unit,
    viewModel: HistoryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Run history") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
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

            state.runs.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyState(
                        icon = Icons.Outlined.History,
                        title = "No review runs yet",
                        message = "Select a case and run a review to see its execution trace and outcome here.",
                    )
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(items = state.runs, key = { it.run.id }) { summary ->
                        HistoryCard(
                            summary = summary,
                            onClick = { onOpenReview(summary.run.caseId, summary.run.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryCard(
    summary: ReviewRunSummary,
    onClick: () -> Unit,
) {
    val run = summary.run
    OutlinedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = summary.caseName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = run.caseId,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.size(8.dp))
                StatusPill(text = run.status.label(), tone = run.status.tone())
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "${formatHistoryTimestamp(run.createdAt)} · ${run.autonomyMode.label()}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val recommendation = run.recommendation
            if (recommendation != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatusPill(text = recommendation.recommendation.name, tone = recommendation.recommendation.tone())
                    Text(
                        text = "Confidence ${(recommendation.confidence * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            run.failureReason?.let { failureReason ->
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = failureReason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

private fun formatHistoryTimestamp(iso: String): String = runCatching {
    DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm 'UTC'")
        .withZone(ZoneOffset.UTC)
        .format(Instant.parse(iso))
}.getOrDefault(iso)

private fun RunStatus.label(): String = when (this) {
    RunStatus.RUNNING -> "RUNNING"
    RunStatus.AWAITING_HUMAN_DECISION -> "AWAITING HUMAN"
    RunStatus.ESCALATED_AWAITING_HUMAN -> "ESCALATED"
    RunStatus.AUTO_RESOLVED -> "AUTO RESOLVED"
    RunStatus.HUMAN_RESOLVED -> "HUMAN RESOLVED"
    RunStatus.FAILED -> "FAILED"
}

private fun RunStatus.tone(): PillTone = when (this) {
    RunStatus.RUNNING -> PillTone.INFO
    RunStatus.AWAITING_HUMAN_DECISION, RunStatus.ESCALATED_AWAITING_HUMAN -> PillTone.WARNING
    RunStatus.AUTO_RESOLVED, RunStatus.HUMAN_RESOLVED -> PillTone.SUCCESS
    RunStatus.FAILED -> PillTone.ERROR
}

private fun Recommendation.tone(): PillTone = when (this) {
    Recommendation.APPROVE -> PillTone.SUCCESS
    Recommendation.REJECT -> PillTone.ERROR
    Recommendation.REFER -> PillTone.WARNING
}

private fun com.northcorp.casereviewer.core.model.AutonomyMode.label(): String = when (this) {
    com.northcorp.casereviewer.core.model.AutonomyMode.HUMAN_APPROVAL -> "Human approval required"
    com.northcorp.casereviewer.core.model.AutonomyMode.EXCEPTION_ONLY -> "Human review only on exception"
}
