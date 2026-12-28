package com.northcorp.casereviewer.core.database

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "cases")
data class CaseEntity(
    @PrimaryKey val id: String,
    val isSynthetic: Boolean,
    val createdAt: String?,
    val source: String,
    // Customer profile
    val customerFullName: String,
    val customerDob: String,
    val customerNationality: String,
    val customerEmail: String,
    val customerPhone: String,
    // Identity details
    val identityDocumentType: String,
    val identityDocumentNumber: String,
    val identityNameOnDocument: String,
    val identityDobOnDocument: String,
    val identityExpiryDate: String,
    val identitySelfieProvided: Boolean,
    // Address details
    val addressLine1: String,
    val addressCity: String,
    val addressPostcode: String,
    val addressCountry: String,
    val addressProofType: String,
    val addressProofDate: String?,
    val addressMatchesIdentityAddress: Boolean,
    // Employment / company information
    val employmentStatus: String,
    val employmentEmployerName: String?,
    val employmentCompanyNumber: String?,
    val employmentAnnualIncome: Double?,
    val employmentTenureMonths: Int?,
    // Supporting documents (variable-length list stored as JSON)
    val documentsJson: String,
    // Basic risk indicators
    val riskPep: Boolean,
    val riskSanctionsHit: Boolean,
    val riskHighRiskCountry: Boolean,
    val riskAdverseMedia: Boolean,
    val riskPriorRejections: Int,
)

@Entity(
    tableName = "review_runs",
    foreignKeys = [
        ForeignKey(
            entity = CaseEntity::class,
            parentColumns = ["id"],
            childColumns = ["caseId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("caseId"),
        Index("status"),
        Index("createdAt"),
    ],
)
data class ReviewRunEntity(
    @PrimaryKey val id: String,
    val caseId: String,
    val autonomyMode: String,
    val status: String,
    val recommendationDecision: String?,
    val recommendationJson: String?,
    val confidence: Double?,
    val failureReason: String?,
    val createdAt: String,
    val finishedAt: String?,
)

@Entity(
    tableName = "agent_results",
    foreignKeys = [
        ForeignKey(
            entity = ReviewRunEntity::class,
            parentColumns = ["id"],
            childColumns = ["runId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("runId"),
        Index(value = ["runId", "agent"], unique = true),
    ],
)
data class AgentResultEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val runId: String,
    val agent: String,
    val status: String,
    val verdict: String?,
    val confidence: Double,
    val outputJson: String?,
    val reasonsJson: String,
    val evidenceJson: String,
    val errorJson: String?,
    val metaJson: String,
    val createdAt: String,
)

@Entity(
    tableName = "audit_events",
    foreignKeys = [
        ForeignKey(
            entity = ReviewRunEntity::class,
            parentColumns = ["id"],
            childColumns = ["runId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("runId"),
        Index("at"),
    ],
)
data class AuditEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val runId: String,
    val type: String,
    val payloadJson: String?,
    val at: String,
)

@Entity(
    tableName = "human_decisions",
    foreignKeys = [
        ForeignKey(
            entity = ReviewRunEntity::class,
            parentColumns = ["id"],
            childColumns = ["runId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("runId")],
)
data class HumanDecisionEntity(
    @PrimaryKey val id: String,
    val runId: String,
    val actor: String,
    val decision: String,
    val reason: String?,
    val createdAt: String,
)

@Entity(
    tableName = "actions",
    foreignKeys = [
        ForeignKey(
            entity = ReviewRunEntity::class,
            parentColumns = ["id"],
            childColumns = ["runId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["runId"], unique = true),
        Index(value = ["idempotencyKey"], unique = true),
    ],
)
data class ActionEntity(
    @PrimaryKey val id: String,
    val runId: String,
    val proposedType: String,
    val committedType: String?,
    val status: String,
    val committedBy: String?,
    val idempotencyKey: String?,
    val createdAt: String,
    val committedAt: String?,
)

data class RunSummaryRow(
    @Embedded val run: ReviewRunEntity,
    val caseName: String,
)
