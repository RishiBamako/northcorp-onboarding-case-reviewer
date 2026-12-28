package com.northcorp.casereviewer.feature.cases

import com.northcorp.casereviewer.core.model.AddressDetails
import com.northcorp.casereviewer.core.model.CaseSource
import com.northcorp.casereviewer.core.model.CustomerProfile
import com.northcorp.casereviewer.core.model.DocumentKind
import com.northcorp.casereviewer.core.model.EmploymentInfo
import com.northcorp.casereviewer.core.model.EmploymentStatus
import com.northcorp.casereviewer.core.model.IdentityDetails
import com.northcorp.casereviewer.core.model.IdentityDocumentType
import com.northcorp.casereviewer.core.model.OnboardingCase
import com.northcorp.casereviewer.core.model.ProofType
import com.northcorp.casereviewer.core.model.RiskIndicators
import com.northcorp.casereviewer.core.model.SupportingDocument

/**
 * UI form model for creating a synthetic onboarding case. Defaults are fictional so
 * the reviewer can create a valid case quickly during a demo, while every field stays
 * editable/validated by the domain [CaseValidator].
 */
data class CreateCaseForm(
    // Customer profile
    val fullName: String = "Jordan Example",
    val dob: String = "1992-03-15",
    val nationality: String = "British",
    val email: String = "jordan.example@example.test",
    val phone: String = "+44 7700 900200",
    // Identity details
    val documentType: IdentityDocumentType = IdentityDocumentType.PASSPORT,
    val documentNumber: String = "SYN-P-0099001",
    val nameOnDocument: String = "Jordan Example",
    val dobOnDocument: String = "1992-03-15",
    val expiryDate: String = "2032-01-01",
    val selfieProvided: Boolean = true,
    // Address details
    val addressLine1: String = "10 Example Road",
    val city: String = "London",
    val postcode: String = "EX1 2AB",
    val country: String = "United Kingdom",
    val proofType: ProofType = ProofType.UTILITY_BILL,
    val proofDate: String = "2026-11-20",
    val matchesIdentityAddress: Boolean = true,
    // Employment / company
    val employmentStatus: EmploymentStatus = EmploymentStatus.EMPLOYED,
    val employerName: String = "Example Works Ltd",
    val companyNumber: String = "00000099",
    val annualIncome: String = "55000",
    val tenureMonths: String = "24",
    // Supporting documents
    val identityDocProvided: Boolean = true,
    val identityDocReadable: Boolean = true,
    val proofDocProvided: Boolean = true,
    val proofDocReadable: Boolean = true,
    val selfieDocProvided: Boolean = true,
    val selfieDocReadable: Boolean = true,
    // Basic risk indicators
    val pep: Boolean = false,
    val sanctionsHit: Boolean = false,
    val highRiskCountry: Boolean = false,
    val adverseMedia: Boolean = false,
    val priorRejections: String = "0",
)

fun CreateCaseForm.toOnboardingCase(
    annualIncome: Double?,
    tenureMonths: Int?,
    priorRejections: Int,
): OnboardingCase = OnboardingCase(
    isSynthetic = true,
    customer = CustomerProfile(
        fullName = fullName.trim(),
        dob = dob.trim(),
        nationality = nationality.trim(),
        email = email.trim(),
        phone = phone.trim(),
    ),
    identity = IdentityDetails(
        documentType = documentType,
        documentNumber = documentNumber.trim(),
        nameOnDocument = nameOnDocument.trim(),
        dobOnDocument = dobOnDocument.trim(),
        expiryDate = expiryDate.trim(),
        selfieProvided = selfieProvided,
    ),
    address = AddressDetails(
        line1 = addressLine1.trim(),
        city = city.trim(),
        postcode = postcode.trim(),
        country = country.trim(),
        proofType = proofType,
        proofDate = proofDate.trim().takeIf { it.isNotEmpty() },
        matchesIdentityAddress = matchesIdentityAddress,
    ),
    employment = EmploymentInfo(
        status = employmentStatus,
        employerName = employerName.trim().takeIf { it.isNotEmpty() },
        companyNumber = companyNumber.trim().takeIf { it.isNotEmpty() },
        annualIncome = annualIncome,
        tenureMonths = tenureMonths,
    ),
    documents = listOf(
        SupportingDocument(
            id = "doc-identity",
            kind = DocumentKind.IDENTITY_DOCUMENT,
            provided = identityDocProvided,
            readable = identityDocProvided && identityDocReadable,
            expiresAt = expiryDate.trim().takeIf { it.isNotEmpty() },
        ),
        SupportingDocument(
            id = "doc-address",
            kind = DocumentKind.PROOF_OF_ADDRESS,
            provided = proofDocProvided,
            readable = proofDocProvided && proofDocReadable,
        ),
        SupportingDocument(
            id = "doc-selfie",
            kind = DocumentKind.SELFIE,
            provided = selfieDocProvided,
            readable = selfieDocProvided && selfieDocReadable,
        ),
    ),
    riskIndicators = RiskIndicators(
        pep = pep,
        sanctionsHit = sanctionsHit,
        highRiskCountry = highRiskCountry,
        adverseMedia = adverseMedia,
        priorRejections = priorRejections,
    ),
    source = CaseSource.MANUAL,
)
