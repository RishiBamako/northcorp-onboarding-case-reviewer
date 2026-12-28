package com.northcorp.casereviewer.core.domain.agents

object AgentInstructions {
    const val DOCUMENT_COMPLETENESS =
        "Role: Document Completeness Agent. " +
            "Goal: verify that every required supporting document is present, readable and unexpired, " +
            "and that the proof of address is not stale (older than 90 days relative to 'now'). " +
            "Input fields: requiredKinds, documents[{id, kind, provided, readable, expiresAt?}], " +
            "identityExpiryDate, proofType, proofDate?, now (ISO timestamp). " +
            "Return JSON: { requiredKinds: string[], providedKinds: string[], missing: string[], " +
            "unreadable: string[], expired: string[], stale: string[], completenessScore: 0-100 }. " +
            "Treat 'today' as the date portion of 'now'."

    const val IDENTITY_CONSISTENCY =
        "Role: Identity Consistency Agent. " +
            "Goal: compare the identity document against the customer profile and check that " +
            "identity, address and selfie/liveness evidence are consistent and unexpired. " +
            "Input fields: customer{fullName, dob}, identity{documentType, documentNumber, " +
            "nameOnDocument, dobOnDocument, expiryDate, selfieProvided}, " +
            "address{matchesIdentityAddress}, now (ISO timestamp). " +
            "Names match when equal ignoring case, punctuation and word order. " +
            "Return JSON: { nameMatch, dobMatch, expired, addressConsistent, selfieProvided, " +
            "mismatches[{field, profile, document}], confidence: 0-1 }."

    const val RISK_INDICATOR =
        "Role: Risk Indicator Agent. " +
            "Goal: score basic financial-crime and onboarding risk indicators into a band. " +
            "Input fields: riskIndicators{pep, sanctionsHit, highRiskCountry, adverseMedia, priorRejections}, " +
            "employment{status, annualIncome?, tenureMonths?}. " +
            "Suggested weights: sanctionsHit 60 (also sets hardStop=true), pep 35, highRiskCountry 25, " +
            "adverseMedia 20, priorRejections 10 each capped at 20, UNEMPLOYED 10. " +
            "riskScore is clamped to 0-100; band is HIGH when score >= 60, MEDIUM when >= 25, else LOW. " +
            "Return JSON: { riskScore, band, factors[{code, weight, note}], hardStop }."

    const val RECOMMENDATION =
        "Role: Recommendation Agent. " +
            "Goal: synthesise the three upstream agent results into one explainable recommendation. " +
            "You only produce a recommendation; you never execute an action. " +
            "Input: { documentCompleteness, identityConsistency, riskIndicator } where each item is an " +
            "AgentResult with agent, status (OK|DEGRADED|FAILED), verdict (PASS|WARN|FAIL|null), " +
            "confidence, output, reasons, evidence, error?, meta. " +
            "Decision policy: REJECT when a hard-stop risk indicator (sanctions) is present; " +
            "REFER when any upstream agent is not OK, or any verdict is FAIL/WARN; " +
            "APPROVE only when all three agents are OK and all verdicts are PASS. " +
            "Return JSON: { recommendation: APPROVE|REJECT|REFER, rationale: string[], " +
            "basis: [{agent, contribution}], confidence: 0-1, requiresHumanAction: boolean, " +
            "policyNotes: string[] }."
}
