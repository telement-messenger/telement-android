/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.room

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.telement.room.RawStateEvent
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiRoom
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiTaskHandle
import io.element.android.libraries.matrix.test.A_USER_ID
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.matrix.rustcomponents.sdk.RoomStateEvent
import org.matrix.rustcomponents.sdk.RoomStateEventsListener
import uniffi.ruma_events.StateEventType

private const val A_PACK = """{"images": {}, "org.example.extra": 1}"""

class RawStateEventsTest {
    private var listener: RoomStateEventsListener? = null
    private var isSubscriptionCanceled = false

    @Test
    fun `gives the current events with their whole content, then each change once, until nobody listens`() = runTest {
        val room = createRoom { type ->
            assertThat(type).isEqualTo(StateEventType.RoomImagePack)
            listOf(aStateEvent("cats", A_PACK, timestamp = 1_000uL), aStateEvent("dogs", "{}", timestamp = null))
        }
        val events = listOf(
            RawStateEvent(stateKey = "cats", contentJson = A_PACK, timestamp = 1_000),
            RawStateEvent(stateKey = "dogs", contentJson = "{}", timestamp = null),
        )

        room.rawStateEvents(StateEventType.RoomImagePack).test {
            assertThat(awaitItem()).isEqualTo(events)
            // The subscription starts with the current ones too
            checkNotNull(listener).onUpdate(listOf(aStateEvent("cats", A_PACK, timestamp = 1_000uL), aStateEvent("dogs", "{}", timestamp = null)))
            expectNoEvents()

            checkNotNull(listener).onUpdate(listOf(aStateEvent("cats", "{}", timestamp = 2_000uL)))
            assertThat(awaitItem()).containsExactly(RawStateEvent(stateKey = "cats", contentJson = "{}", timestamp = 2_000))
        }
        assertThat(isSubscriptionCanceled).isTrue()
    }

    @Test
    fun `there are none while they can't be read`() = runTest {
        val room = createRoom { error("The store is closed") }

        room.rawStateEvents(StateEventType.RoomImagePack).test {
            assertThat(awaitItem()).isEmpty()

            checkNotNull(listener).onUpdate(listOf(aStateEvent("cats", A_PACK, timestamp = 1_000uL)))
            assertThat(awaitItem().map { it.stateKey }).containsExactly("cats")
        }
    }

    private fun createRoom(stateEvents: (StateEventType) -> List<RoomStateEvent>) = FakeFfiRoom(
        stateEventsLambda = stateEvents,
        subscribeToStateEventsLambda = { type, newListener ->
            assertThat(type).isEqualTo(StateEventType.RoomImagePack)
            listener = newListener
            FakeFfiTaskHandle(cancelResult = { isSubscriptionCanceled = true })
        },
    )

    private fun aStateEvent(stateKey: String, contentJson: String, timestamp: ULong?) = RoomStateEvent(
        eventType = StateEventType.RoomImagePack,
        stateKey = stateKey,
        sender = A_USER_ID.value,
        contentJson = contentJson,
        eventId = null,
        timestamp = timestamp,
    )
}
