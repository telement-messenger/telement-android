/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.room

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiRoom
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.tests.testutils.lambda.lambdaRecorder
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.matrix.rustcomponents.sdk.RoomStateEvent
import uniffi.ruma_events.StateEventType

class ImagePackRoomTypesTest {
    private val sut = ImagePackRoomTypes()

    @Test
    fun `rooms of either image pack type are image pack rooms`() = runTest {
        assertThat(sut.check(aRoom(aRustRoomCreateEvent(roomType = "com.beeper.image_pack")))).isTrue()
        assertThat(sut.isImagePackRoom(A_ROOM_ID)).isTrue()
        assertThat(ImagePackRoomTypes().check(aRoom(aRustRoomCreateEvent(roomType = "m.image_pack")))).isTrue()
    }

    @Test
    fun `chats and spaces aren't image pack rooms`() = runTest {
        assertThat(sut.check(aRoom(aRustRoomCreateEvent(roomType = null)))).isFalse()
        assertThat(sut.isImagePackRoom(A_ROOM_ID)).isFalse()
        assertThat(ImagePackRoomTypes().check(aRoom(aRustRoomCreateEvent(roomType = "m.space")))).isFalse()
    }

    @Test
    fun `the stripped create event of an invite has no ID or time`() = runTest {
        val createEvent = aRustRoomCreateEvent(roomType = "com.beeper.image_pack", eventId = null, timestamp = null)
        assertThat(sut.check(aRoom(createEvent))).isTrue()
    }

    @Test
    fun `a room is read only once`() = runTest {
        val stateEvents = aStateEventsRecorder(roomType = "m.image_pack")
        val chatStateEvents = aStateEventsRecorder(roomType = null)
        repeat(2) {
            assertThat(sut.check(FakeFfiRoom(roomId = A_ROOM_ID, stateEventsLambda = stateEvents))).isTrue()
            assertThat(sut.check(FakeFfiRoom(roomId = A_ROOM_ID_2, stateEventsLambda = chatStateEvents))).isFalse()
        }
        stateEvents.assertions().isCalledOnce()
        chatStateEvents.assertions().isCalledOnce()
    }

    @Test
    fun `a room without its create event is an ordinary room and is read again`() = runTest {
        assertThat(sut.check(aRoom())).isFalse()
        assertThat(sut.check(aRoom(aRustRoomCreateEvent(roomType = "m.image_pack")))).isTrue()
    }

    @Test
    fun `a room whose state can't be read is an ordinary room and is read again`() = runTest {
        val room = FakeFfiRoom(roomId = A_ROOM_ID, stateEventsLambda = { throw IllegalStateException("The store is closed") })
        assertThat(sut.check(room)).isFalse()
        assertThat(sut.check(aRoom(aRustRoomCreateEvent(roomType = "m.image_pack")))).isTrue()
    }

    @Test
    fun `a create event that isn't JSON is an ordinary room's`() = runTest {
        assertThat(sut.check(aRoom(aRustRoomCreateEvent(contentJson = "{")))).isFalse()
    }

    @Test
    fun `a create event under a state key doesn't count`() = runTest {
        val event = aRustRoomCreateEvent(roomType = "m.image_pack", stateKey = "key")
        assertThat(sut.check(aRoom(event))).isFalse()
    }

    // The SDK compares its event types in native code, which unit tests don't have
    private fun aStateEventsRecorder(roomType: String?) = lambdaRecorder<StateEventType, List<RoomStateEvent>> { eventType ->
        if (eventType is StateEventType.RoomCreate) listOf(aRustRoomCreateEvent(roomType = roomType)) else emptyList()
    }

    private fun aRoom(vararg createEvents: RoomStateEvent) = FakeFfiRoom(
        roomId = A_ROOM_ID,
        stateEventsLambda = { createEvents.toList() },
    )
}
