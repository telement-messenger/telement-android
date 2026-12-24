/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalCoroutinesApi::class)

package io.element.android.libraries.push.impl.telement

import androidx.core.app.NotificationCompat
import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.uistrings.TelementStrings
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.exception.NotificationResolverException
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.api.telement.room.OwnReadReceipt
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.AN_EVENT_ID_3
import io.element.android.libraries.matrix.test.AN_EXCEPTION
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_ID_3
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.FakeMatrixClientProvider
import io.element.android.libraries.matrix.test.notification.FakeNotificationService
import io.element.android.libraries.matrix.test.notification.aNotificationData
import io.element.android.libraries.matrix.test.notificationsettings.FakeNotificationSettingsService
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.aRoomSummary
import io.element.android.libraries.matrix.test.roomlist.FakeDynamicRoomList
import io.element.android.libraries.matrix.test.roomlist.FakeRoomListService
import io.element.android.libraries.push.api.PusherRegistrationFailure
import io.element.android.libraries.push.impl.notifications.FallbackNotificationFactory
import io.element.android.libraries.push.impl.notifications.createDefaultNotificationDrawerManager
import io.element.android.libraries.push.impl.notifications.factories.createNotificationCreator
import io.element.android.libraries.push.impl.notifications.fixtures.aNotifiableMessageEvent
import io.element.android.libraries.push.impl.push.DefaultOnRedactedEventReceived
import io.element.android.libraries.push.impl.push.OpportunisticSyncTracker
import io.element.android.libraries.push.test.FakePushService
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStoreFactory
import io.element.android.services.appnavstate.test.FakeAppForegroundStateService
import io.element.android.services.toolbox.test.strings.FakeStringProvider
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class ClearReadNotificationsTest : RobolectricTest() {
    private val drawer = InMemoryNotificationDrawer()
    private val shownMessages = createShownMessages(drawer.activeNotificationsProvider, drawer)
    private val notificationService = FakeNotificationService()
    private val subscribedRoomIds = mutableListOf<List<RoomId>>()
    private val chats = FakeDynamicRoomList()
    private val roomListService = FakeRoomListService(subscribeToVisibleRoomsLambda = { subscribedRoomIds.add(it) }, allRooms = chats)
    private var membership = CurrentUserMembership.JOINED
    private val notificationSettingsService = FakeNotificationSettingsService(getRawPushRulesResult = { pushRules })
    private var pushRules: Result<String> = Result.success(PUSH_RULES)
    private var registration = Result.success(Unit)
    private val toldOfRegistration = mutableListOf<UserId>()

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

    @Test
    fun `after dropped pushes, one notification stands for each unread chat without one`() = runTest {
        drawer.showMessages(aShownMessage("Unread", AN_EVENT_ID))
        notificationSettingsService.setInviteForMeEnabled(true)
        startSyncAfter(1.seconds)
        launch {
            delay(2.seconds)
            chats.summaries.value = listOf(
                aRoomSummary(aRoomInfo(id = A_ROOM_ID, numUnreadNotifications = 1)),
                aRoomSummary(aRoomInfo(id = A_ROOM_ID_2, numUnreadNotifications = 2)),
                aRoomSummary(aRoomInfo(id = A_ROOM_ID_3, currentUserMembership = CurrentUserMembership.INVITED)),
                // Muted
                aRoomSummary(aRoomInfo(id = RoomId("!muted:domain"), numUnreadMessages = 3)),
                aRoomSummary(aRoomInfo(id = RoomId("!read:domain"), numUnreadMentions = 1)),
            )
            delay(3.seconds)
            // Its receipt comes once the chat is subscribed to
            chats.summaries.value = chats.summaries.value.dropLast(1)
        }
        createClearReadNotifications()(A_SESSION_ID, wereDropped = true)

        assertThat(drawer.messageTexts()).containsExactly("Unread")
        assertThat(drawer.generalNotification()?.generalEvents().orEmpty().map { it.roomId }).containsExactly(A_ROOM_ID_2, A_ROOM_ID_3)
        assertThat(drawer.generalNotification()?.number).isEqualTo(2)
        assertThat(generalText()).isEqualTo(FakeStringProvider("test").getString(TelementStrings.telement_notification_missed_messages))
        assertThat(subscribedRoomIds.first()).containsExactly(A_ROOM_ID)
        assertThat(subscribedRoomIds.last()).containsExactly(A_ROOM_ID, A_ROOM_ID_2, RoomId("!read:domain"))
        assertThat(currentTime).isEqualTo(10.seconds.inWholeMilliseconds)
    }

    @Test
    fun `a chat with missed messages leaves the general notification once it is read or has its own`() = runTest {
        chats.summaries.value = listOf(A_ROOM_ID, A_ROOM_ID_2).map { aRoomSummary(aRoomInfo(id = it, numUnreadNotifications = 1)) }
        roomListService.postState(RoomListService.State.Running)
        createClearReadNotifications()(A_SESSION_ID, wereDropped = true)
        assertThat(drawer.generalNotification()?.generalEvents()).hasSize(2)

        createDrawerManager().onNotifiableEventsReceived(listOf(aNotifiableMessageEvent(sessionId = A_SESSION_ID, roomId = A_ROOM_ID_2)))
        assertThat(drawer.generalNotification()?.generalEvents()?.single()?.roomId).isEqualTo(A_ROOM_ID)
        createClearReadNotifications()(A_SESSION_ID)
        assertThat(drawer.generalNotification()?.generalEvents()?.single()?.roomId).isEqualTo(A_ROOM_ID)

        chats.summaries.value = emptyList()
        createClearReadNotifications()(A_SESSION_ID)
        assertThat(drawer.generalNotification()).isNull()
    }

    @Test
    fun `after dropped pushes without an answer from the homeserver, there may be messages anywhere until the next sync`() = runTest {
        for (isRead in listOf(true, false)) {
            createClearReadNotifications()(A_SESSION_ID, wereDropped = true)
            assertThat(drawer.generalNotification()?.generalEvents()?.single()?.roomId).isEqualTo(UNKNOWN_CHAT)
            assertThat(generalText()).isEqualTo(FakeStringProvider("test").getString(TelementStrings.telement_notification_missed_messages))

            // Only the unread count comes with the next push
            if (!isRead) chats.summaries.value = listOf(aRoomSummary(aRoomInfo(id = A_ROOM_ID_2, numUnreadNotifications = 1)))
            roomListService.postState(RoomListService.State.Running)
            createClearReadNotifications()(A_SESSION_ID)
            assertThat(drawer.generalNotification()?.generalEvents().orEmpty().map { it.roomId })
                .isEqualTo(if (isRead) emptyList<RoomId>() else listOf(A_ROOM_ID_2))
            assertThat(subscribedRoomIds.flatten()).doesNotContain(UNKNOWN_CHAT)
            roomListService.postState(RoomListService.State.Terminated)
        }
    }

    @Test
    fun `after dropped pushes, a silenced device shows nothing`() = runTest {
        chats.summaries.value = listOf(aRoomSummary(aRoomInfo(id = A_ROOM_ID, numUnreadNotifications = 1)))
        createClearReadNotifications(isSilenced = true)(A_SESSION_ID, wereDropped = true)
        roomListService.postState(RoomListService.State.Running)
        createClearReadNotifications(isSilenced = true)(A_SESSION_ID, wereDropped = true)
        assertThat(drawer.generalNotification()).isNull()
    }

    @Test
    fun `the unknown chat makes way in one post, as the system lists that only later`() = runTest {
        createClearReadNotifications()(A_SESSION_ID, wereDropped = true)
        chats.summaries.value = listOf(A_ROOM_ID, A_ROOM_ID_2).map { aRoomSummary(aRoomInfo(id = it, numUnreadNotifications = 1)) }
        roomListService.postState(RoomListService.State.Running)
        drawer.listsPostsLate = true
        createClearReadNotifications()(A_SESSION_ID, wereDropped = true)
        drawer.listsPostsLate = false
        assertThat(drawer.generalNotification()?.generalEvents()?.map { it.roomId }).containsExactly(A_ROOM_ID, A_ROOM_ID_2)
        assertThat(drawer.generalNotification()?.generalEventCount()).isEqualTo(2)

        chats.summaries.value = emptyList()
        createClearReadNotifications()(A_SESSION_ID)
        assertThat(drawer.generalNotification()).isNull()
    }

    @Test
    fun `after dropped pushes, an invite shows only when invites notify, or when that can't be read`() = runTest {
        chats.summaries.value = listOf(aRoomSummary(aRoomInfo(id = A_ROOM_ID_2, currentUserMembership = CurrentUserMembership.INVITED)))
        roomListService.postState(RoomListService.State.Running)
        val allOff = PUSH_RULES.replace("false", "true")
        for ((rules, areInvitesOn, isShown) in listOf(
            Triple(Result.success(PUSH_RULES), false, false),
            Triple(Result.success(allOff), true, false),
            Triple(Result.success(PUSH_RULES), true, true),
            Triple(Result.failure(AN_EXCEPTION), true, true),
        )) {
            drawer.clearAll()
            pushRules = rules
            notificationSettingsService.setInviteForMeEnabled(areInvitesOn)
            createClearReadNotifications()(A_SESSION_ID, wereDropped = true)
            assertThat(drawer.generalNotification() != null).isEqualTo(isShown)
        }
    }

    @Test
    fun `after dropped pushes, a run that had to wait for another sync still gets its own time`() = runTest {
        for ((wait, isUnread) in listOf(10, 15).flatMap { listOf(it to false, it to true) }) {
            drawer.clearAll()
            chats.summaries.value = emptyList()
            roomListService.postState(RoomListService.State.Idle)
            val appForegroundStateService = FakeAppForegroundStateService(initialForegroundValue = false)
            val tracker = OpportunisticSyncTracker(appForegroundStateService, FakeSystemClock())
            launch {
                tracker.syncIfAllowed(A_SESSION_ID) {
                    delay(wait.seconds)
                    true
                }
                startSyncAfter(1.seconds)
                delay(2.seconds)
                if (isUnread) chats.summaries.value = listOf(aRoomSummary(aRoomInfo(id = A_ROOM_ID_2, numUnreadNotifications = 1)))
            }
            runCurrent()
            createClearReadNotifications(appForegroundStateService, tracker)(A_SESSION_ID, wereDropped = true)
            assertThat(drawer.generalNotification()?.generalEvents().orEmpty().map { it.roomId })
                .isEqualTo(if (isUnread) listOf(A_ROOM_ID_2) else emptyList<RoomId>())
        }
    }

    @Test
    fun `a push with a count syncs 50 chats of the general notification at once, and the next ones when those are read`() = runTest {
        val unread = List(60) { index -> aRoomSummary(aRoomInfo(id = RoomId("!room$index:domain"), numUnreadNotifications = 1)) }
        chats.summaries.value = unread
        drawer.showMessages(aShownMessage("Unread", AN_EVENT_ID))
        drawer.showGeneral(*unread.map { GeneralEvent(it.roomId, missedIn(it.roomId)) }.reversed().toTypedArray())
        roomListService.postState(RoomListService.State.Running)
        launch {
            delay(2.seconds)
            // The receipts of the chats that the device has subscribed to
            chats.summaries.value = chats.summaries.value.filter { it.roomId !in subscribedRoomIds.first() }
            delay(2.seconds)
            chats.summaries.value = emptyList()
        }
        createClearReadNotifications()(A_SESSION_ID)
        assertThat(subscribedRoomIds.first()).containsExactlyElementsIn(listOf(A_ROOM_ID) + unread.take(49).map { it.roomId }).inOrder()
        assertThat(subscribedRoomIds.last()).containsExactlyElementsIn(listOf(A_ROOM_ID) + unread.drop(49).map { it.roomId }).inOrder()
        assertThat(subscribedRoomIds).hasSize(2)
        assertThat(drawer.generalNotification()).isNull()
    }

    @Test
    fun `once the app is open, the room subscriptions are left to the screen`() = runTest {
        val unread = listOf(A_ROOM_ID_2, A_ROOM_ID_3).map { aRoomSummary(aRoomInfo(id = it, numUnreadNotifications = 1)) }
        chats.summaries.value = unread.take(1)
        roomListService.postState(RoomListService.State.Running)
        val appForegroundStateService = FakeAppForegroundStateService(initialForegroundValue = false)
        launch {
            delay(2.seconds)
            appForegroundStateService.givenIsInForeground(true)
            chats.summaries.value = unread
        }
        createClearReadNotifications(appForegroundStateService)(A_SESSION_ID, wereDropped = true)
        assertThat(subscribedRoomIds).containsExactly(listOf(A_ROOM_ID_2))
        assertThat(drawer.generalNotification()?.generalEvents()).hasSize(2)
    }

    @Test
    fun `a run that starts its sync only after the app was opened subscribes to nothing`() = runTest {
        drawer.showMessages(aShownMessage("Read", AN_EVENT_ID))
        receipts = listOf(OwnReadReceipt(AN_EVENT_ID, timestamp = null))
        roomListService.postState(RoomListService.State.Running)
        val appForegroundStateService = FakeAppForegroundStateService(initialForegroundValue = false)
        val tracker = OpportunisticSyncTracker(appForegroundStateService, FakeSystemClock())
        launch {
            tracker.syncIfAllowed(A_SESSION_ID) {
                delay(3.seconds)
                appForegroundStateService.givenIsInForeground(true)
                true
            }
        }
        runCurrent()
        createClearReadNotifications(appForegroundStateService, tracker)(A_SESSION_ID)
        assertThat(drawer.messageTexts()).isNull()
        assertThat(subscribedRoomIds).isEmpty()
    }

    @Test
    fun `after dropped pushes the pusher is registered again, and the user is told when that fails`() = runTest {
        // Not when only a count came
        drawer.showMessages(aShownMessage("Unread", AN_EVENT_ID))
        registration = Result.failure(AN_EXCEPTION)
        roomListService.postState(RoomListService.State.Running)
        createClearReadNotifications()(A_SESSION_ID)
        assertThat(toldOfRegistration).isEmpty()

        for ((result, isTold) in listOf(
            Result.success(Unit) to false,
            Result.failure<Unit>(PusherRegistrationFailure.AccountNotVerified()) to false,
            Result.failure<Unit>(AN_EXCEPTION) to true,
        )) {
            registration = result
            createClearReadNotifications()(A_SESSION_ID, wereDropped = true)
            assertThat(toldOfRegistration).isEqualTo(if (isTold) listOf(A_SESSION_ID) else emptyList<UserId>())
        }
    }

    private fun generalText(): String? = drawer.generalNotification()?.extras?.getCharSequence(NotificationCompat.EXTRA_TEXT)?.toString()

    private fun TestScope.createDrawerManager() = createDefaultNotificationDrawerManager(
        notificationDisplayer = drawer,
        activeNotificationsProvider = drawer.activeNotificationsProvider,
        notificationCreator = createNotificationCreator(),
    )

    private fun TestScope.startSyncAfter(time: Duration) = launch {
        delay(time)
        roomListService.postState(RoomListService.State.Running)
    }

    private fun TestScope.createClearReadNotifications(
        appForegroundStateService: FakeAppForegroundStateService = FakeAppForegroundStateService(initialForegroundValue = false),
        tracker: OpportunisticSyncTracker = OpportunisticSyncTracker(appForegroundStateService, FakeSystemClock()),
        isSilenced: Boolean = false,
    ): ClearReadNotifications {
        val settings = Result.success("""{"is_silenced": $isSilenced}""")
        val client = FakeMatrixClient(
            notificationService = notificationService,
            roomListService = roomListService,
            notificationSettingsService = notificationSettingsService,
            getAccountDataLambda = { settings },
            fetchAccountDataLambda = { settings },
        ).apply {
            getRoomInfoLambda = { roomId ->
                val chat = chats.summaries.value.firstOrNull { it.roomId == roomId }
                val otherInfo = aRoomInfo(currentUserMembership = membership, numUnreadMessages = 1).takeIf { roomId != UNKNOWN_CHAT }
                Result.success(chat?.info ?: otherInfo)
            }
            givenGetRoomResult(
                A_ROOM_ID,
                FakeBaseRoom(
                    getOwnReadReceiptsResult = { Result.success(receipts) },
                    getEventTimestampResult = { _: EventId -> Result.failure(IllegalStateException("Not asked for")) },
                )
            )
        }
        val matrixClientProvider = FakeMatrixClientProvider(getClient = { Result.success(client) })
        val readNotifications = ReadNotifications(matrixClientProvider, drawer.activeNotificationsProvider, shownMessages)
        return ClearReadNotifications(
            matrixClientProvider = matrixClientProvider,
            readNotifications = readNotifications,
            shownMessages = shownMessages,
            missedMessages = MissedMessages(
                readNotifications = readNotifications,
                shownMessages = shownMessages,
                deviceSilence = DeviceSilence(FakeUserPushStoreFactory(), matrixClientProvider),
                fallbackNotificationFactory = FallbackNotificationFactory(FakeSystemClock()),
                notificationDrawerManager = createDrawerManager(),
            ),
            onRedactedEventReceived = DefaultOnRedactedEventReceived(shownMessages),
            opportunisticSyncTracker = tracker,
            appForegroundStateService = appForegroundStateService,
            dispatchers = testCoroutineDispatchers(),
            pushService = FakePushService(
                ensurePusherIsRegisteredResult = { registration },
                onServiceUnregisteredResult = { toldOfRegistration.add(it) },
            ),
        )
    }
}

private const val PUSH_RULES = """{"global": {"override": [{"rule_id": ".m.rule.master", "enabled": false, "actions": []}]}}"""
