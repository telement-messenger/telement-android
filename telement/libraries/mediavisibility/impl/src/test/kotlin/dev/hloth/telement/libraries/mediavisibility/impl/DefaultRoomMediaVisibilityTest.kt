/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.mediavisibility.impl

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.mediavisibility.api.MediaVisibility
import dev.hloth.telement.libraries.mediavisibility.api.MessageMediaChoiceStore
import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaChoice
import dev.hloth.telement.libraries.mediavisibility.test.FakeMessageMediaChoiceStore
import dev.hloth.telement.libraries.mediavisibility.test.FakeRoomMediaChoiceStore
import io.element.android.libraries.matrix.api.media.MediaPreviewConfig
import io.element.android.libraries.matrix.api.media.MediaPreviewValue
import io.element.android.libraries.matrix.api.room.join.JoinRule
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.media.FakeMediaPreviewService
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultRoomMediaVisibilityTest {
    private val store = FakeRoomMediaChoiceStore(defaultChoice = RoomMediaChoice.Unknown)
    private val accountConfig = MutableStateFlow(MediaPreviewConfig.DEFAULT)
    private val hidden = MediaVisibility(showsByDefault = false)
    private val shown = MediaVisibility(showsByDefault = true)

    @Test
    fun `media stay hidden until the room's choice is known, though the account shows them`() = runTest {
        createVisibility().visibility.test {
            assertThat(awaitItem()).isEqualTo(hidden)
            runCurrent()
            expectNoEvents()

            store.givenChoice(A_ROOM_ID, RoomMediaChoice.SameAsAccount)
            assertThat(awaitItem()).isEqualTo(shown)
        }
    }

    @Test
    fun `the account's choice counts while the chat is open`() = runTest {
        store.givenChoice(A_ROOM_ID, RoomMediaChoice.SameAsAccount)
        createVisibility().visibility.test {
            assertThat(awaitItem()).isEqualTo(hidden)
            assertThat(awaitItem()).isEqualTo(shown)

            givenAccountValue(MediaPreviewValue.Off)
            assertThat(awaitItem()).isEqualTo(hidden)
        }
    }

    @Test
    fun `the room's own choice counts over the account's`() = runTest {
        givenAccountValue(MediaPreviewValue.Off)
        store.givenChoice(A_ROOM_ID, RoomMediaChoice.Own(MediaPreviewValue.On))
        createVisibility().visibility.test {
            assertThat(awaitItem()).isEqualTo(hidden)
            assertThat(awaitItem()).isEqualTo(shown)

            givenAccountValue(MediaPreviewValue.On)
            store.givenChoice(A_ROOM_ID, RoomMediaChoice.Own(MediaPreviewValue.Off))
            assertThat(awaitItem()).isEqualTo(hidden)
        }
    }

    @Test
    fun `a room that becomes public hides what shows only in private rooms`() = runTest {
        store.givenChoice(A_ROOM_ID, RoomMediaChoice.Own(MediaPreviewValue.Private))
        val room = createRoom(JoinRule.Invite)
        createVisibility(room).visibility.test {
            assertThat(awaitItem()).isEqualTo(hidden)
            assertThat(awaitItem()).isEqualTo(shown)

            room.givenRoomInfo(aRoomInfo(joinRule = JoinRule.Public))
            assertThat(awaitItem()).isEqualTo(hidden)
        }
    }

    @Test
    fun `a chat that comes back starts with the choice made while another screen covered it`() = runTest {
        store.givenChoice(A_ROOM_ID, RoomMediaChoice.SameAsAccount)
        val visibility = createVisibility().visibility
        assertThat(visibility.first { it.showsByDefault }).isEqualTo(shown)

        advanceTimeBy(10.seconds)
        store.givenChoice(A_ROOM_ID, RoomMediaChoice.Own(MediaPreviewValue.Off))
        runCurrent()

        assertThat(visibility.value).isEqualTo(hidden)
    }

    @Test
    fun `a choice for a message counts at once`() = runTest {
        createVisibility().run {
            visibility.test {
                assertThat(awaitItem()).isEqualTo(hidden)
                setShown(AN_EVENT_ID, true)
                assertThat(awaitItem()).isEqualTo(MediaVisibility(showsByDefault = false, messageChoices = persistentMapOf(AN_EVENT_ID to true)))
            }
        }
    }

    @Test
    fun `everything stays hidden until the choices for messages are read`() = runTest {
        store.givenChoice(A_ROOM_ID, RoomMediaChoice.SameAsAccount)
        val messageMediaChoiceStore = FakeMessageMediaChoiceStore(initialChoices = null)
        createVisibility(messageMediaChoiceStore = messageMediaChoiceStore).visibility.test {
            assertThat(awaitItem()).isEqualTo(MediaVisibility(showsByDefault = false, messageChoices = null))
            assertThat(awaitItem()).isEqualTo(MediaVisibility(showsByDefault = true, messageChoices = null))

            messageMediaChoiceStore.choices.value = persistentMapOf(AN_EVENT_ID to false)
            assertThat(awaitItem()).isEqualTo(MediaVisibility(showsByDefault = true, messageChoices = persistentMapOf(AN_EVENT_ID to false)))
        }
    }

    private fun givenAccountValue(value: MediaPreviewValue) {
        accountConfig.value = MediaPreviewConfig(mediaPreviewValue = value, hideInviteAvatar = false)
    }

    private fun TestScope.createRoom(joinRule: JoinRule) = FakeBaseRoom(
        roomId = A_ROOM_ID,
        initialRoomInfo = aRoomInfo(joinRule = joinRule),
        roomCoroutineScope = backgroundScope,
    )

    private fun TestScope.createVisibility(
        room: FakeBaseRoom = createRoom(JoinRule.Public),
        messageMediaChoiceStore: MessageMediaChoiceStore = FakeMessageMediaChoiceStore(),
    ) = DefaultRoomMediaVisibility(
        room = room,
        roomMediaChoiceStore = store,
        mediaPreviewService = FakeMediaPreviewService(mediaPreviewConfigFlow = accountConfig),
        messageMediaChoiceStore = messageMediaChoiceStore,
    )
}
