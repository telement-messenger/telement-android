/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ForwardedContentTest {
    @Test
    fun `a voice message, a GIF and a video note keep the fields the SDK doesn't read`() {
        val messages = listOf(
            """
            {
                "msgtype": "m.audio",
                "body": "Voice message.ogg",
                "org.matrix.msc1767.text": "Voice message",
                "org.matrix.msc1767.file": {"url": "mxc://example.org/voice", "name": "Voice message.ogg"}
            }
            """.trimIndent(),
            """{"msgtype": "m.image", "body": "GIF", "info": {"mimetype": "image/gif", "org.matrix.msc4230.is_animated": true}}""",
            """{"msgtype": "m.video", "body": "Video message.mp4", "m.circle": true}""",
        )
        messages.map(::jsonObject).forEach { content ->
            assertThat(ForwardedContent.fields(content)).isEqualTo(content)
        }
    }

    @Test
    fun `a forwarded reply loses its relation and its mentions`() {
        val reply = jsonObject(
            $$"""{"body": "yes", "m.relates_to": {"m.in_reply_to": {"event_id": "$quoted"}}, "m.mentions": {"user_ids": ["@bob:example.org"]}}"""
        )
        assertThat(ForwardedContent.fields(reply)).isEqualTo(jsonObject("""{"body": "yes"}"""))
    }

    @Test
    fun `nothing says who sent the original`() {
        val bridged = """
            {
                "body": "hi",
                "com.beeper.per_message_profile": {"id": "carol", "displayname": "Carol"},
                "m.per_message_profile": {"id": "carol", "displayname": "Carol"},
                "fi.mau.double_puppet_source": "mautrix-discord"
            }
        """.trimIndent()
        assertThat(ForwardedContent.fields(jsonObject(bridged))).isEqualTo(jsonObject("""{"body": "hi"}"""))
    }

    @Test
    fun `beside its caption a file keeps its other fields`() {
        val video = """{"filename": "a.mp4", "m.circle": true, "format": "org.matrix.custom.html", "formatted_body": "<b>old</b>", "m.mentions": {}}"""
        assertThat(ForwardedContent.fieldsBesideCaption(jsonObject(video))).isEqualTo(jsonObject("""{"filename": "a.mp4", "m.circle": true}"""))
    }
}
