package com.northcorp.casereviewer.feature.cases

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.northcorp.casereviewer.core.designsystem.EmptyState
import com.northcorp.casereviewer.core.designsystem.PillTone
import com.northcorp.casereviewer.core.designsystem.StatusPill
import com.northcorp.casereviewer.core.model.CaseSource
import com.northcorp.casereviewer.core.model.OnboardingCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CasesScreen(
    onCaseClick: (String) -> Unit,
    onCreateClick: () -> Unit,
    onHistoryClick: () -> Unit,
    onSettingsClick: () -> Unit,
    viewModel: CasesViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) { readTextFromUri(context, uri) }
                if (text == null) {
                    viewModel.showMessage("Could not read the selected file.")
                } else {
                    viewModel.importJson(text)
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is CasesEvent.Message -> launch { snackbarHostState.showSnackbar(event.text) }
                is CasesEvent.OpenCase -> onCaseClick(event.caseId)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Onboarding Case Reviewer") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
                actions = {
                    IconButton(onClick = onHistoryClick) {
                        Icon(Icons.Outlined.History, contentDescription = "Run history")
                    }
                    IconButton(onClick = onSettingsClick) {
                        Icon(Icons.Outlined.Settings, contentDescription = "Settings")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (state.isImporting) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            when {
                state.isLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                OutlinedButton(
                                    onClick = { picker.launch(arrayOf("application/json", "text/plain", "*/*")) },
                                    modifier = Modifier.weight(1f),
                                    enabled = !state.isImporting,
                                ) {
                                    Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Import JSON")
                                }
                                Button(
                                    onClick = onCreateClick,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Create case")
                                }
                            }
                        }
                        item {
                            Text(
                                text = "Synthetic onboarding cases only. Select a case to review it with four specialised agents.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (state.cases.isEmpty()) {
                            item {
                                EmptyState(
                                    icon = Icons.Outlined.FolderOpen,
                                    title = "No synthetic cases yet",
                                    message = "Sample cases are seeded on first launch. You can also import a JSON file or create a case manually.",
                                )
                            }
                        } else {
                            items(items = state.cases, key = { it.id }) { onboardingCase ->
                                CaseCard(onboardingCase = onboardingCase, onClick = { onCaseClick(onboardingCase.id) })
                            }
                        }
                        item { Spacer(modifier = Modifier.height(72.dp)) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CaseCard(
    onboardingCase: OnboardingCase,
    onClick: () -> Unit,
) {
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
                        text = onboardingCase.customer.fullName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = onboardingCase.id,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.size(8.dp))
                StatusPill(text = "SYNTHETIC", tone = PillTone.INFO)
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "${onboardingCase.customer.nationality} · DOB ${onboardingCase.customer.dob} · ${onboardingCase.documents.size} documents",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusPill(
                    text = onboardingCase.source.name,
                    tone = if (onboardingCase.source == CaseSource.SAMPLE) PillTone.NEUTRAL else PillTone.INFO,
                )
                val risk = onboardingCase.riskIndicators
                if (risk.sanctionsHit) StatusPill("SANCTIONS HIT", PillTone.ERROR)
                if (risk.pep) StatusPill("PEP", PillTone.WARNING)
                if (risk.highRiskCountry) StatusPill("HIGH-RISK COUNTRY", PillTone.WARNING)
                if (risk.adverseMedia) StatusPill("ADVERSE MEDIA", PillTone.WARNING)
                if (risk.priorRejections > 0) StatusPill("PRIOR REJECTIONS ${risk.priorRejections}", PillTone.WARNING)
                if (!risk.sanctionsHit && !risk.pep && !risk.highRiskCountry && !risk.adverseMedia && risk.priorRejections == 0) {
                    StatusPill("NO RISK FLAGS", PillTone.SUCCESS)
                }
            }
        }
    }
}

private fun readTextFromUri(context: Context, uri: android.net.Uri): String? = runCatching {
    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
}.getOrNull()
