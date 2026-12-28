package com.northcorp.casereviewer.core.model

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json

/**
 * Shared JSON configuration. Typed models are serialized with these instances so that
 * agent inputs/outputs, Room JSON columns, audit payloads and exports use one contract.
 */
val AppJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

@OptIn(ExperimentalSerializationApi::class)
val PrettyJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
    prettyPrint = true
    prettyPrintIndent = "  "
}
