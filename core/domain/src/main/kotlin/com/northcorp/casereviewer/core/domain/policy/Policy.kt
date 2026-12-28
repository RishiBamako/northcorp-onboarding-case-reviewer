package com.northcorp.casereviewer.core.domain.policy

import com.northcorp.casereviewer.core.model.ActionType
import com.northcorp.casereviewer.core.model.AgentResult
import com.northcorp.casereviewer.core.model.AgentRole
import com.northcorp.casereviewer.core.model.AgentStatus
import com.northcorp.casereviewer.core.model.DocumentCompletenessOutput
import com.northcorp.casereviewer.core.model.DocumentKind
import com.northcorp.casereviewer.core.model.IdentityConsistencyOutput
import com.northcorp.casereviewer.core.model.Recommendation
import com.northcorp.casereviewer.core.model.RecommendationAgentInput
import com.northcorp.casereviewer.core.model.RecommendationBasis
import com.northcorp.casereviewer.core.model.RecommendationOutput
import com.northcorp.casereviewer.core.model.RiskIndicatorOutput
import com.northcorp.casereviewer.core.model.Verdict
import kotlin.math.min
import kotlin.math.roundToInt

val REQUIRED_DOCUMENT_KINDS: List<String> = listOf(
    DocumentKind.IDENTITY_DOCUMENT.name,
    DocumentKind.PROOF_OF_ADDRESS.name,
    DocumentKind.SELFIE.name,
)

const val STALE_PROOF_DAYS = 90L
const val MIN_APPROVE_CONFIDENCE = 0.8

data class VerdictDecision(
    val verdict: Verdict,
    val reasons: List<String>,
)

fun round2(value: Double): Double = (value * 100.0).roundToInt() / 100.0

fun determineDocumentVerdict(output: DocumentCompletenessOutput): VerdictDecision {
    val reasons = mutableListOf<String>()
    if (output.missing.isNotEmpty()) {
        reasons += "Missing required documents: ${output.missing.joinToString(", ")}."
    }
    if (output.unreadable.isNotEmpty()) {
        reasons += "Unreadable documents: ${output.unreadable.joinToString(", ")}."
    }
    if (output.expired.isNotEmpty()) {
        reasons += "Expired documents: ${output.expired.joinToString(", ")}."
    }
    if (output.stale.isNotEmpty()) {
        reasons += "Stale proof of address: ${output.stale.joinToString(", ")}."
    }
    return when {
        output.missing.isNotEmpty() || output.unreadable.isNotEmpty() || output.expired.isNotEmpty() ->
            VerdictDecision(Verdict.FAIL, reasons)
        output.stale.isNotEmpty() -> VerdictDecision(Verdict.WARN, reasons)
        else -> VerdictDecision(Verdict.PASS, reasons + "All required documents are present, readable and in date.")
    }
}

fun determineIdentityVerdict(output: IdentityConsistencyOutput): VerdictDecision {
    val reasons = mutableListOf<String>()
    if (!output.nameMatch) reasons += "Name on identity document does not match the customer profile."
    if (!output.dobMatch) reasons += "Date of birth on identity document does not match the customer profile."
    if (output.expired) reasons += "Identity document is expired."
    if (!output.addressConsistent) reasons += "Declared address is not consistent with identity records."
    if (!output.selfieProvided) reasons += "Selfie / liveness evidence has not been provided."
    output.mismatches.forEach { mismatch ->
        reasons += "Mismatch on ${mismatch.field}: profile \"${mismatch.profile}\" vs document \"${mismatch.document}\"."
    }
    return when {
        !output.nameMatch || !output.dobMatch || output.expired -> VerdictDecision(Verdict.FAIL, reasons)
        !output.addressConsistent || !output.selfieProvided -> VerdictDecision(Verdict.WARN, reasons)
        else -> VerdictDecision(Verdict.PASS, reasons + "Identity details are internally consistent and in date.")
    }
}

fun determineRiskVerdict(output: RiskIndicatorOutput): VerdictDecision {
    val factorReasons = output.factors.map { "${it.code} (+${it.weight}): ${it.note}" }
    return when {
        output.hardStop -> VerdictDecision(
            Verdict.FAIL,
            listOf("Hard-stop risk indicator present; risk score ${output.riskScore} (${output.band}).") + factorReasons,
        )
        output.band.name == "HIGH" -> VerdictDecision(
            Verdict.FAIL,
            listOf("High risk band; risk score ${output.riskScore}.") + factorReasons,
        )
        output.band.name == "MEDIUM" -> VerdictDecision(
            Verdict.WARN,
            listOf("Medium risk band; risk score ${output.riskScore}.") + factorReasons,
        )
        else -> VerdictDecision(
            Verdict.PASS,
            listOf("Low risk; risk score ${output.riskScore}.") + factorReasons,
        )
    }
}

private fun describeResult(result: AgentResult<*>, verdict: Verdict?): String {
    if (result.status != AgentStatus.OK || result.output == null) {
        return "No reliable output (status ${result.status}${result.error?.let { ": ${it.code}" } ?: ""})."
    }
    val firstReason = result.reasons.firstOrNull() ?: "No detail provided."
    return "Verdict ${verdict?.name ?: "N/A"}: $firstReason"
}

fun deriveRecommendation(input: RecommendationAgentInput): RecommendationOutput {
    val doc = input.documentCompleteness
    val identity = input.identityConsistency
    val risk = input.riskIndicator
    val results = listOf<AgentResult<*>>(doc, identity, risk)
    val unavailable = results.filter { it.status != AgentStatus.OK || it.output == null }
    val riskOutput = risk.output.takeIf { risk.status == AgentStatus.OK }

    val basis = listOf(
        RecommendationBasis(AgentRole.DOCUMENT_COMPLETENESS, describeResult(doc, doc.verdict)),
        RecommendationBasis(AgentRole.IDENTITY_CONSISTENCY, describeResult(identity, identity.verdict)),
        RecommendationBasis(AgentRole.RISK_INDICATOR, describeResult(risk, risk.verdict)),
    )

    val rationale = mutableListOf<String>()
    val policyNotes = mutableListOf<String>()
    val recommendation: Recommendation

    if (riskOutput?.hardStop == true) {
        recommendation = Recommendation.REJECT
        rationale += "A hard-stop risk indicator is present (sanctions match)."
        policyNotes += "RULE_HARD_STOP"
    } else if (unavailable.isNotEmpty()) {
        recommendation = Recommendation.REFER
        rationale += "Insufficient reliable agent output from: ${unavailable.joinToString(", ") { it.agent.name }}. Manual review is required."
        policyNotes += "RULE_DEGRADED_INPUT"
    } else {
        val failed = results.filter { it.verdict == Verdict.FAIL }
        val warned = results.filter { it.verdict == Verdict.WARN }
        when {
            failed.isNotEmpty() -> {
                recommendation = Recommendation.REFER
                rationale += "Referral required because checks failed: ${failed.joinToString(", ") { it.agent.name }}."
                policyNotes += "RULE_UPSTREAM_FAIL"
            }
            warned.isNotEmpty() -> {
                recommendation = Recommendation.REFER
                rationale += "Referral required because of warnings: ${warned.joinToString(", ") { it.agent.name }}."
                policyNotes += "RULE_UPSTREAM_WARN"
            }
            else -> {
                recommendation = Recommendation.APPROVE
                rationale += "All upstream checks passed and the risk band is low."
                policyNotes += "RULE_ALL_PASS"
            }
        }
    }

    results.forEach { result ->
        result.reasons.forEach { reason -> rationale += "${result.agent.name}: $reason" }
    }

    val confidences = results.filter { it.status == AgentStatus.OK && it.output != null }.map { it.confidence }
    val average = if (confidences.isNotEmpty()) confidences.sum() / confidences.size else 0.0
    val confidence = round2(if (unavailable.isNotEmpty()) average * 0.5 else average)
    val requiresHumanAction = recommendation != Recommendation.APPROVE ||
        unavailable.isNotEmpty() ||
        confidence < MIN_APPROVE_CONFIDENCE

    return RecommendationOutput(
        recommendation = recommendation,
        rationale = rationale,
        basis = basis,
        confidence = confidence,
        requiresHumanAction = requiresHumanAction,
        policyNotes = policyNotes,
    )
}

fun guardRecommendation(draft: RecommendationOutput, input: RecommendationAgentInput): RecommendationOutput {
    val policy = deriveRecommendation(input)
    val adjusted = draft.recommendation != policy.recommendation
    val policyNotes = policy.policyNotes.toMutableList()
    if (adjusted) {
        policyNotes += "POLICY_GUARD: adjusted recommendation from ${draft.recommendation} to ${policy.recommendation}."
    }
    val confidence = if (adjusted) policy.confidence else round2(min(draft.confidence, policy.confidence))
    return RecommendationOutput(
        recommendation = policy.recommendation,
        rationale = policy.rationale,
        basis = policy.basis,
        confidence = confidence,
        requiresHumanAction = policy.requiresHumanAction || draft.requiresHumanAction,
        policyNotes = (policyNotes + draft.policyNotes).distinct(),
    )
}

fun buildFallbackRecommendation(input: RecommendationAgentInput, errorMessage: String): RecommendationOutput {
    val policy = deriveRecommendation(input)
    val degraded = listOf<AgentResult<*>>(
        input.documentCompleteness,
        input.identityConsistency,
        input.riskIndicator,
    ).filter { it.status != AgentStatus.OK }.map { it.agent.name }

    val hardStop = input.riskIndicator.status == AgentStatus.OK && input.riskIndicator.output?.hardStop == true
    return if (hardStop) {
        policy.copy(
            recommendation = Recommendation.REJECT,
            rationale = listOf("Recommendation agent failed; rejecting on the independently verified hard-stop risk indicator.") + policy.rationale,
            policyNotes = (policy.policyNotes + "SAFE_FALLBACK").distinct(),
            requiresHumanAction = true,
        )
    } else {
        policy.copy(
            recommendation = Recommendation.REFER,
            rationale = listOf("Recommendation agent failed ($errorMessage); safe default is manual review.") +
                (if (degraded.isNotEmpty()) listOf("Unavailable upstream agents: ${degraded.joinToString(", ")}.") else emptyList()) +
                policy.rationale,
            confidence = 0.0,
            policyNotes = (policy.policyNotes + "SAFE_FALLBACK").distinct(),
            requiresHumanAction = true,
        )
    }
}

fun verdictForRecommendation(recommendation: Recommendation): Verdict = when (recommendation) {
    Recommendation.APPROVE -> Verdict.PASS
    Recommendation.REJECT -> Verdict.FAIL
    Recommendation.REFER -> Verdict.WARN
}

fun recommendationToActionType(recommendation: Recommendation): ActionType = when (recommendation) {
    Recommendation.APPROVE -> ActionType.APPROVE_CASE
    Recommendation.REJECT -> ActionType.REJECT_CASE
    Recommendation.REFER -> ActionType.ESCALATE_CASE
}

fun normalizeName(value: String): String =
    value.lowercase()
        .replace(Regex("[^a-z0-9\\s]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

fun namesMatch(left: String, right: String): Boolean {
    val a = normalizeName(left)
    val b = normalizeName(right)
    if (a == b) return true
    val tokensA = a.split(" ").sorted().joinToString(" ")
    val tokensB = b.split(" ").sorted().joinToString(" ")
    return tokensA == tokensB
}
