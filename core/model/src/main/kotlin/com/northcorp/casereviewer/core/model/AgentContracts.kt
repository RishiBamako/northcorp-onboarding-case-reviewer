package com.northcorp.casereviewer.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ---------------------------------------------------------------------------
// Document Completeness Agent contract
// ---------------------------------------------------------------------------

@Serializable
data class DocumentCompletenessInput(
    val requiredKinds: List<String>,
    val documents: List<SupportingDocument>,
    val identityExpiryDate: String,
    val proofType: ProofType,
    val proofDate: String? = null,
    val now: String,
)

@Serializable
data class DocumentCompletenessOutput(
    val requiredKinds: List<String>,
    val providedKinds: List<String>,
    val missing: List<String>,
    val unreadable: List<String>,
    val expired: List<String>,
    val stale: List<String>,
    val completenessScore: Int,
)

// ---------------------------------------------------------------------------
// Identity Consistency Agent contract
// ---------------------------------------------------------------------------

@Serializable
data class CustomerIdentityInput(
    val fullName: String,
    val dob: String,
)

@Serializable
data class IdentityDocumentInput(
    val documentType: IdentityDocumentType,
    val documentNumber: String,
    val nameOnDocument: String,
    val dobOnDocument: String,
    val expiryDate: String,
    val selfieProvided: Boolean,
)

@Serializable
data class AddressConsistencyInput(
    val matchesIdentityAddress: Boolean,
)

@Serializable
data class IdentityConsistencyInput(
    val customer: CustomerIdentityInput,
    val identity: IdentityDocumentInput,
    val address: AddressConsistencyInput,
    val now: String,
)

@Serializable
data class IdentityMismatch(
    val field: String,
    val profile: String,
    val document: String,
)

@Serializable
data class IdentityConsistencyOutput(
    val nameMatch: Boolean,
    val dobMatch: Boolean,
    val expired: Boolean,
    val addressConsistent: Boolean,
    val selfieProvided: Boolean,
    val mismatches: List<IdentityMismatch>,
    val confidence: Double,
)

// ---------------------------------------------------------------------------
// Risk Indicator Agent contract
// ---------------------------------------------------------------------------

@Serializable
data class EmploymentRiskInput(
    val status: EmploymentStatus,
    val annualIncome: Double? = null,
    val tenureMonths: Int? = null,
)

@Serializable
data class RiskIndicatorInput(
    val riskIndicators: RiskIndicators,
    val employment: EmploymentRiskInput,
)

@Serializable
data class RiskFactor(
    val code: String,
    val weight: Int,
    val note: String,
)

@Serializable
data class RiskIndicatorOutput(
    val riskScore: Int,
    val band: RiskBand,
    val factors: List<RiskFactor>,
    val hardStop: Boolean,
)

// ---------------------------------------------------------------------------
// Generic agent result + Recommendation Agent contract
// ---------------------------------------------------------------------------

@Serializable
data class AgentError(
    val code: String,
    val message: String,
    val retryable: Boolean,
)

@Serializable
data class AgentMeta(
    val startedAt: String,
    val finishedAt: String,
    val durationMs: Long,
    val attempt: Int,
    val provider: String? = null,
)

@Serializable
data class AgentResult<O>(
    val agent: AgentRole,
    val status: AgentStatus,
    val verdict: Verdict? = null,
    val confidence: Double,
    val output: O? = null,
    val reasons: List<String>,
    val evidence: List<String>,
    val error: AgentError? = null,
    val meta: AgentMeta,
)

@Serializable
data class RecommendationBasis(
    val agent: AgentRole,
    val contribution: String,
)

@Serializable
data class RecommendationOutput(
    val recommendation: Recommendation,
    val rationale: List<String>,
    val basis: List<RecommendationBasis>,
    val confidence: Double,
    val requiresHumanAction: Boolean,
    val policyNotes: List<String>,
)

@Serializable
data class RecommendationAgentInput(
    @SerialName("documentCompleteness")
    val documentCompleteness: AgentResult<DocumentCompletenessOutput>,
    @SerialName("identityConsistency")
    val identityConsistency: AgentResult<IdentityConsistencyOutput>,
    @SerialName("riskIndicator")
    val riskIndicator: AgentResult<RiskIndicatorOutput>,
)
