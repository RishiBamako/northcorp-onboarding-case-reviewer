package com.northcorp.casereviewer.core.domain.gateway

import com.northcorp.casereviewer.core.domain.error.ActionGatewayException
import com.northcorp.casereviewer.core.domain.policy.recommendationToActionType
import com.northcorp.casereviewer.core.domain.repository.ReviewRepository
import com.northcorp.casereviewer.core.domain.util.putBoolean
import com.northcorp.casereviewer.core.domain.util.putNullable
import com.northcorp.casereviewer.core.model.ActionRecord
import com.northcorp.casereviewer.core.model.ActionStatus
import com.northcorp.casereviewer.core.model.ActionType
import com.northcorp.casereviewer.core.model.AuditEventType
import com.northcorp.casereviewer.core.model.AutonomyMode
import com.northcorp.casereviewer.core.model.CommittedBy
import com.northcorp.casereviewer.core.model.Recommendation
import com.northcorp.casereviewer.core.model.RunStatus
import java.time.Clock
import java.util.UUID
import javax.inject.Inject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

sealed interface CommitAuthority {
    data class Human(
        val actor: String,
        val decision: Recommendation,
        val reason: String?,
    ) : CommitAuthority

    data object AutoPolicy : CommitAuthority
}

/**
 * The single gate through which executable actions are committed. Agents and the
 * orchestrator may only *propose* actions; this gateway enforces run state, autonomy
 * mode, authority and idempotency, and audits every block/commit.
 */
class ActionGateway @Inject constructor(
    private val reviewRepository: ReviewRepository,
    private val clock: Clock,
) {
    suspend fun proposeAction(runId: String, proposedType: ActionType): ActionRecord {
        reviewRepository.getActionByRun(runId)?.let { return it }
        val action = ActionRecord(
            id = "act-${UUID.randomUUID()}",
            runId = runId,
            proposedType = proposedType,
            committedType = null,
            status = ActionStatus.PROPOSED,
            committedBy = null,
            idempotencyKey = null,
            createdAt = clock.instant().toString(),
            committedAt = null,
        )
        reviewRepository.insertAction(action)
        reviewRepository.appendEvent(
            runId,
            AuditEventType.ACTION_PROPOSED,
            buildJsonObject {
                put("actionId", action.id)
                put("proposedType", proposedType.name)
            },
        )
        return action
    }

    suspend fun commitAction(actionId: String, authority: CommitAuthority): ActionRecord {
        val action = reviewRepository.getAction(actionId)
            ?: throw ActionGatewayException("ACTION_NOT_FOUND", "Action $actionId not found")
        if (action.status != ActionStatus.PROPOSED) {
            block(
                action = action,
                reason = "Action $actionId is already ${action.status}; only a PROPOSED action can be committed",
                code = "ACTION_ALREADY_FINALISED",
                requestedBy = authority.kindName(),
            )
        }
        val run = reviewRepository.getRun(action.runId)
            ?: throw ActionGatewayException("RUN_NOT_FOUND", "Run ${action.runId} not found")

        val finalType: ActionType
        val committedBy: CommittedBy
        var actor: String? = null
        var reason: String? = null

        when (authority) {
            is CommitAuthority.Human -> {
                val allowed = run.status == RunStatus.AWAITING_HUMAN_DECISION ||
                    run.status == RunStatus.ESCALATED_AWAITING_HUMAN
                if (!allowed) {
                    block(
                        action = action,
                        reason = "Human decision is not permitted while run status is ${run.status}",
                        code = "HUMAN_DECISION_NOT_ALLOWED",
                        requestedBy = authority.kindName(),
                    )
                }
                finalType = recommendationToActionType(authority.decision)
                committedBy = CommittedBy.HUMAN
                actor = authority.actor
                reason = authority.reason
            }

            CommitAuthority.AutoPolicy -> {
                val recommendation = run.recommendation
                val allowed = run.autonomyMode == AutonomyMode.EXCEPTION_ONLY &&
                    run.status == RunStatus.RUNNING &&
                    recommendation != null &&
                    recommendation.recommendation == Recommendation.APPROVE &&
                    !recommendation.requiresHumanAction
                if (!allowed) {
                    block(
                        action = action,
                        reason = "Automatic commit is not permitted (mode=${run.autonomyMode}, status=${run.status}, " +
                            "recommendation=${recommendation?.recommendation ?: "none"}, " +
                            "requiresHumanAction=${recommendation?.requiresHumanAction ?: true})",
                        code = "AUTO_COMMIT_NOT_ALLOWED",
                        requestedBy = authority.kindName(),
                    )
                }
                finalType = recommendationToActionType(run.recommendation!!.recommendation)
                committedBy = CommittedBy.AUTO_POLICY
            }
        }

        val committedAt = clock.instant().toString()
        val idempotencyKey = "${action.runId}:commit"
        val updated = reviewRepository.tryCommitAction(
            actionId = action.id,
            committedType = finalType,
            committedBy = committedBy,
            idempotencyKey = idempotencyKey,
            committedAt = committedAt,
        )
        if (!updated) {
            block(
                action = action,
                reason = "Action $actionId could not be committed: idempotency key already used",
                code = "ACTION_DUPLICATE_COMMIT",
                requestedBy = authority.kindName(),
            )
        }

        val committed = reviewRepository.getAction(action.id)
            ?: throw ActionGatewayException("ACTION_NOT_FOUND", "Action $actionId disappeared")
        reviewRepository.appendEvent(
            action.runId,
            AuditEventType.ACTION_COMMITTED,
            buildJsonObject {
                put("actionId", action.id)
                put("proposedType", action.proposedType.name)
                put("committedType", finalType.name)
                put("committedBy", committedBy.name)
                putNullable("actor", actor)
                putNullable("reason", reason)
                putBoolean("overridden", finalType != action.proposedType)
            },
        )
        return committed
    }

    private suspend fun block(
        action: ActionRecord,
        reason: String,
        code: String,
        requestedBy: String,
    ): Nothing {
        reviewRepository.appendEvent(
            action.runId,
            AuditEventType.ACTION_BLOCKED,
            buildJsonObject {
                put("actionId", action.id)
                put("reason", reason)
                put("requestedBy", requestedBy)
            },
        )
        throw ActionGatewayException(code, reason)
    }

    private fun CommitAuthority.kindName(): String = when (this) {
        is CommitAuthority.Human -> "HUMAN"
        CommitAuthority.AutoPolicy -> "AUTO_POLICY"
    }
}
