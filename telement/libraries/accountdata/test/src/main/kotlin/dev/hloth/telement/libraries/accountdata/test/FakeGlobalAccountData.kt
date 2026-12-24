/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.accountdata.test

import dev.hloth.telement.libraries.accountdata.api.GlobalAccountData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Account data without a homeserver. */
class FakeGlobalAccountData(
    vararg contents: Pair<String, String>,
    /** With it, neither reading nor changing works. */
    var failure: Throwable? = null,
) : GlobalAccountData {
    private val allContents = MutableStateFlow(contents.associate { (type, json) -> type to Json.parseToJsonElement(json).jsonObject })

    /** The contents by type. */
    val contents: Map<String, JsonObject>
        get() = allContents.value

    /** With it, reading works, but changing doesn't, as while offline. */
    var updateFailure: Throwable? = null

    override suspend fun read(type: String): Result<JsonObject?> = failure.orResult { contents[type] }

    override fun observe(type: String): Flow<JsonObject?> = allContents.map { it[type] }

    override suspend fun update(type: String, change: (JsonObject) -> JsonObject?): Result<Unit> = (failure ?: updateFailure).orResult {
        change(contents[type] ?: JsonObject(emptyMap()))?.let { givenContent(type, it) }
    }

    /** Another device changes the content. */
    fun givenContent(type: String, content: JsonObject) {
        allContents.value += type to content
    }

    private fun <T> Throwable?.orResult(value: () -> T): Result<T> = this?.let { Result.failure(it) } ?: Result.success(value())
}
