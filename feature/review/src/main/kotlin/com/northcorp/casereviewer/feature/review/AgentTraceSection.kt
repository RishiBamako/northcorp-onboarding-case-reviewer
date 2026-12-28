package com.northcorp.casereviewer.feature.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.northcorp.casereviewer.core.designsystem.CodeBlock
import com.northcorp.casereviewer.core.designsystem.PillTone
import com.northcorp.casereviewer.core.designsystem.SectionCard
import com.northcorp.casereviewer.core.designsystem.StatusPill
import com.northcorp.casereviewer.core.model.AgentRole
import com.northcorp.casereviewer.core.model.ReviewRunDetail
import com.northcorp.casereviewer.core.model.RunStatus
import com.northcorp.casereviewer.core.model.StoredAgentResult

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AgentTraceSection(
    detail: ReviewRunDetail?,
    isRunning: Boolean,
) {
    SectionCard(
        title = "Agent execution trace",
        subtitle = "Typed findings, evidence, retries and raw structured output for every agent.",
    ) {
        if (detail == null) {
            Text(
                text = if (isRunning) "Starting workflow…" else "Run a review to see the execution trace.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@SectionCard
        }
        val active = isRunning || detail.run.status == RunStatus.RUNNING
        AgentRole.entries.forEachIndexed { index, role ->
            if (index > 0) Spacer(modifier = Modifier.height(12.dp))
            val result = detail.agentResults.firstOrNull { it.agent == role }
            if (result != null) {
                AgentResultBlock(result)
            } else {
                PendingAgentBlock(role = role, active = active)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AgentResultBlock(result: StoredAgentResult) {
    var showRaw by rememberSaveable(result.agent.name) { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = result.agent.displayName(),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = result.agent.goal(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    StatusPill(text = result.status.name, tone = result.status.tone())
                    result.verdict?.let { verdict ->
                        Spacer(modifier = Modifier.height(4.dp))
                        StatusPill(text = "VERDICT ${verdict.name}", tone = verdict.tone())
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StatusPill(text = "Attempts: ${result.meta.attempt}", tone = PillTone.NEUTRAL)
                StatusPill(text = "Confidence: ${formatConfidence(result.confidence)}", tone = PillTone.NEUTRAL)
                StatusPill(text = "Duration: ${result.meta.durationMs} ms", tone = PillTone.NEUTRAL)
                result.meta.provider?.let { provider ->
                    StatusPill(text = "Provider: $provider", tone = PillTone.NEUTRAL)
                }
            }

            result.error?.let { error ->
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ) {
                    Text(
                        text = "${error.code} (retryable=${error.retryable}): ${error.message}",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            if (result.reasons.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Findings",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(4.dp))
                result.reasons.forEach { reason ->
                    Text(
                        text = "• $reason",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
            }

            if (result.evidence.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Evidence: ${result.evidence.joinToString(", ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
            TextButton(onClick = { showRaw = !showRaw }) {
                Text(if (showRaw) "Hide raw typed output" else "Show raw typed output")
            }
            if (showRaw) {
                CodeBlock(text = prettyJson(result.outputJson))
            }
            Text(
                text = "Started ${formatTimestamp(result.meta.startedAt)} · Finished ${formatTimestamp(result.meta.finishedAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun PendingAgentBlock(
    role: AgentRole,
    active: Boolean,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = role.displayName(),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = if (active) "Waiting for agent result…" else "Not executed (the workflow ended before this step).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            StatusPill(
                text = if (active) "PENDING" else "NOT RUN",
                tone = if (active) PillTone.INFO else PillTone.NEUTRAL,
            )
        }
    }
}
