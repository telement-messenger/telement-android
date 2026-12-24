/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telement.reactions

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.emoji.api.recentemojis.AddRecentEmoji
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.event.EventReaction
import io.element.android.libraries.matrix.api.timeline.item.event.ReactionSender
import io.element.android.libraries.matrix.api.timeline.item.event.toEventOrTransactionId
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.A_TRANSACTION_ID
import io.element.android.libraries.matrix.test.A_UNIQUE_ID
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.A_USER_ID_2
import io.element.android.libraries.matrix.test.timeline.FakeTimeline
import io.element.android.libraries.matrix.test.timeline.anEventTimelineItem
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

// Written as code points, as U+FE0F can't be seen
private const val BARE_HEART = "\u2764"
private const val HEART = "\u2764\uFE0F"
private const val LIGHT_THUMBS_UP = "\uD83D\uDC4D\uD83C\uDFFB"
private const val DARK_THUMBS_UP = "\uD83D\uDC4D\uD83C\uDFFF"

class ChooseReactionTest {
    private val toggled = mutableListOf<String>()
    private val counted = mutableListOf<String>()

    @Test
    fun `a new reaction is added as it was chosen, and counts`() = runTest {
        choose(HEART, reactions = emptyMap())

        assertThat(toggled).containsExactly(HEART)
        assertThat(counted).containsExactly(HEART)
    }

    @Test
    fun `other people's reaction in another form isn't the user's`() = runTest {
        choose(HEART, reactions = mapOf(BARE_HEART to A_USER_ID_2))

        assertThat(toggled).containsExactly(HEART)
        assertThat(counted).containsExactly(HEART)
    }

    @Test
    fun `the user's own reaction goes, whichever form it has, and doesn't count`() = runTest {
        choose(HEART, reactions = mapOf(BARE_HEART to A_USER_ID))

        assertThat(toggled).containsExactly(BARE_HEART)
        assertThat(counted).isEmpty()
    }

    @Test
    fun `both forms of the user's own reaction go`() = runTest {
        choose(HEART, reactions = mapOf(HEART to A_USER_ID, BARE_HEART to A_USER_ID))

        assertThat(toggled).containsExactly(HEART, BARE_HEART)
        assertThat(counted).isEmpty()
    }

    @Test
    fun `another skin tone is another emoji`() = runTest {
        choose(DARK_THUMBS_UP, reactions = mapOf(LIGHT_THUMBS_UP to A_USER_ID))

        assertThat(toggled).containsExactly(DARK_THUMBS_UP)
        assertThat(counted).containsExactly(DARK_THUMBS_UP)
    }

    @Test
    fun `a message that is still being sent has its reactions too`() = runTest {
        val timeline = aTimeline(mapOf(BARE_HEART to A_USER_ID))

        timeline.chooseReaction(HEART, A_TRANSACTION_ID.toEventOrTransactionId(), A_USER_ID, addRecentEmoji)

        assertThat(toggled).containsExactly(BARE_HEART)
    }

    @Test
    fun `a message that isn't in the timeline any more gets the chosen emoji`() = runTest {
        val timeline = aTimeline(mapOf(BARE_HEART to A_USER_ID))

        timeline.chooseReaction(HEART, AN_EVENT_ID_2.toEventOrTransactionId(), A_USER_ID, addRecentEmoji)

        assertThat(toggled).containsExactly(HEART)
    }

    @Test
    fun `a failure doesn't count and doesn't keep the other form`() = runTest {
        val timeline = aTimeline(mapOf(HEART to A_USER_ID, BARE_HEART to A_USER_ID)).apply {
            toggleReactionLambda = { key, _ ->
                toggled += key
                Result.failure(Exception())
            }
        }

        timeline.chooseReaction(HEART, AN_EVENT_ID.toEventOrTransactionId(), A_USER_ID, addRecentEmoji)

        assertThat(toggled).containsExactly(HEART, BARE_HEART)
        assertThat(counted).isEmpty()
    }

    private val addRecentEmoji = AddRecentEmoji { emoji ->
        counted += emoji
        Result.success(Unit)
    }

    private suspend fun choose(emoji: String, reactions: Map<String, UserId>) {
        aTimeline(reactions).chooseReaction(emoji, AN_EVENT_ID.toEventOrTransactionId(), A_USER_ID, addRecentEmoji)
    }

    /** A timeline with one message, whose reactions are given with who sent them. */
    private fun aTimeline(reactions: Map<String, UserId>): FakeTimeline {
        val eventReactions = reactions.map { (key, senderId) ->
            EventReaction(key = key, senders = persistentListOf(ReactionSender(senderId = senderId, timestamp = 0)))
        }
        val event = anEventTimelineItem(
            eventId = AN_EVENT_ID,
            transactionId = A_TRANSACTION_ID,
            reactions = eventReactions.toImmutableList(),
        )
        return FakeTimeline(timelineItems = MutableStateFlow(listOf(MatrixTimelineItem.Event(A_UNIQUE_ID, event)))).apply {
            toggleReactionLambda = { key, _ ->
                toggled += key
                Result.success(reactions[key] != A_USER_ID)
            }
        }
    }
}
