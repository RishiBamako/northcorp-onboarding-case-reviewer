package com.northcorp.casereviewer.feature.cases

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.northcorp.casereviewer.core.designsystem.SectionCard
import com.northcorp.casereviewer.core.model.EmploymentStatus
import com.northcorp.casereviewer.core.model.IdentityDocumentType
import com.northcorp.casereviewer.core.model.ProofType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateCaseScreen(
    onBack: () -> Unit,
    onCreated: (String) -> Unit,
    viewModel: CreateCaseViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val form = state.form

    LaunchedEffect(state.createdCaseId) {
        state.createdCaseId?.let { caseId ->
            viewModel.consumeCreatedCase()
            onCreated(caseId)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Create synthetic case") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Synthetic data only. Do not enter real customer or banking information. Defaults are fictional example values.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            ErrorSummary(errors = state.errors)

            SectionCard(title = "Customer profile") {
                FormTextField(
                    value = form.fullName,
                    onValueChange = { value -> viewModel.update { it.copy(fullName = value) } },
                    label = "Full name",
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FormTextField(
                        value = form.dob,
                        onValueChange = { value -> viewModel.update { it.copy(dob = value) } },
                        label = "Date of birth",
                        placeholder = "YYYY-MM-DD",
                        modifier = Modifier.weight(1f),
                    )
                    FormTextField(
                        value = form.nationality,
                        onValueChange = { value -> viewModel.update { it.copy(nationality = value) } },
                        label = "Nationality",
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                FormTextField(
                    value = form.email,
                    onValueChange = { value -> viewModel.update { it.copy(email = value) } },
                    label = "Email",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                )
                Spacer(modifier = Modifier.height(10.dp))
                FormTextField(
                    value = form.phone,
                    onValueChange = { value -> viewModel.update { it.copy(phone = value) } },
                    label = "Phone",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                )
            }

            SectionCard(title = "Identity details") {
                FormDropdown(
                    label = "Document type",
                    selected = form.documentType,
                    options = IdentityDocumentType.entries,
                    optionLabel = { it.name },
                    onSelect = { value -> viewModel.update { it.copy(documentType = value) } },
                )
                Spacer(modifier = Modifier.height(10.dp))
                FormTextField(
                    value = form.documentNumber,
                    onValueChange = { value -> viewModel.update { it.copy(documentNumber = value) } },
                    label = "Document number",
                )
                Spacer(modifier = Modifier.height(10.dp))
                FormTextField(
                    value = form.nameOnDocument,
                    onValueChange = { value -> viewModel.update { it.copy(nameOnDocument = value) } },
                    label = "Name on document",
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FormTextField(
                        value = form.dobOnDocument,
                        onValueChange = { value -> viewModel.update { it.copy(dobOnDocument = value) } },
                        label = "DOB on document",
                        placeholder = "YYYY-MM-DD",
                        modifier = Modifier.weight(1f),
                    )
                    FormTextField(
                        value = form.expiryDate,
                        onValueChange = { value -> viewModel.update { it.copy(expiryDate = value) } },
                        label = "Expiry date",
                        placeholder = "YYYY-MM-DD",
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                SwitchRow(
                    title = "Selfie / liveness provided (profile)",
                    checked = form.selfieProvided,
                    onCheckedChange = { value -> viewModel.update { it.copy(selfieProvided = value) } },
                )
            }

            SectionCard(title = "Address details") {
                FormTextField(
                    value = form.addressLine1,
                    onValueChange = { value -> viewModel.update { it.copy(addressLine1 = value) } },
                    label = "Address line 1",
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FormTextField(
                        value = form.city,
                        onValueChange = { value -> viewModel.update { it.copy(city = value) } },
                        label = "City",
                        modifier = Modifier.weight(1f),
                    )
                    FormTextField(
                        value = form.postcode,
                        onValueChange = { value -> viewModel.update { it.copy(postcode = value) } },
                        label = "Postcode",
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                FormTextField(
                    value = form.country,
                    onValueChange = { value -> viewModel.update { it.copy(country = value) } },
                    label = "Country",
                )
                Spacer(modifier = Modifier.height(10.dp))
                FormDropdown(
                    label = "Proof of address type",
                    selected = form.proofType,
                    options = ProofType.entries,
                    optionLabel = { it.name },
                    onSelect = { value -> viewModel.update { it.copy(proofType = value) } },
                )
                Spacer(modifier = Modifier.height(10.dp))
                FormTextField(
                    value = form.proofDate,
                    onValueChange = { value -> viewModel.update { it.copy(proofDate = value) } },
                    label = "Proof of address date",
                    placeholder = "YYYY-MM-DD",
                )
                Spacer(modifier = Modifier.height(6.dp))
                SwitchRow(
                    title = "Address matches identity records",
                    checked = form.matchesIdentityAddress,
                    onCheckedChange = { value -> viewModel.update { it.copy(matchesIdentityAddress = value) } },
                )
            }

            SectionCard(title = "Employment / company") {
                FormDropdown(
                    label = "Employment status",
                    selected = form.employmentStatus,
                    options = EmploymentStatus.entries,
                    optionLabel = { it.name },
                    onSelect = { value -> viewModel.update { it.copy(employmentStatus = value) } },
                )
                Spacer(modifier = Modifier.height(10.dp))
                FormTextField(
                    value = form.employerName,
                    onValueChange = { value -> viewModel.update { it.copy(employerName = value) } },
                    label = "Employer name",
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FormTextField(
                        value = form.companyNumber,
                        onValueChange = { value -> viewModel.update { it.copy(companyNumber = value) } },
                        label = "Company number",
                        modifier = Modifier.weight(1f),
                    )
                    FormTextField(
                        value = form.annualIncome,
                        onValueChange = { value -> viewModel.update { it.copy(annualIncome = value) } },
                        label = "Annual income",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                FormTextField(
                    value = form.tenureMonths,
                    onValueChange = { value -> viewModel.update { it.copy(tenureMonths = value) } },
                    label = "Tenure (months)",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }

            SectionCard(
                title = "Supporting documents",
                subtitle = "Required: identity document, proof of address and selfie.",
            ) {
                SwitchRow(
                    title = "Identity document provided",
                    checked = form.identityDocProvided,
                    onCheckedChange = { value -> viewModel.update { it.copy(identityDocProvided = value) } },
                )
                SwitchRow(
                    title = "Identity document readable",
                    checked = form.identityDocReadable,
                    onCheckedChange = { value -> viewModel.update { it.copy(identityDocReadable = value) } },
                    enabled = form.identityDocProvided,
                )
                SwitchRow(
                    title = "Proof of address provided",
                    checked = form.proofDocProvided,
                    onCheckedChange = { value -> viewModel.update { it.copy(proofDocProvided = value) } },
                )
                SwitchRow(
                    title = "Proof of address readable",
                    checked = form.proofDocReadable,
                    onCheckedChange = { value -> viewModel.update { it.copy(proofDocReadable = value) } },
                    enabled = form.proofDocProvided,
                )
                SwitchRow(
                    title = "Selfie document provided",
                    checked = form.selfieDocProvided,
                    onCheckedChange = { value -> viewModel.update { it.copy(selfieDocProvided = value) } },
                )
                SwitchRow(
                    title = "Selfie document readable",
                    checked = form.selfieDocReadable,
                    onCheckedChange = { value -> viewModel.update { it.copy(selfieDocReadable = value) } },
                    enabled = form.selfieDocProvided,
                )
            }

            SectionCard(title = "Basic risk indicators") {
                SwitchRow(
                    title = "Politically exposed person (PEP)",
                    checked = form.pep,
                    onCheckedChange = { value -> viewModel.update { it.copy(pep = value) } },
                )
                SwitchRow(
                    title = "Sanctions / watchlist hit",
                    checked = form.sanctionsHit,
                    onCheckedChange = { value -> viewModel.update { it.copy(sanctionsHit = value) } },
                    supporting = "Hard-stop indicator: forces RECOMMENDATION to REJECT.",
                )
                SwitchRow(
                    title = "High-risk country",
                    checked = form.highRiskCountry,
                    onCheckedChange = { value -> viewModel.update { it.copy(highRiskCountry = value) } },
                )
                SwitchRow(
                    title = "Adverse media",
                    checked = form.adverseMedia,
                    onCheckedChange = { value -> viewModel.update { it.copy(adverseMedia = value) } },
                )
                Spacer(modifier = Modifier.height(10.dp))
                FormTextField(
                    value = form.priorRejections,
                    onValueChange = { value -> viewModel.update { it.copy(priorRejections = value) } },
                    label = "Prior onboarding rejections",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }

            Button(
                onClick = viewModel::submit,
                enabled = !state.isSaving,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                if (state.isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Saving…")
                } else {
                    Text("Save synthetic case")
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
