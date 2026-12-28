package com.northcorp.casereviewer.core.domain.agents

import com.northcorp.casereviewer.core.domain.policy.determineDocumentVerdict
import com.northcorp.casereviewer.core.domain.validation.Validation
import com.northcorp.casereviewer.core.model.AgentRole
import com.northcorp.casereviewer.core.model.DocumentCompletenessInput
import com.northcorp.casereviewer.core.model.DocumentCompletenessOutput
import com.northcorp.casereviewer.core.model.Verdict
import javax.inject.Inject

class DocumentCompletenessAgent @Inject constructor() : SpecialistAgent<DocumentCompletenessInput, DocumentCompletenessOutput>(
    role = AgentRole.DOCUMENT_COMPLETENESS,
    displayName = "Document Completeness Agent",
    goal = "Verify that all required supporting documents are present, readable, unexpired and current.",
    instructions = AgentInstructions.DOCUMENT_COMPLETENESS,
    inputSerializer = DocumentCompletenessInput.serializer(),
    outputSerializer = DocumentCompletenessOutput.serializer(),
) {
    override fun validateInput(input: DocumentCompletenessInput): List<String> = buildList {
        if (input.requiredKinds.isEmpty()) add("requiredKinds must not be empty")
        if (input.requiredKinds.any { it.isBlank() }) add("requiredKinds entries must not be blank")
        if (input.documents.size > 50) add("documents must contain at most 50 records")
        if (!Validation.isValidDate(input.identityExpiryDate)) add("identityExpiryDate must be YYYY-MM-DD")
        val proofDate = input.proofDate
        if (proofDate != null && !Validation.isValidDate(proofDate)) add("proofDate must be YYYY-MM-DD")
        if (!Validation.isValidInstant(input.now)) add("now must be an ISO-8601 instant")
        input.documents.forEachIndexed { index, document ->
            if (document.id.isBlank()) add("documents[$index].id must not be blank")
            val expiresAt = document.expiresAt
            if (expiresAt != null && !Validation.isValidDate(expiresAt)) {
                add("documents[$index].expiresAt must be YYYY-MM-DD")
            }
        }
    }

    override fun validateOutput(output: DocumentCompletenessOutput): List<String> = buildList {
        if (output.completenessScore !in 0..100) add("completenessScore must be between 0 and 100")
        if (output.providedKinds.any { it.isBlank() } || output.missing.any { it.isBlank() }) {
            add("document kind lists must not contain blank entries")
        }
    }

    override fun assess(input: DocumentCompletenessInput, output: DocumentCompletenessOutput): AgentAssessment {
        val decision = determineDocumentVerdict(output)
        val confidence = when (decision.verdict) {
            Verdict.PASS -> 0.97
            Verdict.WARN -> 0.85
            Verdict.FAIL -> 0.90
        }
        return AgentAssessment(decision.verdict, confidence, decision.reasons)
    }

    override fun evidence(input: DocumentCompletenessInput): List<String> = listOf(
        "documents:${input.documents.size} records",
        "identity.expiryDate=${input.identityExpiryDate}",
        "address.proofType=${input.proofType}",
        "address.proofDate=${input.proofDate ?: "none"}",
    )
}
