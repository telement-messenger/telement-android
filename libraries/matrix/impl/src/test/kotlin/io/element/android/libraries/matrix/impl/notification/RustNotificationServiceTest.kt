/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.notification

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.exception.NotificationResolverException
import io.element.android.libraries.matrix.api.notification.NotificationContent
import io.element.android.libraries.matrix.api.timeline.item.event.TextMessageType
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustBatchNotificationResultOk
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustNotificationEventTimeline
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustNotificationItem
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustNotificationRoomInfo
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiNotificationClient
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiRoom
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiTimelineEvent
import io.element.android.libraries.matrix.impl.telement.room.ImagePackRoomTypes
import io.element.android.libraries.matrix.impl.telement.room.aRustRoomCreateEvent
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.A_MESSAGE
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_THREAD_ID
import io.element.android.libraries.matrix.test.A_USER_ID_2
import io.element.android.services.toolbox.api.systemclock.SystemClock
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.matrix.rustcomponents.sdk.NotificationClient
import org.matrix.rustcomponents.sdk.NotificationEvent
import org.matrix.rustcomponents.sdk.NotificationStatus
import org.matrix.rustcomponents.sdk.Room
import org.matrix.rustcomponents.sdk.TimelineEventContent

class RustNotificationServiceTest {
    @Test
    fun test() = runTest {
        val notificationClient = FakeFfiNotificationClient(
            notificationItemResult = mapOf(AN_EVENT_ID.value to aRustBatchNotificationResultOk()),
        )
        val sut = createRustNotificationService(
            notificationClient = notificationClient,
        )
        val result = sut.getNotifications(mapOf(A_ROOM_ID to listOf(AN_EVENT_ID))).getOrThrow()[AN_EVENT_ID]!!.getOrThrow()
        assertThat(result.isEncrypted).isTrue()
        assertThat(result.canSendMessage).isTrue()
        assertThat(result.content).isEqualTo(
            NotificationContent.MessageLike.RoomMessage(
                senderId = A_USER_ID_2,
                messageType = TextMessageType(
                    body = A_MESSAGE,
                    formatted = null,
                )
            )
        )
    }

    @Test
    fun `test mapping when user cannot send message in the room`() = runTest {
        val notificationClient = FakeFfiNotificationClient(
            notificationItemResult = mapOf(
                AN_EVENT_ID.value to aRustBatchNotificationResultOk(
                    notificationStatus = NotificationStatus.Event(
                        aRustNotificationItem(
                            roomInfo = aRustNotificationRoomInfo(canSendMessage = false),
                        )
                    )
                ),
            ),
        )
        val sut = createRustNotificationService(
            notificationClient = notificationClient,
        )
        val result = sut.getNotifications(mapOf(A_ROOM_ID to listOf(AN_EVENT_ID))).getOrThrow()[AN_EVENT_ID]!!.getOrThrow()
        assertThat(result.canSendMessage).isFalse()
    }

    @Test
    fun `test mapping invalid item only drops that item`() = runTest {
        val error = IllegalStateException("This event content is not supported")
        val faultyEvent = object : FakeFfiTimelineEvent() {
            override fun content(): TimelineEventContent {
                throw error
            }
        }
        val notificationClient = FakeFfiNotificationClient(
            notificationItemResult = mapOf(
                AN_EVENT_ID.value to aRustBatchNotificationResultOk(
                    notificationStatus = NotificationStatus.Event(aRustNotificationItem(aRustNotificationEventTimeline(faultyEvent)))
                ),
                AN_EVENT_ID_2.value to aRustBatchNotificationResultOk()
            ),
        )
        val sut = createRustNotificationService(
            notificationClient = notificationClient,
        )
        val result = sut.getNotifications(mapOf(A_ROOM_ID to listOf(AN_EVENT_ID, AN_EVENT_ID_2))).getOrThrow()
        val exception = result.getValue(AN_EVENT_ID).exceptionOrNull()
        assertThat(exception).isEqualTo(error)

        val successfulResult = result[AN_EVENT_ID_2]
        assertThat(successfulResult?.isSuccess).isTrue()
    }

    @Test
    fun `test unable to resolve event`() = runTest {
        val notificationClient = FakeFfiNotificationClient(
            notificationItemResult = emptyMap(),
        )
        val sut = createRustNotificationService(
            notificationClient = notificationClient,
        )
        val exception = sut.getNotifications(mapOf(A_ROOM_ID to listOf(AN_EVENT_ID))).getOrThrow()[AN_EVENT_ID]!!.exceptionOrNull()
        assertThat(exception).isInstanceOf(NotificationResolverException::class.java)
    }

    @Test
    fun `the event's JSON is kept and names a sticker's thread, as the SDK reads neither`() = runTest {
        val rawEvent = """
            {"type": "m.sticker", "content": {"body": "cat", "m.relates_to": {"rel_type": "m.thread", "event_id": "${A_THREAD_ID.value}"}}}
        """.trimIndent()
        val notificationClient = FakeFfiNotificationClient(
            notificationItemResult = mapOf(
                AN_EVENT_ID.value to aRustBatchNotificationResultOk(
                    notificationStatus = NotificationStatus.Event(aRustNotificationItem(rawEvent = rawEvent))
                ),
            ),
        )
        val sut = createRustNotificationService(
            notificationClient = notificationClient,
        )
        val result = sut.getNotifications(mapOf(A_ROOM_ID to listOf(AN_EVENT_ID))).getOrThrow()[AN_EVENT_ID]!!.getOrThrow()
        assertThat(result.rawEvent).isEqualTo(rawEvent)
        assertThat(result.threadId).isEqualTo(A_THREAD_ID)
    }

    // Telement: nothing in an image pack room notifies or rings (TL-LST-023)
    @Test
    fun `an event of an image pack room is filtered out without being fetched`() = runTest {
        val notificationClient = FakeFfiNotificationClient()
        val sut = createRustNotificationService(
            notificationClient = notificationClient,
            findSyncedRoom = { anImagePackRoom(it) },
        )
        val result = sut.getNotifications(mapOf(A_ROOM_ID to listOf(AN_EVENT_ID, AN_EVENT_ID_2))).getOrThrow()
        assertThat(result.keys).containsExactly(AN_EVENT_ID, AN_EVENT_ID_2)
        result.values.forEach { assertThat(it.exceptionOrNull()).isEqualTo(NotificationResolverException.EventFilteredOut) }
        assertThat(notificationClient.requestedRoomIds).isEmpty()
    }

    @Test
    fun `of an image pack room and a chat, only the chat's event is fetched`() = runTest {
        val notificationClient = FakeFfiNotificationClient(
            notificationItemResult = mapOf(AN_EVENT_ID_2.value to aRustBatchNotificationResultOk()),
        )
        val sut = createRustNotificationService(
            notificationClient = notificationClient,
            findSyncedRoom = { if (it == A_ROOM_ID) anImagePackRoom(it) else FakeFfiRoom(roomId = it) },
        )
        val result = sut.getNotifications(mapOf(A_ROOM_ID to listOf(AN_EVENT_ID), A_ROOM_ID_2 to listOf(AN_EVENT_ID_2))).getOrThrow()
        assertThat(result.getValue(AN_EVENT_ID).exceptionOrNull()).isEqualTo(NotificationResolverException.EventFilteredOut)
        assertThat(result.getValue(AN_EVENT_ID_2).isSuccess).isTrue()
        assertThat(notificationClient.requestedRoomIds).containsExactly(listOf(A_ROOM_ID_2.value))
    }

    @Test
    fun `an invite to and a message in an image pack room this device hasn't synced are filtered out`() = runTest {
        val notificationClient = aNotificationClientWithInviteAndMessage(getRoomResult = { anImagePackRoom(RoomId(it)) })
        val sut = createRustNotificationService(notificationClient = notificationClient)
        val result = sut.getNotifications(mapOf(A_ROOM_ID to listOf(AN_EVENT_ID, AN_EVENT_ID_2))).getOrThrow()
        assertThat(result.keys).containsExactly(AN_EVENT_ID, AN_EVENT_ID_2)
        result.values.forEach { assertThat(it.exceptionOrNull()).isEqualTo(NotificationResolverException.EventFilteredOut) }
    }

    @Test
    fun `the type of a room this device hasn't synced is known only once its event is fetched`() = runTest {
        var hasFetchedEvent = false
        val notificationClient = aNotificationClientWithInviteAndMessage(
            getRoomResult = { roomId -> if (hasFetchedEvent) anImagePackRoom(RoomId(roomId)) else null.also { hasFetchedEvent = true } },
        )
        val sut = createRustNotificationService(notificationClient = notificationClient)
        val result = sut.getNotifications(mapOf(A_ROOM_ID to listOf(AN_EVENT_ID))).getOrThrow()
        assertThat(result.getValue(AN_EVENT_ID).exceptionOrNull()).isEqualTo(NotificationResolverException.EventFilteredOut)
        assertThat(notificationClient.requestedRoomIds).containsExactly(listOf(A_ROOM_ID.value))
    }

    @Test
    fun `an invite to a room without a create event notifies as one to a chat`() = runTest {
        val notificationClient = aNotificationClientWithInviteAndMessage(getRoomResult = { FakeFfiRoom(roomId = RoomId(it)) })
        val sut = createRustNotificationService(notificationClient = notificationClient)
        val result = sut.getNotifications(mapOf(A_ROOM_ID to listOf(AN_EVENT_ID))).getOrThrow()
        assertThat(result.getValue(AN_EVENT_ID).getOrThrow().content).isEqualTo(NotificationContent.Invite(senderId = A_USER_ID_2))
    }

    @Test
    fun `close should invoke the close method of the service`() = runTest {
        val closeResult = lambdaRecorder<Unit> { }
        val notificationClient = FakeFfiNotificationClient(
            closeResult = closeResult,
        )
        val sut = createRustNotificationService(
            notificationClient = notificationClient,
        )
        sut.close()
        closeResult.assertions().isCalledOnce()
    }

    private fun anImagePackRoom(roomId: RoomId) = FakeFfiRoom(
        roomId = roomId,
        stateEventsLambda = { listOf(aRustRoomCreateEvent(roomType = "com.beeper.image_pack")) },
    )

    private fun aNotificationClientWithInviteAndMessage(getRoomResult: (String) -> Room?) = FakeFfiNotificationClient(
        notificationItemResult = mapOf(
            AN_EVENT_ID.value to aRustBatchNotificationResultOk(
                notificationStatus = NotificationStatus.Event(
                    aRustNotificationItem(event = NotificationEvent.Invite(sender = A_USER_ID_2.value))
                )
            ),
            AN_EVENT_ID_2.value to aRustBatchNotificationResultOk(),
        ),
        getRoomResult = getRoomResult,
    )

    private fun TestScope.createRustNotificationService(
        notificationClient: NotificationClient = FakeFfiNotificationClient(),
        clock: SystemClock = FakeSystemClock(),
        findSyncedRoom: (RoomId) -> Room? = { null },
    ) =
        RustNotificationService(
            sessionId = A_SESSION_ID,
            notificationClient = notificationClient,
            dispatchers = testCoroutineDispatchers(),
            clock = clock,
            imagePackRoomTypes = ImagePackRoomTypes(),
            findSyncedRoom = findSyncedRoom,
        )
}
