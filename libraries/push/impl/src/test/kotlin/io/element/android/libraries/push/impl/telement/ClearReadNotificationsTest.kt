/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalCoroutinesApi::class)

package io.element.android.libraries.push.impl.telement

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.exception.NotificationResolverException
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.api.telement.room.OwnReadReceipt
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.AN_EVENT_ID_3
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.FakeMatrixClientProvider
import io.element.android.libraries.matrix.test.notification.FakeNotificationService
import io.element.android.libraries.matrix.test.notification.aNotificationData
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.roomlist.FakeRoomListService
import io.element.android.libraries.push.impl.push.DefaultOnRedactedEventReceived
import io.element.android.libraries.push.impl.push.OpportunisticSyncTracker
import io.element.android.services.appnavstate.test.FakeAppForegroundStateService
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class ClearReadNotificationsTest : RobolectricTest() {
    private val drawer = InMemoryNotificationDrawer()
    private val shownMessages = createShownMessages(drawer.activeNotificationsProvider, drawer)
    private val notificationService = FakeNotificationService()
    private val subscribedRoomIds = mutableListOf<List<RoomId>>()
    private val roomListService = FakeRoomListService(subscribeToVisibleRoomsLambda = { subscribedRoomIds.add(it) })
    private var membership = CurrentUserMembership.JOINED

    /** The user's receipts, which the sync brings. */
    private var receipts = emptyList<OwnReadReceipt>()

    @Test
    fun `in background, a chat read elsewhere is synced and its notification closes as soon as its receipt arrives`() = runTest {
        drawer.showMessages(aShownMessage("Read", AN_EVENT_ID))
        val appForegroundStateService = FakeAppForegroundStateService(initialForegroundValue = false)
        startSyncAfter(1.seconds)
        launch {
            delay(3.seconds)
            assertThat(appForegroundStateService.isSyncingNotificationEvent.value).isTrue()
            receipts = listOf(OwnReadReceipt(AN_EVENT_ID, timestamp = null))
        }
        createClearReadNotifications(appForegroundStateService)(A_SESSION_ID)
        assertThat(drawer.messageTexts()).isNull()
        assertThat(subscribedRoomIds).containsExactly(listOf(A_ROOM_ID))
        assertThat(currentTime).isLessThan(5.seconds.inWholeMilliseconds)
        assertThat(appForegroundStateService.isSyncingNotificationEvent.value).isFalse()
    }

    @Test
    fun `a chat that isn't read keeps its notification, and the sync ends after 10 seconds`() = runTest {
        drawer.showMessages(aShownMessage("Unread", AN_EVENT_ID))
        roomListService.postState(RoomListService.State.Running)
        createClearReadNotifications()(A_SESSION_ID)
        assertThat(drawer.messageTexts()).containsExactly("Unread")
        assertThat(currentTime).isEqualTo(10.seconds.inWholeMilliseconds)
    }

    @Test
    fun `when the homeserver doesn't answer, nothing is closed or asked for`() = runTest {
        drawer.showMessages(aShownMessage("Read", AN_EVENT_ID))
        drawer.showInvite(A_ROOM_ID)
        receipts = listOf(OwnReadReceipt(AN_EVENT_ID, timestamp = null))
        notificationService.givenGetNotificationsResult(
            Result.success(mapOf(AN_EVENT_ID to Result.failure(NotificationResolverException.EventRedacted)))
        )
        for (isInForeground in listOf(true, false)) {
            createClearReadNotifications(FakeAppForegroundStateService(initialForegroundValue = isInForeground))(A_SESSION_ID)
            assertThat(drawer.messageTexts()).containsExactly("Read")
            assertThat(drawer.isInviteShown(A_ROOM_ID)).isTrue()
        }
    }

    @Test
    fun `an invite to a room the user had left closes only when the sync began after it was shown`() = runTest {
        membership = CurrentUserMembership.LEFT
        drawer.showInvite(A_ROOM_ID)
        roomListService.postState(RoomListService.State.Running)
        createClearReadNotifications()(A_SESSION_ID)
        assertThat(drawer.isInviteShown(A_ROOM_ID)).isTrue()
        roomListService.postState(RoomListService.State.Terminated)
        startSyncAfter(1.seconds)
        createClearReadNotifications()(A_SESSION_ID)
        assertThat(drawer.isInviteShown(A_ROOM_ID)).isFalse()
    }

    @Test
    fun `without a notification there is no sync`() = runTest {
        createClearReadNotifications()(A_SESSION_ID)
        assertThat(subscribedRoomIds).isEmpty()
        assertThat(currentTime).isEqualTo(0)
    }

    @Test
    fun `in foreground, the rooms the screen subscribes to are left alone`() = runTest {
        drawer.showMessages(aShownMessage("Read", AN_EVENT_ID))
        roomListService.postState(RoomListService.State.Running)
        receipts = listOf(OwnReadReceipt(AN_EVENT_ID, timestamp = null))
        createClearReadNotifications(FakeAppForegroundStateService(initialForegroundValue = true))(A_SESSION_ID)
        assertThat(drawer.messageTexts()).isNull()
        assertThat(subscribedRoomIds).isEmpty()
    }

    @Test
    fun `a sync for a new message is waited for, and leaves this one its full time`() = runTest {
        drawer.showMessages(aShownMessage("Read", AN_EVENT_ID))
        receipts = listOf(OwnReadReceipt(AN_EVENT_ID, timestamp = null))
        val appForegroundStateService = FakeAppForegroundStateService(initialForegroundValue = false)
        val tracker = OpportunisticSyncTracker(appForegroundStateService, FakeSystemClock())
        launch {
            tracker.syncIfAllowed(A_SESSION_ID) {
                delay(9.seconds)
                true
            }
            startSyncAfter(5.seconds)
        }
        launch {
            delay(1.seconds)
            createClearReadNotifications(appForegroundStateService, tracker)(A_SESSION_ID)
            assertThat(currentTime).isAtLeast(14.seconds.inWholeMilliseconds)
            assertThat(drawer.messageTexts()).isNull()
            assertThat(subscribedRoomIds).containsExactly(listOf(A_ROOM_ID))
        }
    }

    @Test
    fun `a message deleted since leaves its notification and the others stay`() = runTest {
        drawer.showMessages(aShownMessage("Deleted", AN_EVENT_ID), aShownMessage("Kept", AN_EVENT_ID_2))
        drawer.showGeneral(GeneralEvent(A_ROOM_ID, AN_EVENT_ID_3))
        roomListService.postState(RoomListService.State.Running)
        notificationService.givenGetNotificationsResult(
            Result.success(
                mapOf(
                    AN_EVENT_ID to Result.failure(NotificationResolverException.EventRedacted),
                    AN_EVENT_ID_2 to Result.success(aNotificationData()),
                    // Not asked for, as the general notification shows no text
                    AN_EVENT_ID_3 to Result.failure(NotificationResolverException.EventRedacted),
                )
            )
        )
        createClearReadNotifications()(A_SESSION_ID)
        assertThat(drawer.messageTexts()).containsExactly("Kept")
        assertThat(drawer.generalNotification()?.generalEvents()).containsExactly(GeneralEvent(A_ROOM_ID, AN_EVENT_ID_3))
    }

    @Test
    fun `messages that can't be fetched again stay`() = runTest {
        drawer.showMessages(aShownMessage("Kept", AN_EVENT_ID), aShownMessage("Kept too", AN_EVENT_ID_2))
        roomListService.postState(RoomListService.State.Running)
        notificationService.givenGetNotificationsResult(
            Result.success(mapOf(AN_EVENT_ID to Result.failure(NotificationResolverException.EventNotFound)))
        )
        createClearReadNotifications()(A_SESSION_ID)
        notificationService.givenGetNotificationsResult(Result.failure(IllegalStateException("No network")))
        createClearReadNotifications()(A_SESSION_ID)
        assertThat(drawer.messageTexts()).containsExactly("Kept", "Kept too").inOrder()
    }

    private fun TestScope.startSyncAfter(time: Duration) = launch {
        delay(time)
        roomListService.postState(RoomListService.State.Running)
    }

    private fun TestScope.createClearReadNotifications(
        appForegroundStateService: FakeAppForegroundStateService = FakeAppForegroundStateService(initialForegroundValue = false),
        tracker: OpportunisticSyncTracker = OpportunisticSyncTracker(appForegroundStateService, FakeSystemClock()),
    ): ClearReadNotifications {
        val client = FakeMatrixClient(
            notificationService = notificationService,
            roomListService = roomListService,
        ).apply {
            getRoomInfoLambda = { Result.success(aRoomInfo(currentUserMembership = membership, numUnreadMessages = 1)) }
            givenGetRoomResult(
                A_ROOM_ID,
                FakeBaseRoom(
                    getOwnReadReceiptsResult = { Result.success(receipts) },
                    getEventTimestampResult = { _: EventId -> Result.failure(IllegalStateException("Not asked for")) },
                )
            )
        }
        val matrixClientProvider = FakeMatrixClientProvider(getClient = { Result.success(client) })
        return ClearReadNotifications(
            matrixClientProvider = matrixClientProvider,
            readNotifications = ReadNotifications(matrixClientProvider, drawer.activeNotificationsProvider, shownMessages),
            shownMessages = shownMessages,
            onRedactedEventReceived = DefaultOnRedactedEventReceived(shownMessages),
            opportunisticSyncTracker = tracker,
            appForegroundStateService = appForegroundStateService,
            dispatchers = testCoroutineDispatchers(),
        )
    }
}
