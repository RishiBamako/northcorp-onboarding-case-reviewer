package com.northcorp.casereviewer.feature.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.northcorp.casereviewer.core.designsystem.LabeledValue
import com.northcorp.casereviewer.core.designsystem.PillTone
import com.northcorp.casereviewer.core.designsystem.SectionCard
import com.northcorp.casereviewer.core.designsystem.StatusPill
import com.northcorp.casereviewer.core.model.OnboardingCase
import java.util.Locale

@Composable
internal fun CaseDataTab(onboardingCase: OnboardingCase) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionCard(title = "Case record") {
                InfoRow("Case id", onboardingCase.id, "Source", onboardingCase.source.name)
                Spacer(modifier = Modifier.height(8.dp))
                InfoRow(
                    "Synthetic",
                    yesNo(onboardingCase.isSynthetic),
                    "Created at",
                    onboardingCase.createdAt?.let { formatTimestamp(it) } ?: "Not recorded",
                )
            }
        }
        item {
            SectionCard(title = "Customer profile") {
                InfoRow("Full name", onboardingCase.customer.fullName, "Date of birth", onboardingCase.customer.dob)
                Spacer(modifier = Modifier.height(8.dp))
                InfoRow("Nationality", onboardingCase.customer.nationality, "Phone", onboardingCase.customer.phone)
                Spacer(modifier = Modifier.height(8.dp))
                LabeledValue("Email", onboardingCase.customer.email)
            }
        }
        item {
            SectionCard(title = "Identity details") {
                InfoRow(
                    "Document type",
                    onboardingCase.identity.documentType.name,
                    "Document number",
                    onboardingCase.identity.documentNumber,
                )
                Spacer(modifier = Modifier.height(8.dp))
                LabeledValue("Name on document", onboardingCase.identity.nameOnDocument)
                Spacer(modifier = Modifier.height(8.dp))
                InfoRow(
                    "DOB on document",
                    onboardingCase.identity.dobOnDocument,
                    "Expiry date",
                    onboardingCase.identity.expiryDate,
                )
                Spacer(modifier = Modifier.height(8.dp))
                LabeledValue("Selfie / liveness provided (profile)", yesNo(onboardingCase.identity.selfieProvided))
            }
        }
        item {
            SectionCard(title = "Address details") {
                LabeledValue("Address line 1", onboardingCase.address.line1)
                Spacer(modifier = Modifier.height(8.dp))
                InfoRow("City", onboardingCase.address.city, "Postcode", onboardingCase.address.postcode)
                Spacer(modifier = Modifier.height(8.dp))
                InfoRow(
                    "Country",
                    onboardingCase.address.country,
                    "Proof type",
                    onboardingCase.address.proofType.name,
                )
                Spacer(modifier = Modifier.height(8.dp))
                InfoRow(
                    "Proof date",
                    onboardingCase.address.proofDate ?: "Not provided",
                    "Matches identity address",
                    yesNo(onboardingCase.address.matchesIdentityAddress),
                )
            }
        }
        item {
            SectionCard(title = "Employment / company") {
                InfoRow(
                    "Status",
                    onboardingCase.employment.status.name,
                    "Employer",
                    onboardingCase.employment.employerName ?: "Not provided",
                )
                Spacer(modifier = Modifier.height(8.dp))
                InfoRow(
                    "Company number",
                    onboardingCase.employment.companyNumber ?: "Not provided",
                    "Annual income",
                    onboardingCase.employment.annualIncome?.let { String.format(Locale.US, "%,.0f", it) } ?: "Not provided",
                )
                Spacer(modifier = Modifier.height(8.dp))
                LabeledValue(
                    "Tenure (months)",
                    onboardingCase.employment.tenureMonths?.toString() ?: "Not provided",
                )
            }
        }
        item {
            SectionCard(
                title = "Supporting documents",
                subtitle = "${onboardingCase.documents.size} document record(s) supplied with the case.",
            ) {
                onboardingCase.documents.forEachIndexed { index, document ->
                    if (index > 0) Spacer(modifier = Modifier.height(10.dp))
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = document.kind.name,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.weight(1f),
                            )
                            StatusPill(
                                text = if (document.provided) "PROVIDED" else "MISSING",
                                tone = if (document.provided) PillTone.SUCCESS else PillTone.ERROR,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            StatusPill(
                                text = when {
                                    !document.provided -> "N/A"
                                    document.readable -> "READABLE"
                                    else -> "UNREADABLE"
                                },
                                tone = when {
                                    !document.provided -> PillTone.NEUTRAL
                                    document.readable -> PillTone.SUCCESS
                                    else -> PillTone.ERROR
                                },
                            )
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "${document.id}${document.expiresAt?.let { " · expires $it" } ?: ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        item {
            SectionCard(title = "Basic risk indicators") {
                InfoRow(
                    "Politically exposed person",
                    yesNo(onboardingCase.riskIndicators.pep),
                    "Sanctions hit",
                    yesNo(onboardingCase.riskIndicators.sanctionsHit),
                )
                Spacer(modifier = Modifier.height(8.dp))
                InfoRow(
                    "High-risk country",
                    yesNo(onboardingCase.riskIndicators.highRiskCountry),
                    "Adverse media",
                    yesNo(onboardingCase.riskIndicators.adverseMedia),
                )
                Spacer(modifier = Modifier.height(8.dp))
                LabeledValue(
                    "Prior onboarding rejections",
                    onboardingCase.riskIndicators.priorRejections.toString(),
                )
            }
        }
        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun InfoRow(
    label1: String,
    value1: String,
    label2: String,
    value2: String,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        LabeledValue(label = label1, value = value1, modifier = Modifier.weight(1f))
        LabeledValue(label = label2, value = value2, modifier = Modifier.weight(1f))
    }
}
