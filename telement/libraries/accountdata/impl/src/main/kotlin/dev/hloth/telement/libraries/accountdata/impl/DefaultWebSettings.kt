/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.accountdata.impl

import dev.hloth.telement.libraries.accountdata.api.GlobalAccountData
import dev.hloth.telement.libraries.accountdata.api.WebSetting
import dev.hloth.telement.libraries.accountdata.api.WebSettings
import dev.hloth.telement.libraries.wire.WireKeys
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.di.SessionScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonObject

@ContributesBinding(SessionScope::class)
class DefaultWebSettings(
    private val accountData: GlobalAccountData,
) : WebSettings {
    override fun <T : Any> observe(setting: WebSetting<T>): Flow<T> {
        return accountData.observe(WireKeys.WEB_SETTINGS)
            .map { settings -> settings?.get(setting.key)?.let(setting.read) ?: setting.default }
            .distinctUntilChanged()
    }

    override suspend fun <T : Any> set(setting: WebSetting<T>, value: T): Result<Unit> {
        return accountData.update(WireKeys.WEB_SETTINGS) { settings -> JsonObject(settings + (setting.key to setting.write(value))) }
    }
}
