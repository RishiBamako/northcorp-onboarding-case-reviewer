package com.northcorp.casereviewer.core.model

import kotlinx.serialization.Serializable

@Serializable
data class CustomerProfile(
    val fullName: String,
    val dob: String,
    val nationality: String,
    val email: String,
    val phone: String,
)

@Serializable
data class IdentityDetails(
    val documentType: IdentityDocumentType,
    val documentNumber: String,
    val nameOnDocument: String,
    val dobOnDocument: String,
    val expiryDate: String,
    val selfieProvided: Boolean,
)

@Serializable
data class AddressDetails(
    val line1: String,
    val city: String,
    val postcode: String,
    val country: String,
    val proofType: ProofType,
    val proofDate: String? = null,
    val matchesIdentityAddress: Boolean,
)

@Serializable
data class EmploymentInfo(
    val status: EmploymentStatus,
    val employerName: String? = null,
    val companyNumber: String? = null,
    val annualIncome: Double? = null,
    val tenureMonths: Int? = null,
)

@Serializable
data class SupportingDocument(
    val id: String,
    val kind: DocumentKind,
    val provided: Boolean,
    val readable: Boolean,
    val expiresAt: String? = null,
)

@Serializable
data class RiskIndicators(
    val pep: Boolean = false,
    val sanctionsHit: Boolean = false,
    val highRiskCountry: Boolean = false,
    val adverseMedia: Boolean = false,
    val priorRejections: Int = 0,
)

/**
 * A synthetic onboarding case. `isSynthetic` must be explicit and true for every
 * case that enters the workflow; imports are rejected otherwise.
 */
@Serializable
data class OnboardingCase(
    val id: String = "",
    val isSynthetic: Boolean = true,
    val createdAt: String? = null,
    val customer: CustomerProfile,
    val identity: IdentityDetails,
    val address: AddressDetails,
    val employment: EmploymentInfo,
    val documents: List<SupportingDocument>,
    val riskIndicators: RiskIndicators,
    val source: CaseSource = CaseSource.IMPORTED,
)
