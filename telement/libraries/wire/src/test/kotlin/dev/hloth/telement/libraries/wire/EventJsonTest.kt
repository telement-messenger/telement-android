/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class EventJsonTest {
    @Test
    fun `an event's latest content is its own content`() {
        val content = EventJson.latestContent("""{"type": "m.room.message", "content": {"msgtype": "m.video", "body": "a.mp4"}}""")
        assertThat(content).isEqualTo(jsonObject("""{"msgtype": "m.video", "body": "a.mp4"}"""))
    }

    @Test
    fun `an edit's latest content is its new content`() {
        val content = EventJson.latestContent(
            $$"""
            {
                "type": "m.room.message",
                "content": {
                    "msgtype": "m.video",
                    "body": "* a.mp4",
                    "m.new_content": {"msgtype": "m.video", "body": "a.mp4", "m.circle": true},
                    "m.relates_to": {"rel_type": "m.replace", "event_id": "$original"}
                }
            }
            """.trimIndent()
        )
        assertThat(content).isEqualTo(jsonObject("""{"msgtype": "m.video", "body": "a.mp4", "m.circle": true}"""))
    }

    @Test
    fun `new content without a replace relation is ignored`() {
        val content = EventJson.latestContent("""{"content": {"body": "a", "m.new_content": {"body": "b"}}}""")
        assertThat(content).isEqualTo(jsonObject("""{"body": "a", "m.new_content": {"body": "b"}}"""))
    }

    @Test
    fun `an edit without an object as new content shows its own content`() {
        val content = EventJson.latestContent("""{"content": {"body": "* b", "m.new_content": "b", "m.relates_to": {"rel_type": "m.replace"}}}""")
        assertThat(content).isEqualTo(jsonObject("""{"body": "* b", "m.new_content": "b", "m.relates_to": {"rel_type": "m.replace"}}"""))
    }

    @Test
    fun `an edit's own content is its fallback`() {
        val event = EventJson.ownContent(
            """{"type": "m.room.message", "content": {"body": "* b", "m.new_content": {"body": "b"}, "m.relates_to": {"rel_type": "m.replace"}}}"""
        )
        assertThat(event?.type).isEqualTo("m.room.message")
        assertThat(event?.content).isEqualTo(
            jsonObject("""{"body": "* b", "m.new_content": {"body": "b"}, "m.relates_to": {"rel_type": "m.replace"}}""")
        )
    }

    @Test
    fun `JSON that is not an event has no own content`() {
        assertThat(EventJson.ownContent("""{"content": {}}""")).isNull()
        assertThat(EventJson.ownContent("""{"type": 1, "content": {}}""")).isNull()
        assertThat(EventJson.ownContent("""{"type": "m.sticker"}""")).isNull()
        assertThat(EventJson.ownContent("")).isNull()
    }

    @Test
    fun `JSON that is not an event has no content`() {
        assertThat(EventJson.latestContent("""{"type": "m.room.message"}""")).isNull()
        assertThat(EventJson.latestContent("""{"content": []}""")).isNull()
        assertThat(EventJson.latestContent("""[]""")).isNull()
        assertThat(EventJson.latestContent("""{"content": """)).isNull()
    }
}
