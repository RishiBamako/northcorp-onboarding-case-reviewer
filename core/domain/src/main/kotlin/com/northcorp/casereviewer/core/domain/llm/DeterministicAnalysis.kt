package com.northcorp.casereviewer.core.domain.llm

import com.northcorp.casereviewer.core.domain.policy.STALE_PROOF_DAYS
import com.northcorp.casereviewer.core.domain.policy.namesMatch
import com.northcorp.casereviewer.core.model.DocumentCompletenessInput
import com.northcorp.casereviewer.core.model.DocumentCompletenessOutput
import com.northcorp.casereviewer.core.model.DocumentKind
import com.northcorp.casereviewer.core.model.IdentityConsistencyInput
import com.northcorp.casereviewer.core.model.IdentityConsistencyOutput
import com.northcorp.casereviewer.core.model.IdentityMismatch
import com.northcorp.casereviewer.core.model.ProofType
import com.northcorp.casereviewer.core.model.RiskBand
import com.northcorp.casereviewer.core.model.RiskFactor
import com.northcorp.casereviewer.core.model.RiskIndicatorInput
import com.northcorp.casereviewer.core.model.RiskIndicatorOutput
import com.northcorp.casereviewer.core.model.EmploymentStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlin.math.max
import kotlin.math.min

internal fun todayFromIso(iso: String): LocalDate =
    Instant.parse(iso).atOffset(ZoneOffset.UTC).toLocalDate()

internal fun computeDocumentCompleteness(input: DocumentCompletenessInput): DocumentCompletenessOutput {
    val today = todayFromIso(input.now)
    val providedKinds = mutableListOf<String>()
    val missing = mutableListOf<String>()
    val unreadable = mutableListOf<String>()

    input.requiredKinds.forEach { kind ->
        val forKind = input.documents.filter { it.kind.name == kind }
        val provided = forKind.filter { it.provided }
        if (provided.isEmpty()) {
            missing += kind
            return@forEach
        }
        val readable = provided.filter { it.readable }
        if (readable.isEmpty()) {
            unreadable += kind
            return@forEach
        }
        providedKinds += kind
    }

    val expired = linkedSetOf<String>()
    if (LocalDate.parse(input.identityExpiryDate).isBefore(today)) {
        expired += DocumentKind.IDENTITY_DOCUMENT.name
    }
    input.documents.forEach { document ->
        val expiresAt = document.expiresAt
        if (document.provided && expiresAt != null && LocalDate.parse(expiresAt).isBefore(today)) {
            expired += document.kind.name
        }
    }

    val stale = mutableListOf<String>()
    val proofDate = input.proofDate
    if (input.proofType != ProofType.NONE && proofDate != null) {
        val daysOld = ChronoUnit.DAYS.between(LocalDate.parse(proofDate), today)
        if (daysOld > STALE_PROOF_DAYS) stale += DocumentKind.PROOF_OF_ADDRESS.name
    }

    var score = 100
    score -= missing.size * 25
    score -= unreadable.size * 15
    score -= expired.size * 20
    score -= stale.size * 10
    val completenessScore = max(0, min(100, score))

    return DocumentCompletenessOutput(
        requiredKinds = input.requiredKinds,
        providedKinds = providedKinds,
        missing = missing,
        unreadable = unreadable,
        expired = expired.toList(),
        stale = stale,
        completenessScore = completenessScore,
    )
}

internal fun computeIdentityConsistency(input: IdentityConsistencyInput): IdentityConsistencyOutput {
    val today = todayFromIso(input.now)
    val nameMatch = namesMatch(input.customer.fullName, input.identity.nameOnDocument)
    val dobMatch = input.customer.dob == input.identity.dobOnDocument
    val expired = LocalDate.parse(input.identity.expiryDate).isBefore(today)
    val addressConsistent = input.address.matchesIdentityAddress
    val selfieProvided = input.identity.selfieProvided

    val mismatches = mutableListOf<IdentityMismatch>()
    if (!nameMatch) {
        mismatches += IdentityMismatch(
            field = "fullName",
            profile = input.customer.fullName,
            document = input.identity.nameOnDocument,
        )
    }
    if (!dobMatch) {
        mismatches += IdentityMismatch(
            field = "dob",
            profile = input.customer.dob,
            document = input.identity.dobOnDocument,
        )
    }

    var confidence = 0.95
    confidence -= mismatches.size * 0.2
    if (expired) confidence -= 0.15
    if (!addressConsistent) confidence -= 0.1
    if (!selfieProvided) confidence -= 0.1
    confidence = max(0.2, min(0.95, confidence))

    return IdentityConsistencyOutput(
        nameMatch = nameMatch,
        dobMatch = dobMatch,
        expired = expired,
        addressConsistent = addressConsistent,
        selfieProvided = selfieProvided,
        mismatches = mismatches,
        confidence = (confidence * 100.0).toInt() / 100.0,
    )
}

internal fun computeRiskIndicators(input: RiskIndicatorInput): RiskIndicatorOutput {
    val indicators = input.riskIndicators
    val factors = mutableListOf<RiskFactor>()

    if (indicators.sanctionsHit) {
        factors += RiskFactor("SANCTIONS_HIT", 60, "Potential sanctions or watchlist match.")
    }
    if (indicators.pep) {
        factors += RiskFactor("PEP", 35, "Customer is a politically exposed person.")
    }
    if (indicators.highRiskCountry) {
        factors += RiskFactor("HIGH_RISK_COUNTRY", 25, "Jurisdiction carries a high financial-crime risk rating.")
    }
    if (indicators.adverseMedia) {
        factors += RiskFactor("ADVERSE_MEDIA", 20, "Adverse media coverage has been identified.")
    }
    if (indicators.priorRejections > 0) {
        factors += RiskFactor(
            "PRIOR_REJECTIONS",
            min(20, indicators.priorRejections * 10),
            "${indicators.priorRejections} prior onboarding rejection(s).",
        )
    }
    if (input.employment.status == EmploymentStatus.UNEMPLOYED) {
        factors += RiskFactor("UNEMPLOYED", 10, "No current employment declared.")
    }

    val rawScore = factors.sumOf { it.weight }
    val riskScore = max(0, min(100, rawScore))
    val band = when {
        riskScore >= 60 -> RiskBand.HIGH
        riskScore >= 25 -> RiskBand.MEDIUM
        else -> RiskBand.LOW
    }

    return RiskIndicatorOutput(
        riskScore = riskScore,
        band = band,
        factors = factors,
        hardStop = indicators.sanctionsHit,
    )
}
