package com.northcorp.casereviewer.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class AgentRole {
    @SerialName("DOCUMENT_COMPLETENESS")
    DOCUMENT_COMPLETENESS,

    @SerialName("IDENTITY_CONSISTENCY")
    IDENTITY_CONSISTENCY,

    @SerialName("RISK_INDICATOR")
    RISK_INDICATOR,

    @SerialName("RECOMMENDATION")
    RECOMMENDATION,
}

@Serializable
enum class Verdict { PASS, WARN, FAIL }

@Serializable
enum class AgentStatus { OK, DEGRADED, FAILED }

@Serializable
enum class AutonomyMode {
    @SerialName("human_approval")
    HUMAN_APPROVAL,

    @SerialName("exception_only")
    EXCEPTION_ONLY,
}

@Serializable
enum class Recommendation { APPROVE, REJECT, REFER }

@Serializable
enum class RunStatus {
    RUNNING,
    AWAITING_HUMAN_DECISION,
    ESCALATED_AWAITING_HUMAN,
    AUTO_RESOLVED,
    HUMAN_RESOLVED,
    FAILED,
}

@Serializable
enum class ActionType { APPROVE_CASE, REJECT_CASE, ESCALATE_CASE }

@Serializable
enum class ActionStatus { PROPOSED, COMMITTED, BLOCKED }

@Serializable
enum class CommittedBy { HUMAN, AUTO_POLICY }

@Serializable
enum class DocumentKind {
    IDENTITY_DOCUMENT,
    PROOF_OF_ADDRESS,
    SELFIE,
    BANK_STATEMENT,
    EMPLOYMENT_LETTER,
}

@Serializable
enum class IdentityDocumentType { PASSPORT, NATIONAL_ID, DRIVER_LICENCE }

@Serializable
enum class ProofType { UTILITY_BILL, BANK_STATEMENT, NONE }

@Serializable
enum class EmploymentStatus { EMPLOYED, SELF_EMPLOYED, UNEMPLOYED, STUDENT }

@Serializable
enum class RiskBand { LOW, MEDIUM, HIGH }

@Serializable
enum class CaseSource { SAMPLE, IMPORTED, MANUAL }

@Serializable
enum class LlmProviderMode { MOCK, REMOTE }
