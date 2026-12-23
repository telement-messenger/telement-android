/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.eventnames.EventShortName
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.timeline.item.event.AudioMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.EmoteMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.FileMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.FormattedBody
import io.element.android.libraries.matrix.api.timeline.item.event.GalleryMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.ImageMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.LocationMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.MessageFormat
import io.element.android.libraries.matrix.api.timeline.item.event.MessageType
import io.element.android.libraries.matrix.api.timeline.item.event.NoticeMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.OtherMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.TextMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.VideoMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.VoiceMessageType
import io.element.android.libraries.matrix.test.permalink.FakePermalinkParser
import io.element.android.services.toolbox.impl.strings.AndroidStringProvider
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test
import org.robolectric.RuntimeEnvironment

class NotificationTextTest : RobolectricTest() {
    private val source = MediaSource("mxc://example.org/file")

    @Test
    fun `a location is shared, without the sender's name`() {
        val location = LocationMessageType("Location was shared at geo:1,2", "geo:1,2", null, null)
        assertThat(textOf(location, """{"msgtype": "m.location", "body": "Location was shared at geo:1,2"}""")).isEqualTo("Shared their location")
    }

    @Test
    fun `an emote is its text, without the sender's name`() {
        assertThat(textOf(EmoteMessageType("waves", null), """{"msgtype": "m.emote", "body": "waves"}""")).isEqualTo("waves")
    }

    @Test
    fun `an audio file is its caption, else its file name, and a voice message is named as such`() {
        val audio = AudioMessageType("song.mp3", null, null, source, null)
        assertThat(textOf(audio, """{"msgtype": "m.audio", "body": "song.mp3"}""")).isEqualTo("song.mp3")
        assertThat(textOf(audio.copy(caption = "Listen"), """{"msgtype": "m.audio", "body": "Listen", "filename": "song.mp3"}""")).isEqualTo("Listen")
        val voice = VoiceMessageType("Voice message.ogg", null, null, source, null, null)
        assertThat(textOf(voice, """{"msgtype": "m.audio", "body": "Voice message.ogg", "org.matrix.msc3245.voice": {}}""")).isEqualTo("Voice message")
        // The SDK reads a legacy voice message as an audio file
        assertThat(textOf(audio, """{"msgtype": "m.audio", "body": "song.mp3", "org.matrix.msc2516.voice": {}}""")).isEqualTo("Voice message")
    }

    @Test
    fun `a picture that shows leaves out its file name but not its caption`() {
        val image = ImageMessageType("a.png", null, null, source, null)
        assertThat(textOf(image, """{"msgtype": "m.image", "body": "a.png"}""", showsPicture = true)).isNull()
        assertThat(textOf(image, """{"msgtype": "m.image", "body": "a.png"}""")).isEqualTo("a.png")
        val captioned = image.copy(caption = "Look")
        assertThat(textOf(captioned, """{"msgtype": "m.image", "body": "Look", "filename": "a.png"}""", showsPicture = true)).isEqualTo("Look")
    }

    @Test
    fun `a spoiler is hidden in every kind of message`() {
        val html = "He <span data-mx-spoiler>dies</span>"
        val sdkHtml = FormattedBody(MessageFormat.HTML, html)
        val messages: Map<String, MessageType> = mapOf(
            "m.text" to TextMessageType("He dies", sdkHtml),
            "m.notice" to NoticeMessageType("He dies", sdkHtml),
            "m.emote" to EmoteMessageType("He dies", sdkHtml),
            "m.image" to ImageMessageType("a.png", "He dies", sdkHtml, source, null),
            "m.video" to VideoMessageType("a.mp4", "He dies", sdkHtml, source, null),
            "m.audio" to AudioMessageType("a.mp3", "He dies", sdkHtml, source, null),
            "m.file" to FileMessageType("a.txt", "He dies", sdkHtml, source, null),
            "dm.filament.gallery" to GalleryMessageType("He dies", sdkHtml, emptyList()),
            // The SDK gives a message of an unknown type without its HTML
            "org.example.custom" to OtherMessageType("org.example.custom", "He dies"),
        )
        messages.forEach { (type, message) ->
            val content = """{"msgtype": "$type", "body": "He dies", "filename": "a", "format": "org.matrix.custom.html", "formatted_body": "$html"}"""
            assertThat(textOf(message, content)).isEqualTo("He [Spoiler]")
            assertThat(textOf(message, content, showsPicture = true)).isEqualTo("He [Spoiler]")
        }
    }

    @Test
    fun `a spoiler is hidden when the event's JSON can't be read`() {
        val html = FormattedBody(MessageFormat.HTML, "He <span data-mx-spoiler>dies</span>")
        assertThat(textOf(NoticeMessageType("He dies", html), rawContent = null)).isEqualTo("He [Spoiler]")
        assertThat(textOf(FileMessageType("a.txt", "He dies", html, source, null), rawContent = null)).isEqualTo("He [Spoiler]")
    }

    @Test
    fun `a spoiler the SDK's sanitizer shows is hidden`() {
        val sanitized = FormattedBody(MessageFormat.HTML, "<p>He dies</p>")
        val content = """{"msgtype": "m.text", "body": "He dies", "formatted_body": "<p data-mx-spoiler>He dies</p>"}"""
        assertThat(textOf(TextMessageType("He dies", sanitized), content)).isEqualTo("[Spoiler]")
    }

    @Test
    fun `an edit's spoiler is hidden in its fallback`() {
        val content = $$"""
            {
                "msgtype": "m.text",
                "body": "* He dies",
                "formatted_body": "* He <span data-mx-spoiler>dies</span>",
                "m.new_content": {"msgtype": "m.text", "body": "He dies", "formatted_body": "He <span data-mx-spoiler>dies</span>"},
                "m.relates_to": {"rel_type": "m.replace", "event_id": "$original"}
            }
        """.trimIndent()
        assertThat(textOf(TextMessageType("* He dies", null), content)).isEqualTo("* He [Spoiler]")
    }

    @Test
    fun `a message without text in its HTML is its plain text`() {
        val content = """{"msgtype": "m.text", "body": "Hello", "formatted_body": "<p> </p>"}"""
        assertThat(textOf(TextMessageType("Hello", null), content)).isEqualTo("Hello")
    }

    @Test
    fun `a reply loses the fallback for older clients, in a thread too`() {
        val body = "> <@alice:example.org> Shall we?\n\nYes"
        val reply = $$""""m.relates_to": {"m.in_reply_to": {"event_id": "$quoted"}}"""
        val threadReply = $$""""m.relates_to": {"rel_type": "m.thread", "event_id": "$root", "m.in_reply_to": {"event_id": "$quoted"}}"""
        for (relation in listOf(reply, threadReply)) {
            val content = """{"msgtype": "m.text", "body": "> <@alice:example.org> Shall we?\n\nYes", $relation}"""
            assertThat(textOf(TextMessageType(body, null), content)).isEqualTo("Yes")
        }
        val html = """"formatted_body": "<mx-reply><blockquote>Shall we?</blockquote></mx-reply><b>Yes</b>""""
        assertThat(textOf(TextMessageType(body, null), """{"msgtype": "m.text", "body": "Yes", $html, $reply}""")).isEqualTo("Yes")
    }

    @Test
    fun `a quote in a message that isn't a reply is kept`() {
        val body = "> <@alice:example.org> Shall we?\n\nShe asked me that"
        val content = """{"msgtype": "m.text", "body": "> <@alice:example.org> Shall we?\n\nShe asked me that"}"""
        assertThat(textOf(TextMessageType(body, null), content)).isEqualTo(body)
    }

    @Test
    fun `a message whose JSON can't be read may be a reply, so its fallback goes`() {
        assertThat(textOf(TextMessageType("> <@alice:example.org> Shall we?\n\nYes", null), rawContent = null)).isEqualTo("Yes")
    }

    private fun textOf(messageType: MessageType, rawContent: String?, showsPicture: Boolean = false): String? {
        val stringProvider = AndroidStringProvider(RuntimeEnvironment.getApplication().resources)
        val notificationText = NotificationText(
            stringProvider = stringProvider,
            permalinkParser = FakePermalinkParser(),
            eventShortName = EventShortName(stringProvider),
        )
        return notificationText.ofMessage(
            messageType = messageType,
            rawEvent = rawContent?.let { """{"type": "m.room.message", "content": $it}""" },
            showsPicture = showsPicture,
        )
    }
}
