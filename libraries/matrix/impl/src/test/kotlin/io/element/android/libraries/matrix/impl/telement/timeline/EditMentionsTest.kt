/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.timeline

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.IntentionalMention
import io.element.android.libraries.matrix.api.timeline.item.TimelineItemDebugInfo
import io.element.android.libraries.matrix.api.timeline.item.event.InReplyTo
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.A_USER_ID_2
import io.element.android.libraries.matrix.test.A_USER_ID_3
import io.element.android.libraries.matrix.test.timeline.aMessageContent
import io.element.android.libraries.matrix.test.timeline.aProfileDetails
import io.element.android.libraries.matrix.test.timeline.anEventTimelineItem
import io.element.android.tests.testutils.lambda.lambdaError
import org.junit.Test

class EditMentionsTest {
    private val pill = IntentionalMention.User(A_USER_ID_3)
    private val quotedSender = IntentionalMention.User(A_USER_ID_2)

    @Test
    fun `an edited reply mentions the quoted sender beside the composer's mentions`() {
        val reply = aMessage(aReadyReplyTo(A_USER_ID_2))
        assertThat(emptyList<IntentionalMention>().withQuotedSender(reply, A_USER_ID)).containsExactly(quotedSender)
        assertThat(listOf(pill, IntentionalMention.Room).withQuotedSender(reply, A_USER_ID)).containsExactly(pill, IntentionalMention.Room, quotedSender)
    }

    @Test
    fun `the quoted sender is mentioned once when the text mentions them too`() {
        val reply = aMessage(aReadyReplyTo(A_USER_ID_2))
        assertThat(listOf(quotedSender).withQuotedSender(reply, A_USER_ID)).containsExactly(quotedSender)
    }

    @Test
    fun `a message that quotes nobody or the user keeps the composer's mentions`() {
        assertThat(listOf(pill).withQuotedSender(aMessage(inReplyTo = null), A_USER_ID)).containsExactly(pill)
        assertThat(listOf(pill).withQuotedSender(aMessage(aReadyReplyTo(A_USER_ID)), A_USER_ID)).containsExactly(pill)
    }

    @Test
    fun `a quote that isn't loaded is known by the reply's own mentions`() {
        val json = """{"content": {"body": "yes", "m.mentions": {"user_ids": ["${A_USER_ID_2.value}", "${A_USER_ID.value}", "not a user"]}}}"""
        val quotes = listOf(InReplyTo.NotLoaded(AN_EVENT_ID), InReplyTo.Pending(AN_EVENT_ID), InReplyTo.Error(AN_EVENT_ID, "error"))
        quotes.forEach { quote ->
            val reply = aMessage(quote, TimelineItemDebugInfo(model = "", originalJson = json, latestEditedJson = null))
            assertThat(listOf(pill).withQuotedSender(reply, A_USER_ID)).containsExactly(pill, quotedSender)
        }
    }

    @Test
    fun `an earlier edit's mentions count, and without any JSON the composer's stay alone`() {
        val original = """{"content": {"body": "yes"}}"""
        val edit = """
            {
                "content": {
                    "body": "* yes!",
                    "m.mentions": {},
                    "m.new_content": {"body": "yes!", "m.mentions": {"user_ids": ["${A_USER_ID_2.value}"]}},
                    "m.relates_to": {"rel_type": "m.replace"}
                }
            }
        """.trimIndent()
        val edited = aMessage(InReplyTo.NotLoaded(AN_EVENT_ID), TimelineItemDebugInfo(model = "", originalJson = original, latestEditedJson = edit))
        assertThat(listOf(pill).withQuotedSender(edited, A_USER_ID)).containsExactly(pill, quotedSender)
        val local = aMessage(InReplyTo.NotLoaded(AN_EVENT_ID), TimelineItemDebugInfo(model = "", originalJson = null, latestEditedJson = null))
        assertThat(listOf(pill).withQuotedSender(local, A_USER_ID)).containsExactly(pill)
    }

    private fun aMessage(inReplyTo: InReplyTo?, debugInfo: TimelineItemDebugInfo? = null) = anEventTimelineItem(
        content = aMessageContent(inReplyTo = inReplyTo),
        debugInfoProvider = { debugInfo ?: lambdaError() },
    )

    private fun aReadyReplyTo(sender: UserId) = InReplyTo.Ready(
        eventId = AN_EVENT_ID,
        content = aMessageContent(),
        senderId = sender,
        senderProfile = aProfileDetails(),
    )
}
