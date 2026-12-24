/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import com.google.common.truth.Truth.assertThat
import org.junit.Test

private const val APP_ID = "dev.hloth.telement.android"

class PusherListTest {
    @Test
    fun `finds the pusher by its push key and app, also one that was turned off`() {
        val list = checkNotNull(
            PusherList.parse(
                """{"pushers":[
                    {"app_id":"im.vector.app","pushkey":"element","kind":"http"},
                    {"app_id":"$APP_ID","pushkey":"https://push.example.org/up1","kind":"http","data":{"format":"event_id_only"}},
                    {"app_id":"$APP_ID","pushkey":"off","kind":"http","org.matrix.msc3881.enabled":false},
                    null, 1
                ]}""".trimIndent()
            )
        )
        assertThat(list.has(pushKey = "https://push.example.org/up1", appId = APP_ID)).isTrue()
        assertThat(list.has(pushKey = "off", appId = APP_ID)).isTrue()
        assertThat(list.has(pushKey = "element", appId = APP_ID)).isFalse()
        assertThat(list.has(pushKey = "https://push.example.org/up2", appId = APP_ID)).isFalse()
    }

    @Test
    fun `an empty list has none, and anything else is no list`() {
        assertThat(PusherList.parse("""{"pushers":[]}""")?.has("a", APP_ID)).isFalse()
        listOf("", "<html></html>", "[]", "{}", """{"pushers":null}""", """{"pushers":{}}""", """{"errcode":"M_UNKNOWN"}""").forEach {
            assertThat(PusherList.parse(it)).isNull()
        }
    }
}
