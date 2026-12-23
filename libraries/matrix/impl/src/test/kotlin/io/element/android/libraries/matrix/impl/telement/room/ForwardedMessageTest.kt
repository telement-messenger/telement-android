/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.room

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustVideoMessageContent
import io.element.android.libraries.matrix.impl.fixtures.factories.anEventTimelineItemDebugInfo
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiLazyTimelineItemProvider
import io.element.android.libraries.matrix.test.A_USER_ID
import org.junit.Test
import org.matrix.rustcomponents.sdk.FormattedBody
import org.matrix.rustcomponents.sdk.Mentions
import org.matrix.rustcomponents.sdk.MessageContent
import org.matrix.rustcomponents.sdk.MessageFormat
import org.matrix.rustcomponents.sdk.MessageType
import org.matrix.rustcomponents.sdk.TextMessageContent

class ForwardedMessageTest {
    @Test
    fun `a forwarded message mentions whom its text names, but not the user who forwards it`() {
        val text = aText("Hi Bob and me, @room", html = "Hi ${linkTo(BOB)} and ${linkTo(A_USER_ID.value)}, @room")
        assertThat(text.forwardedMentions(A_USER_ID)).isEqualTo(Mentions(listOf(BOB), true))
    }

    @Test
    fun `a quoted sender the text doesn't name isn't mentioned`() {
        val reply = aText("yes", html = null).copy(mentions = Mentions(listOf(BOB), false))
        assertThat(reply.forwardedMentions(A_USER_ID)).isEqualTo(Mentions(emptyList(), false))
    }

    @Test
    fun `a caption mentions whom it names`() {
        val video = aVideo(caption = "Bob", html = linkTo(BOB))
        assertThat(video.forwardedMentions(A_USER_ID)).isEqualTo(Mentions(listOf(BOB), false))
    }

    @Test
    fun `an edited message goes with the fields of its latest edit`() {
        val edit = """
            {
                "content": {
                    "body": "* new",
                    "m.new_content": {"body": "new", "m.mentions": {}, "com.example.field": 1},
                    "m.relates_to": {"rel_type": "m.replace"}
                }
            }
        """.trimIndent()
        val event = FakeFfiLazyTimelineItemProvider(debugInfo = anEventTimelineItemDebugInfo(latestEditJson = edit), latestJsonResult = { edit })
        assertThat(aText("new").copy(isEdited = true).forwardedFields(event)).isEqualTo("""{"body":"new","com.example.field":1}""")
    }

    @Test
    fun `a text whose edit isn't sent yet goes without anything of the old one`() {
        val original = """{"content": {"body": "1234", "format": "org.matrix.custom.html", "formatted_body": "<b>1234</b>"}}"""
        val edited = aText("secret").copy(isEdited = true)
        assertThat(edited.forwardedFields(anEventWithOriginal(original))).isNull()
        assertThat(edited.forwardedMentions(A_USER_ID)).isEqualTo(Mentions(emptyList(), false))
    }

    @Test
    fun `a video note whose caption's edit isn't sent yet keeps its other fields`() {
        val original = """{"content": {"m.circle": true, "body": "old", "format": "org.matrix.custom.html", "formatted_body": "<b>old</b>"}}"""
        val edited = aVideo(caption = "new").copy(isEdited = true)
        assertThat(edited.forwardedFields(anEventWithOriginal(original))).isEqualTo("""{"m.circle":true,"body":"old"}""")
    }

    @Test
    fun `a message without JSON goes with what the SDK reads`() {
        assertThat(aText("hi").forwardedFields(FakeFfiLazyTimelineItemProvider())).isNull()
    }

    private fun anEventWithOriginal(json: String) = FakeFfiLazyTimelineItemProvider(
        debugInfo = anEventTimelineItemDebugInfo(originalJson = json),
        latestJsonResult = { json },
    )

    private fun aText(body: String, html: String? = null) = aMessage(MessageType.Text(TextMessageContent(body, html?.let(::anHtmlBody))))

    private fun aVideo(caption: String, html: String? = null) = aMessage(
        MessageType.Video(aRustVideoMessageContent().copy(caption = caption, formattedCaption = html?.let(::anHtmlBody)))
    )

    private fun aMessage(messageType: MessageType) = MessageContent(msgType = messageType, body = "body", isEdited = false, mentions = null)

    private fun anHtmlBody(html: String) = FormattedBody(format = MessageFormat.Html, body = html)

    private fun linkTo(userId: String) = "<a href='https://matrix.to/#/$userId'>user</a>"
}

private const val BOB = "@bob:example.org"
