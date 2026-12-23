/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.api.telement.room.OwnReadReceipt
import io.element.android.libraries.matrix.test.AN_EXCEPTION
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_ID_3
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_THREAD_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.FakeMatrixClientProvider
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.roomlist.FakeRoomListService
import io.element.android.tests.testutils.lambda.lambdaError
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.test.runTest
import org.junit.Test

private val FIRST = EventId("\$first")
private val SECOND = EventId("\$second")
private val THIRD = EventId("\$third")
private val NOT_SHOWN = EventId("\$not-shown")

class ReadNotificationsTest : RobolectricTest() {
    private val drawer = InMemoryNotificationDrawer()
    private val roomListService = FakeRoomListService()
    private var client = FakeMatrixClient()
    private val sut = createReadNotifications(FakeMatrixClientProvider(getClient = { Result.success(client) }))

    @Test
    fun `a receipt on a message removes it and the ones before it`() = runTest {
        showThreeMessages()
        val isAnythingLeft = clear(receipts = mapOf(null to listOf(OwnReadReceipt(SECOND, timestamp = 25))))
        assertThat(isAnythingLeft).isTrue()
        assertThat(drawer.messageTexts()).containsExactly("Third")
    }

    @Test
    fun `where the order on the screen and the time disagree, a message stays`() = runTest {
        // Shown before the one the receipt is on, as a missed call or a late push, but sent after it
        drawer.showMessages(aShownMessage("Newer", SECOND, timestamp = 20), aShownMessage("Read", FIRST, timestamp = 10))
        clear(receipts = mapOf(null to listOf(OwnReadReceipt(FIRST, timestamp = 15))))
        assertThat(drawer.messageTexts()).containsExactly("Newer")
        // Shown after it, but with an earlier time, as from a bridge that was down
        drawer.showMessages(aShownMessage("Read", FIRST, timestamp = 20), aShownMessage("Delivered late", SECOND, timestamp = 10))
        clear(receipts = mapOf(null to listOf(OwnReadReceipt(FIRST, timestamp = 25))))
        assertThat(drawer.messageTexts()).containsExactly("Delivered late")
    }

    @Test
    fun `a mention read elsewhere leaves although other messages are unread`() = runTest {
        drawer.showMessages(aShownMessage("Mention", FIRST, timestamp = 10))
        val isAnythingLeft = clear(
            roomInfo = aRoomInfo(numUnreadMessages = 5),
            receipts = mapOf(null to listOf(OwnReadReceipt(FIRST, timestamp = 15))),
        )
        assertThat(isAnythingLeft).isFalse()
        assertThat(drawer.messageTexts()).isNull()
    }

    @Test
    fun `a receipt on an event that isn't shown removes the messages sent before that event`() = runTest {
        showThreeMessages()
        clear(
            receipts = mapOf(null to listOf(OwnReadReceipt(NOT_SHOWN, timestamp = 40))),
            eventTimestamps = mapOf(NOT_SHOWN to 25L),
        )
        assertThat(drawer.messageTexts()).containsExactly("Third")
    }

    @Test
    fun `a receipt sent after a message but on an older event doesn't remove it`() = runTest {
        drawer.showMessages(aShownMessage("Unread", FIRST, timestamp = 10))
        clear(
            receipts = mapOf(null to listOf(OwnReadReceipt(NOT_SHOWN, timestamp = 11))),
            eventTimestamps = mapOf(NOT_SHOWN to 9L),
        )
        assertThat(drawer.messageTexts()).containsExactly("Unread")
    }

    @Test
    fun `a receipt sent before the messages asks the server for nothing`() = runTest {
        showThreeMessages()
        // The event's time isn't given, so asking for it would fail the test
        clear(receipts = mapOf(null to listOf(OwnReadReceipt(NOT_SHOWN, timestamp = 5))), eventTimestamps = null)
        assertThat(drawer.messageTexts()).hasSize(3)
    }

    @Test
    fun `a receipt on an event that can't be loaded removes nothing`() = runTest {
        showThreeMessages()
        clear(receipts = mapOf(null to listOf(OwnReadReceipt(NOT_SHOWN, timestamp = null))))
        assertThat(drawer.messageTexts()).hasSize(3)
    }

    @Test
    fun `a chat without anything unread keeps the messages no receipt covers, as it may not have synced them`() = runTest {
        showThreeMessages()
        clear(roomInfo = aRoomInfo())
        assertThat(drawer.messageTexts()).hasSize(3)
        clear(roomInfo = aRoomInfo(), receipts = mapOf(null to listOf(OwnReadReceipt(FIRST, timestamp = 40))))
        assertThat(drawer.messageTexts()).containsExactly("Second", "Third").inOrder()
    }

    @Test
    fun `with an unread notification or mention, a receipt on an event that isn't shown removes nothing`() = runTest {
        for (roomInfo in listOf(aRoomInfo(numUnreadNotifications = 1), aRoomInfo(numUnreadMentions = 1))) {
            showThreeMessages()
            clear(
                roomInfo = roomInfo,
                receipts = mapOf(null to listOf(OwnReadReceipt(NOT_SHOWN, timestamp = 40))),
                eventTimestamps = mapOf(NOT_SHOWN to 35L),
            )
            assertThat(drawer.messageTexts()).hasSize(3)
        }
    }

    @Test
    fun `a message that is synced while its chat is looked at stays`() = runTest {
        drawer.showMessages(aShownMessage("Delivered late", FIRST, timestamp = 10))
        var roomInfo = aRoomInfo()
        clear(
            getRoomInfo = { roomInfo },
            receipts = mapOf(null to listOf(OwnReadReceipt(NOT_SHOWN, timestamp = 40))),
            getEventTimestamp = {
                roomInfo = aRoomInfo(numUnreadNotifications = 1)
                Result.success(35L)
            },
        )
        assertThat(drawer.messageTexts()).containsExactly("Delivered late")
    }

    @Test
    fun `a thread has no counts here, so a receipt on a later event of it is enough`() = runTest {
        drawer.showMessages(aShownMessage("In a thread", FIRST, A_THREAD_ID, timestamp = 10))
        clear(
            roomInfo = aRoomInfo(numUnreadNotifications = 1),
            receipts = mapOf(A_THREAD_ID to listOf(OwnReadReceipt(NOT_SHOWN, timestamp = 40))),
            eventTimestamps = mapOf(NOT_SHOWN to 35L),
        )
        assertThat(drawer.messageTexts()).isNull()
    }

    @Test
    fun `an event leaves the general notification only when a receipt is on it`() = runTest {
        drawer.showGeneral(GeneralEvent(A_ROOM_ID, FIRST), GeneralEvent(A_ROOM_ID, SECOND))
        clear(receipts = mapOf(null to listOf(OwnReadReceipt(NOT_SHOWN, timestamp = 40))), eventTimestamps = mapOf(NOT_SHOWN to 35L))
        assertThat(drawer.generalNotification()?.generalEvents()).hasSize(2)
        val isAnythingLeft = clear(receipts = mapOf(null to listOf(OwnReadReceipt(SECOND, timestamp = 40))))
        assertThat(isAnythingLeft).isTrue()
        assertThat(drawer.generalNotification()?.generalEvents()).containsExactly(GeneralEvent(A_ROOM_ID, FIRST))
    }

    @Test
    fun `a thread's message stays while only the chat was read`() = runTest {
        drawer.showMessages(aShownMessage("In the chat", FIRST, timestamp = 10), aShownMessage("In a thread", SECOND, A_THREAD_ID, timestamp = 20))
        clear(
            roomInfo = aRoomInfo(),
            receipts = mapOf(null to listOf(OwnReadReceipt(FIRST, timestamp = 40))),
        )
        assertThat(drawer.messageTexts()).containsExactly("In a thread")
    }

    @Test
    fun `a thread's message leaves once its thread was read, and the chat's stays`() = runTest {
        drawer.showMessages(aShownMessage("In the chat", FIRST, timestamp = 10), aShownMessage("In a thread", SECOND, A_THREAD_ID, timestamp = 20))
        clear(
            roomInfo = aRoomInfo(numUnreadMessages = 1),
            receipts = mapOf(A_THREAD_ID to listOf(OwnReadReceipt(SECOND, timestamp = 40))),
        )
        assertThat(drawer.messageTexts()).containsExactly("In the chat")
    }

    @Test
    fun `a room this device doesn't know, or can't ask, keeps its messages`() = runTest {
        showThreeMessages()
        clear(roomInfo = null)
        assertThat(drawer.messageTexts()).hasSize(3)
        assertThat(createReadNotifications(FakeMatrixClientProvider(getClient = { Result.failure(AN_EXCEPTION) })).clear(A_SESSION_ID)).isTrue()
        assertThat(drawer.messageTexts()).hasSize(3)
    }

    @Test
    fun `an invite closes once the room is joined, and stays while it is one or the room isn't known`() = runTest {
        drawer.showInvite(A_ROOM_ID)
        assertThat(clear(roomInfo = aRoomInfo(currentUserMembership = CurrentUserMembership.INVITED))).isTrue()
        assertThat(drawer.isInviteShown(A_ROOM_ID)).isTrue()
        assertThat(clear(roomInfo = null)).isTrue()
        assertThat(drawer.isInviteShown(A_ROOM_ID)).isTrue()
        assertThat(clear(roomInfo = aRoomInfo(currentUserMembership = CurrentUserMembership.JOINED))).isFalse()
        assertThat(drawer.isInviteShown(A_ROOM_ID)).isFalse()
    }

    @Test
    fun `an invite to a room that was left before closes only once this device has seen the invite, or synced since`() = runTest {
        for (before in listOf(CurrentUserMembership.LEFT, CurrentUserMembership.KNOCKED, CurrentUserMembership.BANNED)) {
            val left = aRoomInfo(currentUserMembership = before)
            drawer.showInvite(A_ROOM_ID)
            clear(roomInfo = left)
            assertThat(drawer.isInviteShown(A_ROOM_ID)).isTrue()
            clear(roomInfo = aRoomInfo(currentUserMembership = CurrentUserMembership.INVITED))
            clear(roomInfo = left)
            assertThat(drawer.isInviteShown(A_ROOM_ID)).isFalse()

            // What was seen of the invite before doesn't count for the next one
            drawer.showInvite(A_ROOM_ID)
            clear(roomInfo = left)
            assertThat(drawer.isInviteShown(A_ROOM_ID)).isTrue()
            val synced = sut.invites(A_SESSION_ID)
            sut.onInvitesSynced(A_SESSION_ID, synced)
            clear(roomInfo = left)
            assertThat(drawer.isInviteShown(A_ROOM_ID)).isFalse()

            drawer.showInvite(A_ROOM_ID)
            sut.onInvitesSynced(A_SESSION_ID, synced)
            clear(roomInfo = left)
            assertThat(drawer.isInviteShown(A_ROOM_ID)).isTrue()
            drawer.clearAll()
        }
    }

    @Test
    fun `an invite that is shown again while the chats are looked at stays`() = runTest {
        drawer.showInvite(A_ROOM_ID)
        sut.onInvitesSynced(A_SESSION_ID, sut.invites(A_SESSION_ID))
        drawer.showMessages(aShownMessage("In the chat", FIRST, timestamp = 10))
        clear(
            roomInfo = aRoomInfo(currentUserMembership = CurrentUserMembership.LEFT),
            receipts = mapOf(null to listOf(OwnReadReceipt(NOT_SHOWN, timestamp = 40))),
            getEventTimestamp = {
                drawer.showInvite(A_ROOM_ID)
                Result.success(5L)
            },
        )
        assertThat(drawer.isInviteShown(A_ROOM_ID)).isTrue()
    }

    @Test
    fun `with the app open, nothing is decided before the homeserver has answered`() = runTest {
        drawer.showMessages(aShownMessage("Read", FIRST))
        client = aClient(receipts = mapOf(null to listOf(OwnReadReceipt(FIRST, timestamp = null))))
        sut.clearOnceSynced(A_SESSION_ID)
        assertThat(drawer.messageTexts()).containsExactly("Read")
        roomListService.postState(RoomListService.State.Running)
        sut.clearOnceSynced(A_SESSION_ID)
        assertThat(drawer.messageTexts()).isNull()
    }

    @Test
    fun `without messages or invites the account isn't even restored`() = runTest {
        drawer.showSummary()
        assertThat(createReadNotifications(FakeMatrixClientProvider(getClient = { lambdaError() })).clear(A_SESSION_ID)).isFalse()
    }

    @Test
    fun `the chats of messages and invites are those to sync`() {
        drawer.showSummary()
        drawer.showMessages(aShownMessage("In the chat", FIRST), roomId = A_ROOM_ID)
        drawer.showInvite(A_ROOM_ID_2)
        drawer.showGeneral(GeneralEvent(A_ROOM_ID_3, SECOND))
        assertThat(sut.roomIds(A_SESSION_ID)).containsExactly(A_ROOM_ID, A_ROOM_ID_2, A_ROOM_ID_3)
    }

    private fun showThreeMessages() = drawer.showMessages(
        aShownMessage("First", FIRST, timestamp = 10),
        aShownMessage("Second", SECOND, timestamp = 20),
        aShownMessage("Third", THIRD, timestamp = 30),
    )

    /**
     * [eventTimestamps] says when the events that aren't shown were sent; others can't be loaded. Null fails the test when one
     * is asked for.
     */
    private suspend fun clear(
        roomInfo: RoomInfo? = aRoomInfo(numUnreadMessages = 5),
        receipts: Map<ThreadId?, List<OwnReadReceipt>> = emptyMap(),
        eventTimestamps: Map<EventId, Long>? = emptyMap(),
        getRoomInfo: () -> RoomInfo? = { roomInfo },
        getEventTimestamp: (EventId) -> Result<Long> = { eventId ->
            val timestamps = eventTimestamps ?: lambdaError()
            timestamps[eventId]?.let { Result.success(it) } ?: Result.failure(AN_EXCEPTION)
        },
    ): Boolean {
        client = aClient(receipts, getRoomInfo, getEventTimestamp)
        return sut.clear(A_SESSION_ID)
    }

    private fun aClient(
        receipts: Map<ThreadId?, List<OwnReadReceipt>>,
        getRoomInfo: () -> RoomInfo? = { aRoomInfo() },
        getEventTimestamp: (EventId) -> Result<Long> = { lambdaError() },
    ) = FakeMatrixClient(roomListService = roomListService).apply {
        getRoomInfoLambda = { _: RoomId -> Result.success(getRoomInfo()) }
        givenGetRoomResult(
            A_ROOM_ID,
            FakeBaseRoom(
                getOwnReadReceiptsResult = { threadId -> Result.success(receipts[threadId].orEmpty()) },
                getEventTimestampResult = getEventTimestamp,
            )
        )
    }

    private fun createReadNotifications(matrixClientProvider: FakeMatrixClientProvider) = ReadNotifications(
        matrixClientProvider = matrixClientProvider,
        activeNotificationsProvider = drawer.activeNotificationsProvider,
        shownMessages = createShownMessages(drawer.activeNotificationsProvider, drawer),
    )
}
