/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import com.google.common.truth.Truth.assertThat
import org.junit.Test

private const val A_TYPE = "im.ponies.room_emotes"

class RoomStateSyncTest {
    @Test
    fun `asks for one type in the rooms, over a connection of its own`() {
        val request = RoomStateSync.request(A_TYPE, listOf("!a:example.org", "!b:example.org"))

        assertThat(jsonObject(request)).isEqualTo(
            jsonObject(
                """
                {
                    "conn_id": "dev.hloth.telement.packs",
                    "room_subscriptions": {
                        "!a:example.org": {"required_state": [["im.ponies.room_emotes", "*"]], "timeline_limit": 0},
                        "!b:example.org": {"required_state": [["im.ponies.room_emotes", "*"]], "timeline_limit": 0}
                    }
                }
                """.trimIndent()
            )
        )
    }

    @Test
    fun `reads the events of the type with their whole content, and skips what isn't one`() {
        val response = """
            {
                "pos": "1/s2",
                "lists": {},
                "rooms": {
                    "!a:example.org": {
                        "initial": true,
                        "required_state": [
                            {
                                "type": "im.ponies.room_emotes", "state_key": "cats", "event_id": "$1", "sender": "@bob:example.org",
                                "origin_server_ts": 1766, "content": {"images": {}, "org.example.extra": [1.0, null]}
                            },
                            {"type": "im.ponies.room_emotes", "state_key": "", "content": {}},
                            {"type": "im.ponies.room_emotes", "content": {}},
                            {"type": "im.ponies.room_emotes", "state_key": "no content"},
                            {"type": "m.room.name", "state_key": "", "content": {"name": "A"}},
                            "text"
                        ]
                    },
                    "!b:example.org": {"required_state": []},
                    "!c:example.org": {"name": "C"}
                },
                "extensions": {}
            }
        """.trimIndent()

        assertThat(RoomStateSync.read(response, A_TYPE)).containsExactly(
            "!a:example.org",
            listOf(
                SyncedStateEvent(stateKey = "cats", contentJson = """{"images":{},"org.example.extra":[1.0,null]}""", timestamp = 1_766),
                SyncedStateEvent(stateKey = "", contentJson = "{}", timestamp = null),
            ),
            "!b:example.org",
            emptyList<SyncedStateEvent>(),
            "!c:example.org",
            emptyList<SyncedStateEvent>(),
        )
    }

    @Test
    fun `an answer without rooms has none, and anything else isn't an answer`() {
        assertThat(RoomStateSync.read("""{"pos": "1"}""", A_TYPE)).isEmpty()

        for (other in listOf("{}", "[]", "", "<html>")) {
            assertThat(RoomStateSync.read(other, A_TYPE)).isNull()
        }
    }
}
