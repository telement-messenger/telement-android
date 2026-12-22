/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.messages.telement

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.timeline.item.event.EmoteMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.InReplyTo
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.MessageType
import io.element.android.libraries.matrix.api.timeline.item.event.NoticeMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.TextMessageType
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.permalink.FakePermalinkParser
import io.element.android.libraries.matrix.test.timeline.aProfileDetails
import io.element.android.libraries.matrix.ui.messages.reply.InReplyToDetails
import io.element.android.libraries.matrix.ui.messages.reply.map
import io.element.android.libraries.matrix.ui.messages.toPlainText
import org.junit.Test

class PlainReplyFallbackTest {
    @Test
    fun `a body without a reply fallback is kept`() {
        assertThat(PlainReplyFallback.remove("No reply here\nJust a simple message")).isEqualTo("No reply here\nJust a simple message")
        assertThat(PlainReplyFallback.remove("\n> Not on first line")).isEqualTo("\n> Not on first line")
    }

    @Test
    fun `a reply fallback and the empty line after it are removed`() {
        assertThat(PlainReplyFallback.remove("> <@user:notareal.hs> Replied to on\n> two lines\n\n\nThis is my reply"))
            .isEqualTo("\nThis is my reply")
        assertThat(PlainReplyFallback.remove("> <@user:notareal.hs> Previous message\n\n> New quote")).isEqualTo("> New quote")
    }

    @Test
    fun `an emote's reply fallback is removed`() {
        assertThat(PlainReplyFallback.remove("> * <@user:notareal.hs> waves\n\nwaves back")).isEqualTo("waves back")
    }

    @Test
    fun `a quote that does not start with a sender's Matrix ID is kept`() {
        assertThat(PlainReplyFallback.remove("> To be or not to be\n\nThat is the question")).isEqualTo("> To be or not to be\n\nThat is the question")
        assertThat(PlainReplyFallback.remove("> <alice> hi\n> <bob> hello")).isEqualTo("> <alice> hi\n> <bob> hello")
        assertThat(PlainReplyFallback.remove("> <3 thanks\nSee you at 8")).isEqualTo("> <3 thanks\nSee you at 8")
    }

    @Test
    fun `a body of one line is kept, as removing it would leave nothing`() {
        assertThat(PlainReplyFallback.remove("> <@user:notareal.hs> Hello")).isEqualTo("> <@user:notareal.hs> Hello")
    }

    @Test
    fun `a body of quote lines only is kept, as removing them would leave nothing`() {
        assertThat(PlainReplyFallback.remove("> <@user:notareal.hs> Hello\n> there")).isEqualTo("> <@user:notareal.hs> Hello\n> there")
        assertThat(PlainReplyFallback.remove("> <@user:notareal.hs> Hello\n")).isEqualTo("> <@user:notareal.hs> Hello\n")
        assertThat(PlainReplyFallback.remove("> <@user:notareal.hs> Hello\n\n  \n")).isEqualTo("> <@user:notareal.hs> Hello\n\n  \n")
    }

    @Test
    fun `a long reply fallback is removed whole`() {
        val quoteLines = "> \n".repeat(16_000)
        assertThat(PlainReplyFallback.remove("> <@user:notareal.hs> Hello\n$quoteLines\nHi")).isEqualTo("Hi")
        assertThat(PlainReplyFallback.remove("> <@user:notareal.hs> Hello\n$quoteLines")).isEqualTo("> <@user:notareal.hs> Hello\n$quoteLines")
    }

    @Test
    fun `a text message's plain text without reply fallback has none`() {
        val text = TextMessageType(body = "> <@alice:example.org> Hello\n\nHi Alice", formatted = null)
        assertThat(text.toPlainTextWithoutReplyFallback(FakePermalinkParser())).isEqualTo("Hi Alice")
    }

    @Test
    fun `a text message's plain text keeps its body, which the SDK strips for replies in the timeline`() {
        val text = TextMessageType(body = "> <@alice:example.org> Hello\n\nHi Alice", formatted = null)
        assertThat(text.toPlainText(FakePermalinkParser())).isEqualTo("> <@alice:example.org> Hello\n\nHi Alice")
    }

    @Test
    fun `a quoted text message has no reply fallback`() {
        assertThat(aQuote(TextMessageType(body = "> <@alice:example.org> Hello\n\nHi Alice", formatted = null)).textContent).isEqualTo("Hi Alice")
    }

    @Test
    fun `a quoted emote or notice has no reply fallback`() {
        val emote = EmoteMessageType(body = "> * <@alice:example.org> waves\n\nwaves back", formatted = null)
        assertThat(aQuote(emote, body = emote.body).textContent).isEqualTo("waves back")
        val notice = NoticeMessageType(body = "> <@alice:example.org> Hello\n\nHi Alice", formatted = null)
        assertThat(aQuote(notice, body = notice.body).textContent).isEqualTo("Hi Alice")
    }

    @Test
    fun `a quoted message that is not a reply keeps its text`() {
        val chatLog = "> <alice> hi\n> <bob> hello"
        assertThat(aQuote(TextMessageType(body = chatLog, formatted = null)).textContent).isEqualTo(chatLog)
    }

    private fun aQuote(type: MessageType, body: String = "body"): InReplyToDetails.Ready {
        val inReplyTo = InReplyTo.Ready(
            eventId = AN_EVENT_ID,
            senderId = A_USER_ID,
            senderProfile = aProfileDetails(),
            content = MessageContent(body = body, inReplyTo = null, isEdited = false, threadInfo = null, type = type),
        )
        return inReplyTo.map(permalinkParser = FakePermalinkParser()) as InReplyToDetails.Ready
    }
}
