/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.accountdata.api

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** The settings of the user's account, which Element Web and Desktop read and write too (TL-DAT-013). */
interface WebSettings {
    /** The value of the [setting] while the app is in the foreground. One that was set elsewhere shows within half a minute. */
    fun <T : Any> observe(setting: WebSetting<T>): Flow<T>

    /** The user sets the [setting], for all their apps. No other setting changes. After a failure it may or may not be set. */
    suspend fun <T : Any> set(setting: WebSetting<T>, value: T): Result<Unit>
}

/** One of the [WebSettings], declared where it is used. */
data class WebSetting<T : Any>(
    val key: String,
    /** What counts while there is no value, or one that can't be read. It is never written, as each app has its own. */
    val default: T,
    /** Null for a value of another type. */
    val read: (JsonElement) -> T?,
    val write: (T) -> JsonElement,
)

fun booleanWebSetting(key: String, default: Boolean) = WebSetting(
    key = key,
    default = default,
    read = { value -> (value as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull },
    write = { JsonPrimitive(it) },
)
