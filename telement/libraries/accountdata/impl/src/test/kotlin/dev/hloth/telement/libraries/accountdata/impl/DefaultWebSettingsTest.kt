/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.accountdata.impl

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.accountdata.api.WebSetting
import dev.hloth.telement.libraries.accountdata.api.booleanWebSetting
import dev.hloth.telement.libraries.accountdata.test.FakeGlobalAccountData
import dev.hloth.telement.libraries.wire.WireKeys
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Test

private val autoplayGifs = booleanWebSetting(key = "autoplayGifs", default = true)
private val layout = WebSetting(
    key = "layout",
    default = "group",
    read = { value -> (value as? JsonPrimitive)?.takeIf { it.isString }?.content },
    write = { JsonPrimitive(it) },
)

class DefaultWebSettingsTest {
    @Test
    fun `setting one leaves every other as it is, those Telement doesn't know too`() = runTest {
        val accountData = FakeGlobalAccountData(
            WireKeys.WEB_SETTINGS to """
                {
                    "layout": "bubble",
                    "autoplayGifs": true,
                    "Stickers.suggestByEmoji": false,
                    "SpotlightSearch.recentSearches": ["!abc:example.org"],
                    "theme": "custom-Solarized",
                    "alwaysShowTimestamps": true,
                    "org.example.nested": {"a": [1.0, null]}
                }
            """.trimIndent()
        )
        val before = checkNotNull(accountData.contents[WireKeys.WEB_SETTINGS])

        assertThat(DefaultWebSettings(accountData).set(layout, "group").isSuccess).isTrue()

        assertThat(accountData.contents).containsExactly(WireKeys.WEB_SETTINGS, JsonObject(before + ("layout" to JsonPrimitive("group"))))
    }

    @Test
    fun `the first one can be set too, and a failure is told`() = runTest {
        val accountData = FakeGlobalAccountData()
        val settings = DefaultWebSettings(accountData)

        assertThat(settings.set(autoplayGifs, false).isSuccess).isTrue()
        assertThat(accountData.contents[WireKeys.WEB_SETTINGS].toString()).isEqualTo("""{"autoplayGifs":false}""")

        accountData.updateFailure = IllegalStateException("Offline")
        assertThat(settings.set(autoplayGifs, true).isFailure).isTrue()
    }

    @Test
    fun `without a value of its type the default counts, and reading it writes nothing`() = runTest {
        assertThat(DefaultWebSettings(FakeGlobalAccountData()).observe(autoplayGifs).first()).isTrue()

        for (value in listOf(null, JsonNull, JsonPrimitive("false"), JsonPrimitive(0), JsonObject(emptyMap()))) {
            val content = JsonObject(value?.let { mapOf("autoplayGifs" to it) }.orEmpty())
            val accountData = FakeGlobalAccountData(WireKeys.WEB_SETTINGS to content.toString())

            assertThat(DefaultWebSettings(accountData).observe(autoplayGifs).first()).isTrue()
            assertThat(accountData.contents).containsExactly(WireKeys.WEB_SETTINGS, content)
        }
    }

    @Test
    fun `gives a value again only when it changes, whoever set it`() = runTest {
        val accountData = FakeGlobalAccountData(WireKeys.WEB_SETTINGS to """{"autoplayGifs": false}""")
        val settings = DefaultWebSettings(accountData)

        settings.observe(autoplayGifs).test {
            assertThat(awaitItem()).isFalse()
            settings.set(layout, "bubble")
            expectNoEvents()

            accountData.givenContent(WireKeys.WEB_SETTINGS, JsonObject(emptyMap()))
            assertThat(awaitItem()).isTrue()
        }
    }
}
