/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.accountdata.test

import dev.hloth.telement.libraries.accountdata.api.GlobalAccountData
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Account data without a homeserver. With a [failure], neither reading nor changing works. */
class FakeGlobalAccountData(
    vararg contents: Pair<String, String>,
    var failure: Throwable? = null,
) : GlobalAccountData {
    /** The contents by type, as JSON. */
    val contents: MutableMap<String, JsonObject> = contents.associateTo(mutableMapOf()) { (type, json) -> type to Json.parseToJsonElement(json).jsonObject }

    override suspend fun read(type: String): Result<JsonObject?> = resultOf { contents[type] }

    override suspend fun update(type: String, change: (JsonObject) -> JsonObject?): Result<Unit> = resultOf {
        change(contents[type] ?: JsonObject(emptyMap()))?.let { contents[type] = it }
    }

    private fun <T> resultOf(value: () -> T): Result<T> = failure?.let { Result.failure(it) } ?: Result.success(value())
}
