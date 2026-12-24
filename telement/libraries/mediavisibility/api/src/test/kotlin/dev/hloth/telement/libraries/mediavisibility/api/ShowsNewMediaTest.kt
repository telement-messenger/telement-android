/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.mediavisibility.api

import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.mediavisibility.test.FakeRoomMediaChoiceStore
import io.element.android.libraries.matrix.api.media.MediaPreviewValue
import io.element.android.libraries.matrix.api.room.join.JoinRule
import io.element.android.libraries.matrix.test.A_ROOM_ID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Test

private val ON = RoomMediaChoice.Own(MediaPreviewValue.On)
private val OFF = RoomMediaChoice.Own(MediaPreviewValue.Off)

@OptIn(ExperimentalCoroutinesApi::class)
class ShowsNewMediaTest {
    @Test
    fun `an unknown choice is asked for`() = runTest {
        for ((answer, isShown) in listOf(RoomMediaChoice.SameAsAccount to true, ON to true, OFF to false)) {
            val store = createStore(known = RoomMediaChoice.Unknown, answer = answer)
            assertThat(store.showsNewMedia(A_ROOM_ID, MediaPreviewValue.On, JoinRule.Public)).isEqualTo(isShown)
            assertThat(store.refreshedRooms).containsExactly(A_ROOM_ID)
        }
    }

    @Test
    fun `a choice made elsewhere is honored`() = runTest {
        val store = createStore(known = RoomMediaChoice.SameAsAccount, answer = OFF)
        assertThat(store.showsNewMedia(A_ROOM_ID, MediaPreviewValue.On, JoinRule.Invite)).isFalse()
    }

    @Test
    fun `what is known to hide takes no request`() = runTest {
        val store = createStore(known = OFF, answer = ON)
        assertThat(store.showsNewMedia(A_ROOM_ID, MediaPreviewValue.On, JoinRule.Invite)).isFalse()
        store.givenChoice(A_ROOM_ID, RoomMediaChoice.SameAsAccount)
        assertThat(store.showsNewMedia(A_ROOM_ID, MediaPreviewValue.Private, JoinRule.Public)).isFalse()
        assertThat(store.showsNewMedia(A_ROOM_ID, MediaPreviewValue.Private, joinRule = null)).isFalse()
        store.givenChoice(A_ROOM_ID, ON)
        assertThat(store.showsNewMedia(A_ROOM_ID, accountValue = null, JoinRule.Invite)).isFalse()
        assertThat(store.refreshedRooms).isEmpty()
    }

    @Test
    fun `without an answer what is known counts, and unknown hides`() = runTest {
        for ((known, isShown) in listOf(RoomMediaChoice.Unknown to false, RoomMediaChoice.SameAsAccount to true, ON to true)) {
            val offline = createStore(known, answer = null)
            assertThat(offline.showsNewMedia(A_ROOM_ID, MediaPreviewValue.On, JoinRule.Public)).isEqualTo(isShown)
        }
    }

    @Test
    fun `a notification waits no longer than 5 seconds`() = runTest {
        val store = FakeRoomMediaChoiceStore(defaultChoice = RoomMediaChoice.Unknown, onRefresh = { awaitCancellation() })
        assertThat(store.showsNewMedia(A_ROOM_ID, MediaPreviewValue.On, JoinRule.Invite)).isFalse()
        assertThat(currentTime).isEqualTo(5_000L)
    }

    private fun createStore(known: RoomMediaChoice, answer: RoomMediaChoice?) = FakeRoomMediaChoiceStore(
        defaultChoice = known,
        onRefresh = { roomId ->
            answer?.let { Result.success(givenChoice(roomId, it)) } ?: Result.failure(IllegalStateException("Offline"))
        },
    )
}
