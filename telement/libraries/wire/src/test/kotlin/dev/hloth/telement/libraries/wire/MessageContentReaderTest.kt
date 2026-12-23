/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MessageContentReaderTest {
    @Test
    fun `a message's type and texts are read when they are strings`() {
        val content = jsonObject("""{"msgtype": "m.text", "body": "hi", "formatted_body": "<b>hi</b>"}""")
        assertThat(MessageContentReader.messageType(content)).isEqualTo("m.text")
        assertThat(MessageContentReader.body(content)).isEqualTo("hi")
        assertThat(MessageContentReader.formattedBody(content)).isEqualTo("<b>hi</b>")
        val malformed = jsonObject("""{"msgtype": 1, "body": [], "formatted_body": true}""")
        assertThat(MessageContentReader.messageType(malformed)).isNull()
        assertThat(MessageContentReader.body(malformed)).isNull()
        assertThat(MessageContentReader.formattedBody(malformed)).isNull()
    }

    @Test
    fun `an empty HTML body counts as none`() {
        assertThat(MessageContentReader.formattedBody(jsonObject("""{"formatted_body": ""}"""))).isNull()
    }

    @Test
    fun `an event in a thread names its root`() {
        val inThread = jsonObject($$"""{"body": "cat", "m.relates_to": {"rel_type": "m.thread", "event_id": "$root"}}""")
        assertThat(MessageContentReader.threadRoot(inThread)).isEqualTo("\$root")
        val edit = jsonObject($$"""{"body": "* cat", "m.relates_to": {"rel_type": "m.replace", "event_id": "$original"}}""")
        assertThat(MessageContentReader.threadRoot(edit)).isNull()
        assertThat(MessageContentReader.threadRoot(jsonObject("""{"m.relates_to": {"rel_type": "m.thread", "event_id": 1}}"""))).isNull()
        assertThat(MessageContentReader.threadRoot(jsonObject("""{"body": "cat"}"""))).isNull()
    }

    @Test
    fun `a message with an in_reply_to is a reply, in a thread too`() {
        assertThat(isReply($$"""{"body": "yes", "m.relates_to": {"m.in_reply_to": {"event_id": "$quoted"}}}""")).isTrue()
        assertThat(
            isReply($$"""{"body": "yes", "m.relates_to": {"rel_type": "m.thread", "event_id": "$root", "m.in_reply_to": {"event_id": "$quoted"}}}""")
        ).isTrue()
    }

    @Test
    fun `other messages are no replies`() {
        assertThat(isReply("""{"body": "hi"}""")).isFalse()
        assertThat(isReply($$"""{"body": "* hi", "m.relates_to": {"rel_type": "m.replace", "event_id": "$original"}}""")).isFalse()
        assertThat(isReply("""{"body": "hi", "m.relates_to": {"m.in_reply_to": null}}""")).isFalse()
        assertThat(isReply("""{"body": "hi", "m.relates_to": []}""")).isFalse()
    }

    private fun isReply(content: String) = MessageContentReader.isReply(jsonObject(content))
}
