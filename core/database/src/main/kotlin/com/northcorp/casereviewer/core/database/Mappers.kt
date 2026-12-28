package com.northcorp.casereviewer.core.database

import com.northcorp.casereviewer.core.model.ActionRecord
import com.northcorp.casereviewer.core.model.ActionStatus
import com.northcorp.casereviewer.core.model.ActionType
import com.northcorp.casereviewer.core.model.AddressDetails
import com.northcorp.casereviewer.core.model.AgentError
import com.northcorp.casereviewer.core.model.AgentMeta
import com.northcorp.casereviewer.core.model.AgentRole
import com.northcorp.casereviewer.core.model.AgentStatus
import com.northcorp.casereviewer.core.model.AppJson
import com.northcorp.casereviewer.core.model.AuditEvent
import com.northcorp.casereviewer.core.model.AuditEventType
import com.northcorp.casereviewer.core.model.AutonomyMode
import com.northcorp.casereviewer.core.model.CaseSource
import com.northcorp.casereviewer.core.model.CommittedBy
import com.northcorp.casereviewer.core.model.CustomerProfile
import com.northcorp.casereviewer.core.model.EmploymentInfo
import com.northcorp.casereviewer.core.model.EmploymentStatus
import com.northcorp.casereviewer.core.model.HumanDecisionRecord
import com.northcorp.casereviewer.core.model.IdentityDetails
import com.northcorp.casereviewer.core.model.IdentityDocumentType
import com.northcorp.casereviewer.core.model.OnboardingCase
import com.northcorp.casereviewer.core.model.ProofType
import com.northcorp.casereviewer.core.model.Recommendation
import com.northcorp.casereviewer.core.model.RecommendationOutput
import com.northcorp.casereviewer.core.model.ReviewRun
import com.northcorp.casereviewer.core.model.RiskIndicators
import com.northcorp.casereviewer.core.model.RunStatus
import com.northcorp.casereviewer.core.model.StoredAgentResult
import com.northcorp.casereviewer.core.model.SupportingDocument
import com.northcorp.casereviewer.core.model.Verdict
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

private inline fun <reified E : Enum<E>> enumOf(name: String, fallback: E): E =
    runCatching { enumValueOf<E>(name) }.getOrDefault(fallback)

private inline fun <reified E : Enum<E>> enumOrNull(name: String?): E? =
    name?.let { runCatching { enumValueOf<E>(it) }.getOrNull() }

private fun decodeStringList(json: String): List<String> =
    try {
        AppJson.decodeFromString(ListSerializer(String.serializer()), json)
    } catch (_: SerializationException) {
        emptyList()
    }

private fun encodeStringList(values: List<String>): String =
    AppJson.encodeToString(ListSerializer(String.serializer()), values)

fun CaseEntity.toDomain(): OnboardingCase = OnboardingCase(
    id = id,
    isSynthetic = isSynthetic,
    createdAt = createdAt,
    customer = CustomerProfile(
        fullName = customerFullName,
        dob = customerDob,
        nationality = customerNationality,
        email = customerEmail,
        phone = customerPhone,
    ),
    identity = IdentityDetails(
        documentType = enumOf(identityDocumentType, IdentityDocumentType.PASSPORT),
        documentNumber = identityDocumentNumber,
        nameOnDocument = identityNameOnDocument,
        dobOnDocument = identityDobOnDocument,
        expiryDate = identityExpiryDate,
        selfieProvided = identitySelfieProvided,
    ),
    address = AddressDetails(
        line1 = addressLine1,
        city = addressCity,
        postcode = addressPostcode,
        country = addressCountry,
        proofType = enumOf(addressProofType, ProofType.NONE),
        proofDate = addressProofDate,
        matchesIdentityAddress = addressMatchesIdentityAddress,
    ),
    employment = EmploymentInfo(
        status = enumOf(employmentStatus, EmploymentStatus.UNEMPLOYED),
        employerName = employmentEmployerName,
        companyNumber = employmentCompanyNumber,
        annualIncome = employmentAnnualIncome,
        tenureMonths = employmentTenureMonths,
    ),
    documents = try {
        AppJson.decodeFromString(ListSerializer(SupportingDocument.serializer()), documentsJson)
    } catch (_: SerializationException) {
        emptyList()
    },
    riskIndicators = RiskIndicators(
        pep = riskPep,
        sanctionsHit = riskSanctionsHit,
        highRiskCountry = riskHighRiskCountry,
        adverseMedia = riskAdverseMedia,
        priorRejections = riskPriorRejections,
    ),
    source = enumOf(source, CaseSource.IMPORTED),
)

fun OnboardingCase.toEntity(): CaseEntity = CaseEntity(
    id = id,
    isSynthetic = isSynthetic,
    createdAt = createdAt,
    source = source.name,
    customerFullName = customer.fullName,
    customerDob = customer.dob,
    customerNationality = customer.nationality,
    customerEmail = customer.email,
    customerPhone = customer.phone,
    identityDocumentType = identity.documentType.name,
    identityDocumentNumber = identity.documentNumber,
    identityNameOnDocument = identity.nameOnDocument,
    identityDobOnDocument = identity.dobOnDocument,
    identityExpiryDate = identity.expiryDate,
    identitySelfieProvided = identity.selfieProvided,
    addressLine1 = address.line1,
    addressCity = address.city,
    addressPostcode = address.postcode,
    addressCountry = address.country,
    addressProofType = address.proofType.name,
    addressProofDate = address.proofDate,
    addressMatchesIdentityAddress = address.matchesIdentityAddress,
    employmentStatus = employment.status.name,
    employmentEmployerName = employment.employerName,
    employmentCompanyNumber = employment.companyNumber,
    employmentAnnualIncome = employment.annualIncome,
    employmentTenureMonths = employment.tenureMonths,
    documentsJson = AppJson.encodeToString(ListSerializer(SupportingDocument.serializer()), documents),
    riskPep = riskIndicators.pep,
    riskSanctionsHit = riskIndicators.sanctionsHit,
    riskHighRiskCountry = riskIndicators.highRiskCountry,
    riskAdverseMedia = riskIndicators.adverseMedia,
    riskPriorRejections = riskIndicators.priorRejections,
)

fun ReviewRunEntity.toDomain(): ReviewRun = ReviewRun(
    id = id,
    caseId = caseId,
    autonomyMode = enumOf(autonomyMode, AutonomyMode.HUMAN_APPROVAL),
    status = enumOf(status, RunStatus.RUNNING),
    recommendation = recommendationJson?.let {
        runCatching { AppJson.decodeFromString(RecommendationOutput.serializer(), it) }.getOrNull()
    },
    failureReason = failureReason,
    createdAt = createdAt,
    finishedAt = finishedAt,
)

fun ReviewRun.toEntity(): ReviewRunEntity = ReviewRunEntity(
    id = id,
    caseId = caseId,
    autonomyMode = autonomyMode.name,
    status = status.name,
    recommendationDecision = recommendation?.recommendation?.name,
    recommendationJson = recommendation?.let { AppJson.encodeToString(RecommendationOutput.serializer(), it) },
    confidence = recommendation?.confidence,
    failureReason = failureReason,
    createdAt = createdAt,
    finishedAt = finishedAt,
)

fun AgentResultEntity.toDomain(): StoredAgentResult = StoredAgentResult(
    agent = enumOf(agent, AgentRole.DOCUMENT_COMPLETENESS),
    status = enumOf(status, AgentStatus.FAILED),
    verdict = enumOrNull<Verdict>(verdict),
    confidence = confidence,
    outputJson = outputJson,
    reasons = decodeStringList(reasonsJson),
    evidence = decodeStringList(evidenceJson),
    error = errorJson?.let {
        runCatching { AppJson.decodeFromString(AgentError.serializer(), it) }.getOrNull()
    },
    meta = runCatching { AppJson.decodeFromString(AgentMeta.serializer(), metaJson) }
        .getOrElse { AgentMeta(startedAt = "", finishedAt = "", durationMs = 0, attempt = 0) },
)

fun StoredAgentResult.toEntity(runId: String, createdAt: String): AgentResultEntity = AgentResultEntity(
    runId = runId,
    agent = agent.name,
    status = status.name,
    verdict = verdict?.name,
    confidence = confidence,
    outputJson = outputJson,
    reasonsJson = encodeStringList(reasons),
    evidenceJson = encodeStringList(evidence),
    errorJson = error?.let { AppJson.encodeToString(AgentError.serializer(), it) },
    metaJson = AppJson.encodeToString(AgentMeta.serializer(), meta),
    createdAt = createdAt,
)

fun AuditEventEntity.toDomain(): AuditEvent = AuditEvent(
    id = id,
    runId = runId,
    type = type,
    payloadJson = payloadJson,
    at = at,
)

fun HumanDecisionEntity.toDomain(): HumanDecisionRecord = HumanDecisionRecord(
    id = id,
    runId = runId,
    actor = actor,
    decision = enumOf(decision, Recommendation.REFER),
    reason = reason,
    createdAt = createdAt,
)

fun HumanDecisionRecord.toEntity(): HumanDecisionEntity = HumanDecisionEntity(
    id = id,
    runId = runId,
    actor = actor,
    decision = decision.name,
    reason = reason,
    createdAt = createdAt,
)

fun ActionEntity.toDomain(): ActionRecord = ActionRecord(
    id = id,
    runId = runId,
    proposedType = enumOf(proposedType, ActionType.ESCALATE_CASE),
    committedType = enumOrNull<ActionType>(committedType),
    status = enumOf(status, ActionStatus.PROPOSED),
    committedBy = enumOrNull<CommittedBy>(committedBy),
    idempotencyKey = idempotencyKey,
    createdAt = createdAt,
    committedAt = committedAt,
)

fun ActionRecord.toEntity(): ActionEntity = ActionEntity(
    id = id,
    runId = runId,
    proposedType = proposedType.name,
    committedType = committedType?.name,
    status = status.name,
    committedBy = committedBy?.name,
    idempotencyKey = idempotencyKey,
    createdAt = createdAt,
    committedAt = committedAt,
)

fun deriveExceptionReasons(events: List<AuditEvent>): List<String> {
    val event = events.lastOrNull { it.type == AuditEventType.EXCEPTION_ESCALATED } ?: return emptyList()
    val payload = event.payloadJson
        ?.let { runCatching { AppJson.parseToJsonElement(it) }.getOrNull() as? JsonObject }
        ?: return emptyList()
    val reasons = payload["reasons"] as? JsonArray ?: return emptyList()
    return reasons.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
}
