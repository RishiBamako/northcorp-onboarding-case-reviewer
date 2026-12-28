package com.northcorp.casereviewer.core.domain.agents

import com.northcorp.casereviewer.core.domain.policy.determineIdentityVerdict
import com.northcorp.casereviewer.core.domain.validation.Validation
import com.northcorp.casereviewer.core.model.AgentRole
import com.northcorp.casereviewer.core.model.IdentityConsistencyInput
import com.northcorp.casereviewer.core.model.IdentityConsistencyOutput
import javax.inject.Inject

class IdentityConsistencyAgent @Inject constructor() : SpecialistAgent<IdentityConsistencyInput, IdentityConsistencyOutput>(
    role = AgentRole.IDENTITY_CONSISTENCY,
    displayName = "Identity Consistency Agent",
    goal = "Cross-check the identity document against the customer profile and address evidence.",
    instructions = AgentInstructions.IDENTITY_CONSISTENCY,
    inputSerializer = IdentityConsistencyInput.serializer(),
    outputSerializer = IdentityConsistencyOutput.serializer(),
) {
    override fun validateInput(input: IdentityConsistencyInput): List<String> = buildList {
        if (input.customer.fullName.isBlank()) add("customer.fullName must not be blank")
        if (input.identity.nameOnDocument.isBlank()) add("identity.nameOnDocument must not be blank")
        if (!Validation.isValidDate(input.customer.dob)) add("customer.dob must be YYYY-MM-DD")
        if (!Validation.isValidDate(input.identity.dobOnDocument)) add("identity.dobOnDocument must be YYYY-MM-DD")
        if (!Validation.isValidDate(input.identity.expiryDate)) add("identity.expiryDate must be YYYY-MM-DD")
        if (!Validation.isValidInstant(input.now)) add("now must be an ISO-8601 instant")
    }

    override fun validateOutput(output: IdentityConsistencyOutput): List<String> = buildList {
        if (output.confidence !in 0.0..1.0) add("confidence must be between 0 and 1")
        output.mismatches.forEachIndexed { index, mismatch ->
            if (mismatch.field.isBlank()) add("mismatches[$index].field must not be blank")
        }
    }

    override fun assess(input: IdentityConsistencyInput, output: IdentityConsistencyOutput): AgentAssessment {
        val decision = determineIdentityVerdict(output)
        return AgentAssessment(decision.verdict, output.confidence, decision.reasons)
    }

    override fun evidence(input: IdentityConsistencyInput): List<String> = listOf(
        "customer.fullName",
        "customer.dob",
        "identity.nameOnDocument",
        "identity.dobOnDocument",
        "identity.expiryDate",
        "identity.selfieProvided",
        "address.matchesIdentityAddress",
    )
}
