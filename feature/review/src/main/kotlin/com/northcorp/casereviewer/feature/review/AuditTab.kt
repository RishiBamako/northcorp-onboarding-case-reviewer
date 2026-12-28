package com.northcorp.casereviewer.feature.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import com.northcorp.casereviewer.core.designsystem.CodeBlock
import com.northcorp.casereviewer.core.designsystem.EmptyState
import com.northcorp.casereviewer.core.designsystem.SectionCard
import com.northcorp.casereviewer.core.designsystem.StatusPill
import com.northcorp.casereviewer.core.model.AuditEvent

@Composable
internal fun AuditTab(
    state: ReviewUiState,
    viewModel: ReviewViewModel,
) {
    val detail = state.detail
    if (detail == null) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        ) {
            item {
                EmptyState(
                    icon = Icons.Outlined.ReceiptLong,
                    title = "No audit trail yet",
                    message = "Run a review to generate the append-only workflow event log.",
                )
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (detail.exceptionReasons.isNotEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Exception reasons", style = MaterialTheme.typography.titleSmall)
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
        }
        item {
            SectionCard(
                title = "Audit export",
                subtitle = "Share the full run, typed agent results, findings and event log as pretty JSON.",
            ) {
                Button(
                    onClick = viewModel::buildAndShareExport,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Share audit JSON")
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "${detail.auditEvents.size} append-only events · run ${detail.run.id}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            Text(
                text = "Append-only audit trail",
                style = MaterialTheme.typography.titleMedium,
            )
        }
        items(items = detail.auditEvents, key = { it.id }) { event ->
            AuditEventRow(event = event)
        }
        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun AuditEventRow(event: AuditEvent) {
    var expanded by rememberSaveable(event.id) { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPill(text = event.type, tone = auditTone(event.type))
                Spacer(modifier = Modifier.width(8.dp))
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = formatTimestamp(event.at),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (event.payloadJson != null) {
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Hide payload" else "Show payload")
                }
                if (expanded) {
                    CodeBlock(text = prettyJson(event.payloadJson))
                }
            }
        }
    }
}
