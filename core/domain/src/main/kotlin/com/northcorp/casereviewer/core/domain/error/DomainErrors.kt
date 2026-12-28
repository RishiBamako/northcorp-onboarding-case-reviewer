package com.northcorp.casereviewer.core.domain.error

open class DomainException(
    val code: String,
    message: String,
) : RuntimeException(message)

class ReviewException(
    code: String,
    message: String,
) : DomainException(code, message)

class ActionGatewayException(
    code: String,
    message: String,
) : DomainException(code, message)

class AgentExecException(
    val code: String,
    message: String,
    val retryable: Boolean,
) : RuntimeException(message)

class LlmClientException(
    val code: String,
    message: String,
    val retryable: Boolean,
) : RuntimeException(message)

data class ValidationError(
    val field: String,
    val message: String,
)

class ValidationException(
    val errors: List<ValidationError>,
) : DomainException(
    code = "VALIDATION_FAILED",
    message = errors.joinToString(separator = "; ") { "${it.field}: ${it.message}" },
)
