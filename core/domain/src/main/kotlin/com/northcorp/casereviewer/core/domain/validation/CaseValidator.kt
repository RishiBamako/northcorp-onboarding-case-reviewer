package com.northcorp.casereviewer.core.domain.validation

import com.northcorp.casereviewer.core.domain.error.ValidationError
import com.northcorp.casereviewer.core.model.OnboardingCase
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeParseException
import javax.inject.Inject

object Validation {
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun isValidDate(value: String): Boolean =
        try {
            LocalDate.parse(value)
            true
        } catch (_: DateTimeParseException) {
            false
        }

    fun isValidInstant(value: String): Boolean =
        try {
            Instant.parse(value)
            true
        } catch (_: DateTimeParseException) {
            false
        }

    fun isValidEmail(value: String): Boolean = EMAIL_REGEX.matches(value)
}

/**
 * Structural/semantic validation of the synthetic onboarding case. This is the same
 * gate used for imports, manual creation, seeded samples and the start of a review run.
 */
class CaseValidator @Inject constructor() {

    fun validate(case: OnboardingCase): List<ValidationError> {
        val errors = mutableListOf<ValidationError>()
        fun check(condition: Boolean, field: String, message: String) {
            if (!condition) errors += ValidationError(field, message)
        }

        check(case.isSynthetic, "isSynthetic", "Only synthetic cases (isSynthetic=true) are accepted.")
        check(case.id.isNotBlank() && case.id.length <= 100, "id", "Case id must be 1-100 characters.")

        with(case.customer) {
            check(fullName.isNotBlank() && fullName.length <= 200, "customer.fullName", "Full name is required (max 200 chars).")
            check(Validation.isValidDate(dob), "customer.dob", "Date of birth must be YYYY-MM-DD.")
            check(nationality.length in 2..80, "customer.nationality", "Nationality must be 2-80 characters.")
            check(Validation.isValidEmail(email) && email.length <= 254, "customer.email", "Email address is not valid.")
            check(phone.length in 5..40, "customer.phone", "Phone must be 5-40 characters.")
        }

        with(case.identity) {
            check(documentNumber.length in 3..60, "identity.documentNumber", "Document number must be 3-60 characters.")
            check(nameOnDocument.isNotBlank() && nameOnDocument.length <= 200, "identity.nameOnDocument", "Name on document is required.")
            check(Validation.isValidDate(dobOnDocument), "identity.dobOnDocument", "Document date of birth must be YYYY-MM-DD.")
            check(Validation.isValidDate(expiryDate), "identity.expiryDate", "Document expiry must be YYYY-MM-DD.")
        }

        with(case.address) {
            check(line1.isNotBlank() && line1.length <= 200, "address.line1", "Address line 1 is required.")
            check(city.isNotBlank() && city.length <= 100, "address.city", "City is required.")
            check(postcode.length in 2..20, "address.postcode", "Postcode must be 2-20 characters.")
            check(country.length in 2..80, "address.country", "Country must be 2-80 characters.")
            val proofDateValue = proofDate
            check(proofDateValue == null || Validation.isValidDate(proofDateValue), "address.proofDate", "Proof of address date must be YYYY-MM-DD.")
        }

        with(case.employment) {
            val income = annualIncome
            val tenure = tenureMonths
            check(income == null || (income >= 0.0 && income <= 100_000_000.0), "employment.annualIncome", "Annual income must be between 0 and 100,000,000.")
            check(tenure == null || tenure in 0..1200, "employment.tenureMonths", "Tenure must be 0-1200 months.")
        }

        check(case.documents.isNotEmpty() && case.documents.size <= 50, "documents", "Between 1 and 50 documents are required.")
        val documentIds = mutableSetOf<String>()
        case.documents.forEachIndexed { index, document ->
            check(document.id.isNotBlank() && document.id.length <= 80, "documents[$index].id", "Document id is required.")
            check(documentIds.add(document.id), "documents[$index].id", "Document ids must be unique.")
            val expiresAt = document.expiresAt
            check(expiresAt == null || Validation.isValidDate(expiresAt), "documents[$index].expiresAt", "Expiry date must be YYYY-MM-DD.")
        }

        check(case.riskIndicators.priorRejections in 0..100, "riskIndicators.priorRejections", "Prior rejections must be 0-100.")

        return errors
    }
}
