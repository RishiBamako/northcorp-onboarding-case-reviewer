package com.northcorp.casereviewer.core.domain.util

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.put

fun JsonObjectBuilder.putNullable(key: String, value: String?) {
    if (value == null) put(key, JsonNull) else put(key, value)
}

fun JsonObjectBuilder.putNumber(key: String, value: Number?) {
    if (value == null) put(key, JsonNull) else put(key, JsonPrimitive(value))
}

fun JsonObjectBuilder.putBoolean(key: String, value: Boolean) {
    put(key, JsonPrimitive(value))
}

fun stringArray(values: Iterable<String>): JsonArray = buildJsonArray {
    values.forEach { add(JsonPrimitive(it)) }
}
