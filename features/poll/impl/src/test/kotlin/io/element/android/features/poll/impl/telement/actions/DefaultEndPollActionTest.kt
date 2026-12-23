/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.poll.impl.telement.actions

import android.os.Build
import com.google.common.truth.Truth.assertThat
import io.element.android.features.poll.impl.aPollTimelineItems
import io.element.android.features.poll.impl.actions.DefaultEndPollAction
import io.element.android.features.poll.impl.anOngoingPollContent
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.poll.PollAnswer
import io.element.android.libraries.matrix.api.sync.SyncState
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.A_THREAD_ID
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.A_USER_ID_2
import io.element.android.libraries.matrix.test.A_USER_ID_3
import io.element.android.libraries.matrix.test.sync.FakeSyncService
import io.element.android.libraries.matrix.test.timeline.FakeTimeline
import io.element.android.services.toolbox.impl.strings.AndroidStringProvider
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

class DefaultEndPollActionTest : RobolectricTest() {
    @Test
    fun `the answer with the most votes is named`() = runTest {
        val text = textThatEnds("2" to persistentListOf(A_USER_ID, A_USER_ID_2), "1" to persistentListOf(A_USER_ID_3))
        assertThat(text).isEqualTo("The poll has ended. Top answer: No")
    }

    @Test
    fun `tied answers are listed in the poll's order`() = runTest {
        val text = textThatEnds("3" to persistentListOf(A_USER_ID), "1" to persistentListOf(A_USER_ID_2))
        assertThat(text).isEqualTo("The poll has ended. Top answer: Yes and Maybe")
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.N])
    fun `tied answers are listed with commas before Android 8`() = runTest {
        val text = textThatEnds("3" to persistentListOf(A_USER_ID), "1" to persistentListOf(A_USER_ID_2))
        assertThat(text).isEqualTo("The poll has ended. Top answer: Yes, Maybe")
    }

    @Test
    fun `a poll without votes has no top answer`() = runTest {
        assertThat(textThatEnds()).isEqualTo("The poll has ended. No votes were cast.")
        assertThat(textThatEnds("1" to persistentListOf())).isEqualTo("The poll has ended. No votes were cast.")
    }

    @Test
    fun `where some votes may be missing, no answer is named`() = runTest {
        val modes = listOf(Timeline.Mode.FocusedOnEvent(AN_EVENT_ID), Timeline.Mode.Thread(A_THREAD_ID), Timeline.Mode.PinnedEvents)
        modes.forEach { mode ->
            assertThat(textThatEnds("1" to persistentListOf(A_USER_ID), mode = mode)).isEqualTo("The poll has ended.")
            assertThat(textThatEnds(mode = mode)).isEqualTo("The poll has ended.")
        }
    }

    @Test
    fun `offline, when newer votes are unknown, no answer is named`() = runTest {
        assertThat(textThatEnds("1" to persistentListOf(A_USER_ID), syncState = SyncState.Offline)).isEqualTo("The poll has ended.")
        assertThat(textThatEnds(syncState = SyncState.Offline)).isEqualTo("The poll has ended.")
    }

    @Test
    fun `a poll that isn't in the timeline ends without naming an answer`() = runTest {
        assertThat(textThatEnds("1" to persistentListOf(A_USER_ID), pollStartId = AN_EVENT_ID_2)).isEqualTo("The poll has ended.")
    }

    private suspend fun textThatEnds(
        vararg votes: Pair<String, ImmutableList<UserId>>,
        mode: Timeline.Mode = Timeline.Mode.Live,
        pollStartId: EventId = AN_EVENT_ID,
        syncState: SyncState = SyncState.Running,
    ): String? {
        val poll = anOngoingPollContent().copy(
            answers = persistentListOf(PollAnswer("1", "Yes"), PollAnswer("2", "No"), PollAnswer("3", "Maybe")),
            votes = persistentMapOf(*votes),
        )
        var endedPoll: EventId? = null
        var endText: String? = null
        val timeline = FakeTimeline(timelineItems = aPollTimelineItems(mapOf(AN_EVENT_ID to poll)), mode = mode).apply {
            endPollLambda = { endedPollId, text ->
                endedPoll = endedPollId
                endText = text
                Result.success(Unit)
            }
        }
        val action = DefaultEndPollAction(
            stringProvider = AndroidStringProvider(RuntimeEnvironment.getApplication().resources),
            syncService = FakeSyncService(syncState),
        )
        assertThat(action.execute(timeline, pollStartId).isSuccess).isTrue()
        assertThat(endedPoll).isEqualTo(pollStartId)
        return endText
    }
}
