/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/** The JSON object of a text. Null when it is something else. */
fun parseJsonObject(json: String): JsonObject? = EventJson.parse(json) as? JsonObject

/** Whether the value is the JSON boolean `true`, not the string `"true"`. */
internal fun JsonElement?.isTrue(): Boolean = this is JsonPrimitive && !isString && booleanOrNull == true

/** The value as a JSON string, if it is one. */
internal fun JsonElement?.stringOrNull(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

/** The value as an `mxc://` URL, if it is one. */
internal fun JsonElement?.mxcUrlOrNull(): String? = stringOrNull()?.takeIf { it.startsWith("mxc://") }

/** Whether the value is truthy as JavaScript, and so Element, tells it: anything but `false`, `0`, `""`, `null` or nothing. */
internal fun JsonElement?.isTruthy(): Boolean = when (this) {
    null, JsonNull -> false
    is JsonPrimitive -> if (isString) content.isNotEmpty() else booleanOrNull ?: doubleOrNull?.let { it != 0.0 } ?: true
    is JsonArray, is JsonObject -> true
}

/** The value as a JSON number, if it is one. */
internal fun JsonElement?.numberOrNull(): Double? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull

/** The value as a JSON boolean, if it is one. */
internal fun JsonElement?.booleanValueOrNull(): Boolean? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull

/** The value unless it is JSON's `null`, for a fallback to another field. */
internal fun JsonElement?.orNullIfJsonNull(): JsonElement? = takeIf { it != JsonNull }

/** The strings of a JSON list, or none when the value isn't a list. */
internal fun JsonElement?.stringList(): List<String> = (this as? JsonArray)?.mapNotNull { it.stringOrNull() }.orEmpty()
