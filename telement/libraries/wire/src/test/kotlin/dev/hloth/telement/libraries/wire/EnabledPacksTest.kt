/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class EnabledPacksTest {
    @Test
    fun `reads the packs of both lists once, the stable one's order first`() {
        val stable = """{"rooms": {"!a:example.org": {
            "cats": {"com.enovale.msc4377.order": "b"},
            "birds": {"com.enovale.msc4377.order": 3},
            "fish": {"org.example.kept": 1}
        }}}""".trimIndent()
        val unstable = """{"rooms": {
            "!a:example.org": {
                "cats": {"com.enovale.msc4377.order": "a"},
                "birds": {"com.enovale.msc4377.order": "c"},
                "fish": {"com.enovale.msc4377.order": "d"},
                "dogs": {}
            },
            "!b:example.org": {"cats": 1}
        }}""".trimIndent()

        assertThat(EnabledPacks.read(jsonObject(stable), jsonObject(unstable))).containsExactly(
            entry("!a:example.org", "cats", order = "b"),
            // Its order in the stable list isn't a text, so it has none
            entry("!a:example.org", "birds", order = null),
            entry("!a:example.org", "fish", order = "d"),
            entry("!a:example.org", "dogs", order = null),
            entry("!b:example.org", "cats", order = null),
        )
    }

    @Test
    fun `reads one list without the other`() {
        val list = jsonObject("""{"rooms": {"!a:example.org": {"cats": {}}}}""")

        assertThat(EnabledPacks.read(stable = list, unstable = null)).containsExactly(entry("!a:example.org", "cats", order = null))
        assertThat(EnabledPacks.read(stable = null, unstable = list)).containsExactly(entry("!a:example.org", "cats", order = null))
        assertThat(EnabledPacks.read(stable = null, unstable = null)).isEmpty()
    }

    @Test
    fun `a room without packs turns on none, and malformed lists have none`() {
        for (rooms in listOf("null", """{"!a:example.org": {}}""", """{"!a:example.org": ["cats"]}""", """["!a:example.org"]""")) {
            val list = jsonObject("""{"rooms": $rooms}""")
            assertThat(EnabledPacks.read(stable = list, unstable = list)).isEmpty()
        }
    }

    private fun entry(roomId: String, stateKey: String, order: String?) = EnabledPackEntry(ImagePackReference(roomId, stateKey), order)
}
