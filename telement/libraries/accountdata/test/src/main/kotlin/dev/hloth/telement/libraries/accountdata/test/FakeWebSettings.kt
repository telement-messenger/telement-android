/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.accountdata.test

import dev.hloth.telement.libraries.accountdata.api.WebSetting
import dev.hloth.telement.libraries.accountdata.api.WebSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonElement

/** Settings without account data. */
class FakeWebSettings : WebSettings {
    private val values = MutableStateFlow(emptyMap<String, JsonElement>())

    override fun <T : Any> observe(setting: WebSetting<T>): Flow<T> {
        return values.map { it[setting.key]?.let(setting.read) ?: setting.default }.distinctUntilChanged()
    }

    override suspend fun <T : Any> set(setting: WebSetting<T>, value: T): Result<Unit> {
        values.value += setting.key to setting.write(value)
        return Result.success(Unit)
    }
}
