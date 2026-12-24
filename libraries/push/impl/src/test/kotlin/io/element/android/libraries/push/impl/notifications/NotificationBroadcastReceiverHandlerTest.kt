/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.notifications

import android.content.Intent
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.room.CreateTimelineParams
import io.element.android.libraries.matrix.api.room.IntentionalMention
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.timeline.MsgType
import io.element.android.libraries.matrix.api.timeline.ReceiptType
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.AN_EVENT_ID_3
import io.element.android.libraries.matrix.test.AN_EXCEPTION
import io.element.android.libraries.matrix.test.A_MESSAGE
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_THREAD_ID
import io.element.android.libraries.matrix.test.A_THREAD_ID_2
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.FakeMatrixClientProvider
import io.element.android.libraries.matrix.test.core.aBuildMeta
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.aRoomMember
import io.element.android.libraries.matrix.test.timeline.FakeTimeline
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import io.element.android.libraries.preferences.api.store.SessionPreferencesStoreFactory
import io.element.android.libraries.preferences.test.FakeSessionPreferencesStoreFactory
import io.element.android.libraries.preferences.test.InMemorySessionPreferencesStore
import io.element.android.libraries.push.api.notifications.NotificationCleaner
import io.element.android.libraries.push.impl.notifications.model.NotifiableEvent
import io.element.android.libraries.push.impl.notifications.model.NotifiableMessageEvent
import io.element.android.libraries.push.impl.push.FakeOnNotifiableEventReceived
import io.element.android.libraries.push.impl.push.OnNotifiableEventReceived
import io.element.android.libraries.push.impl.telement.MessageToRead
import io.element.android.libraries.push.impl.telement.putMessagesToRead
import io.element.android.libraries.push.test.notifications.FakeNotificationCleaner
import io.element.android.services.appnavstate.api.ActiveRoomsHolder
import io.element.android.services.appnavstate.impl.DefaultActiveRoomsHolder
import io.element.android.services.toolbox.api.strings.StringProvider
import io.element.android.services.toolbox.api.systemclock.SystemClock
import io.element.android.services.toolbox.test.strings.FakeStringProvider
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.lambda.lambdaError
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
@ExperimentalCoroutinesApi
class NotificationBroadcastReceiverHandlerTest : RobolectricTest() {
    private val actionIds = NotificationActionIds(aBuildMeta())

    @Test
    fun `When no sessionId, nothing happen`() = runTest {
        val sut = createNotificationBroadcastReceiverHandler()
        sut.onReceive(
            createIntent(
                action = actionIds.join,
                sessionId = null
            ),
        )
    }

    @Test
    fun `Test dismiss - only the lone summary may go, as anything on the screen is newer`() = runTest {
        for (action in listOf(actionIds.dismissRoom, actionIds.dismissSummary, actionIds.dismissInvite, actionIds.dismissEvent)) {
            val onNotificationDismissedLambda = lambdaRecorder<SessionId, Unit> { }
            val sut = createNotificationBroadcastReceiverHandler(
                notificationCleaner = FakeNotificationCleaner(onNotificationDismissedLambda = onNotificationDismissedLambda)
            )
            sut.onReceive(createIntent(action = action, roomId = A_ROOM_ID))
            onNotificationDismissedLambda.assertions().isCalledOnce().with(value(A_SESSION_ID))
        }
    }

    @Test
    fun `Test mark room as read without room`() = runTest {
        val sut = createNotificationBroadcastReceiverHandler()
        sut.onReceive(
            createIntent(
                action = actionIds.markRoomRead,
            ),
        )
    }

    @Test
    fun `Test mark room as read, send public RR`() {
        testMarkRoomAsRead(
            isSendPublicReadReceiptsEnabled = true,
            expectedReceiptType = ReceiptType.READ
        )
    }

    @Test
    fun `Test mark room as read, send private RR`() {
        testMarkRoomAsRead(
            isSendPublicReadReceiptsEnabled = false,
            expectedReceiptType = ReceiptType.READ_PRIVATE
        )
    }

    private fun testMarkRoomAsRead(
        isSendPublicReadReceiptsEnabled: Boolean,
        expectedReceiptType: ReceiptType,
    ) = runTest {
        val getLambda = lambdaRecorder<SessionId, CoroutineScope, SessionPreferencesStore> { _, _ ->
            InMemorySessionPreferencesStore(
                isSendPublicReadReceiptsEnabled = isSendPublicReadReceiptsEnabled
            )
        }
        val sessionPreferencesStore = FakeSessionPreferencesStoreFactory(
            getLambda = getLambda
        )
        val clearMessagesForRoomLambda = lambdaRecorder<SessionId, RoomId, Unit> { _, _ -> }
        val markAsReadResult = lambdaRecorder<ReceiptType, Result<Unit>> { Result.success(Unit) }
        val timeline = FakeTimeline(markAsReadResult = markAsReadResult)
        val baseRoom = FakeBaseRoom()
        val joinedRoom = FakeJoinedRoom(
            baseRoom = baseRoom,
            liveTimeline = timeline,
            createTimelineResult = { Result.success(timeline) },
        )
        val fakeNotificationCleaner = FakeNotificationCleaner(
            clearMessagesForRoomLambda = clearMessagesForRoomLambda,
        )
        val sut = createNotificationBroadcastReceiverHandler(
            sessionPreferencesStore = sessionPreferencesStore,
            joinedRoom = joinedRoom,
            notificationCleaner = fakeNotificationCleaner
        )
        sut.onReceive(
            createIntent(
                action = actionIds.markRoomRead,
                roomId = A_ROOM_ID,
            ),
        )
        runCurrent()
        clearMessagesForRoomLambda.assertions()
            .isCalledOnce()
            .with(value(A_SESSION_ID), value(A_ROOM_ID))
        markAsReadResult.assertions().isCalledOnce().with(value(expectedReceiptType))
        assertThat(baseRoom.setUnreadFlagCalls).containsExactly(false)
    }

    // Telement: a chat's notification holds the messages of its threads too (TL-NTF-002)
    @Test
    fun `Test mark threads as read keeps the room's unread mark and main timeline`() = runTest {
        val markedAsRead = testMarkShownTimelinesAsRead(threadIds = listOf(A_THREAD_ID, A_THREAD_ID_2), includesMainTimeline = false)
        assertThat(markedAsRead.threadIds).containsExactly(A_THREAD_ID, A_THREAD_ID_2).inOrder()
        assertThat(markedAsRead.isMainTimelineMarked).isFalse()
        assertThat(markedAsRead.setUnreadFlagCalls).isEmpty()
    }

    @Test
    fun `Test mark as read covers the main timeline and the threads the notification shows`() = runTest {
        val markedAsRead = testMarkShownTimelinesAsRead(threadIds = listOf(A_THREAD_ID), includesMainTimeline = true)
        assertThat(markedAsRead.threadIds).containsExactly(A_THREAD_ID)
        assertThat(markedAsRead.isMainTimelineMarked).isTrue()
        assertThat(markedAsRead.setUnreadFlagCalls).containsExactly(false)
    }

    private data class MarkedAsRead(
        val threadIds: List<ThreadId>,
        val isMainTimelineMarked: Boolean,
        val setUnreadFlagCalls: List<Boolean>,
    )

    private fun TestScope.testMarkShownTimelinesAsRead(threadIds: List<ThreadId>, includesMainTimeline: Boolean): MarkedAsRead {
        val clearMessagesForRoomLambda = lambdaRecorder<SessionId, RoomId, Unit> { _, _ -> }
        val markedThreadIds = mutableListOf<ThreadId>()
        var isMainTimelineMarked = false
        val baseRoom = FakeBaseRoom()
        val sut = createNotificationBroadcastReceiverHandler(
            sessionPreferencesStore = FakeSessionPreferencesStoreFactory(
                getLambda = lambdaRecorder<SessionId, CoroutineScope, SessionPreferencesStore> { _, _ -> InMemorySessionPreferencesStore() },
            ),
            joinedRoom = FakeJoinedRoom(
                baseRoom = baseRoom,
                liveTimeline = FakeTimeline(
                    markAsReadResult = {
                        isMainTimelineMarked = true
                        Result.success(Unit)
                    }
                ),
                createTimelineResult = { params ->
                    val threadId = (params as CreateTimelineParams.Threaded).threadRootEventId
                    Result.success(
                        FakeTimeline(
                            markAsReadResult = {
                                markedThreadIds.add(threadId)
                                Result.success(Unit)
                            }
                        )
                    )
                },
            ),
            notificationCleaner = FakeNotificationCleaner(clearMessagesForRoomLambda = clearMessagesForRoomLambda),
        )
        sut.onReceive(
            createIntent(action = actionIds.markRoomRead, roomId = A_ROOM_ID).apply {
                putExtra(NotificationBroadcastReceiver.KEY_THREAD_IDS, threadIds.map { it.value }.toTypedArray())
                putExtra(NotificationBroadcastReceiver.KEY_MAIN_TIMELINE, includesMainTimeline)
            },
        )
        advanceUntilIdle()
        clearMessagesForRoomLambda.assertions().isCalledOnce().with(value(A_SESSION_ID), value(A_ROOM_ID))
        return MarkedAsRead(markedThreadIds, isMainTimelineMarked, baseRoom.setUnreadFlagCalls)
    }

    @Test
    fun `Test join room without room`() = runTest {
        val sut = createNotificationBroadcastReceiverHandler()
        sut.onReceive(
            createIntent(
                action = actionIds.join,
            ),
        )
    }

    @Test
    fun `Test join room`() = runTest {
        val joinRoom = lambdaRecorder<RoomId, Result<RoomInfo?>> { _ -> Result.success(null) }
        val clearMembershipNotificationForRoomLambda = lambdaRecorder<SessionId, RoomId, Unit> { _, _ -> }
        val fakeNotificationCleaner = FakeNotificationCleaner(
            clearMembershipNotificationForRoomLambda = clearMembershipNotificationForRoomLambda,
        )
        val sut = createNotificationBroadcastReceiverHandler(
            joinRoom = joinRoom,
            notificationCleaner = fakeNotificationCleaner,
        )
        sut.onReceive(
            createIntent(
                action = actionIds.join,
                roomId = A_ROOM_ID,
            ),
        )
        runCurrent()
        joinRoom.assertions()
            .isCalledOnce()
            .with(value(A_ROOM_ID))
        clearMembershipNotificationForRoomLambda.assertions()
            .isCalledOnce()
            .with(value(A_SESSION_ID), value(A_ROOM_ID))
    }

    @Test
    fun `Test reject room without room`() = runTest {
        val sut = createNotificationBroadcastReceiverHandler()
        sut.onReceive(
            createIntent(
                action = actionIds.reject,
            ),
        )
    }

    @Test
    fun `Test reject room`() = runTest {
        val leaveRoom = lambdaRecorder<Result<Unit>> { Result.success(Unit) }
        val joinedRoom = FakeJoinedRoom(
            baseRoom = FakeBaseRoom(leaveRoomLambda = leaveRoom),
        )
        val clearMembershipNotificationForRoomLambda = lambdaRecorder<SessionId, RoomId, Unit> { _, _ -> }
        val fakeNotificationCleaner = FakeNotificationCleaner(
            clearMembershipNotificationForRoomLambda = clearMembershipNotificationForRoomLambda,
        )
        val sut = createNotificationBroadcastReceiverHandler(
            joinedRoom = joinedRoom,
            notificationCleaner = fakeNotificationCleaner
        )
        sut.onReceive(
            createIntent(
                action = actionIds.reject,
                roomId = A_ROOM_ID,
            ),
        )
        runCurrent()
        clearMembershipNotificationForRoomLambda.assertions()
            .isCalledOnce()
            .with(value(A_SESSION_ID), value(A_ROOM_ID))

        advanceUntilIdle()

        leaveRoom.assertions()
            .isCalledOnce()
            .with()
    }

    @Test
    fun `Test send reply without room`() = runTest {
        val sut = createNotificationBroadcastReceiverHandler()
        sut.onReceive(
            createIntent(
                action = actionIds.smartReply,
            ),
        )
    }

    @Test
    fun `Test send reply`() = runTest {
        val sendMessage = lambdaRecorder<String, String?, List<IntentionalMention>, MsgType, Boolean, Result<Unit>> { _, _, _, _, _ -> Result.success(Unit) }
        val replyMessage =
            lambdaRecorder<EventId?, String, String?, List<IntentionalMention>, Boolean, MsgType, Result<Unit>> { _, _, _, _, _, _ -> Result.success(Unit) }
        val liveTimeline = FakeTimeline().apply {
            sendMessageLambda = sendMessage
            replyMessageLambda = replyMessage
        }
        val joinedRoom = FakeJoinedRoom(
            liveTimeline = liveTimeline,
            baseRoom = FakeBaseRoom(getUpdatedMemberResult = { Result.success(aRoomMember()) }),
        ).apply {
            givenRoomInfo(
                aRoomInfo(
                    isDirect = true,
                    activeMembersCount = 2,
                )
            )
        }
        val onNotifiableEventsReceivedResult = lambdaRecorder<List<NotifiableEvent>, Unit> { _ -> }
        val onNotifiableEventReceived = FakeOnNotifiableEventReceived(onNotifiableEventsReceivedResult = onNotifiableEventsReceivedResult)
        val sut = createNotificationBroadcastReceiverHandler(
            joinedRoom = joinedRoom,
            onNotifiableEventReceived = onNotifiableEventReceived,
            replyMessageExtractor = FakeReplyMessageExtractor(A_MESSAGE)
        )
        sut.onReceive(
            createIntent(
                action = actionIds.smartReply,
                roomId = A_ROOM_ID,
            ),
        )
        advanceUntilIdle()
        sendMessage.assertions()
            .isCalledOnce()
            .with(
                value(A_MESSAGE),
                value(null),
                value(emptyList<IntentionalMention>()),
                value(MsgType.MSG_TYPE_TEXT),
                value(false),
            )
        onNotifiableEventsReceivedResult.assertions()
            .isCalledOnce()
        replyMessage.assertions()
            .isNeverCalled()
    }

    @Test
    fun `Test send reply blank message`() = runTest {
        val sendMessage = lambdaRecorder<String, String?, List<IntentionalMention>, MsgType, Boolean, Result<Unit>> { _, _, _, _, _ -> Result.success(Unit) }
        val liveTimeline = FakeTimeline().apply {
            sendMessageLambda = sendMessage
        }
        val joinedRoom = FakeJoinedRoom(
            liveTimeline = liveTimeline
        )
        val sut = createNotificationBroadcastReceiverHandler(
            joinedRoom = joinedRoom,
            replyMessageExtractor = FakeReplyMessageExtractor("   "),
        )
        sut.onReceive(
            createIntent(
                action = actionIds.smartReply,
                roomId = A_ROOM_ID,
            ),
        )
        runCurrent()
        sendMessage.assertions()
            .isNeverCalled()
    }

    @Test
    fun `Test send reply to thread`() = runTest {
        val sendMessage = lambdaRecorder<String, String?, List<IntentionalMention>, MsgType, Boolean, Result<Unit>> { _, _, _, _, _ -> Result.success(Unit) }
        val replyMessage =
            lambdaRecorder<EventId?, String, String?, List<IntentionalMention>, Boolean, MsgType, Result<Unit>> { _, _, _, _, _, _ -> Result.success(Unit) }
        val liveTimeline = FakeTimeline().apply {
            sendMessageLambda = sendMessage
            replyMessageLambda = replyMessage
        }
        val joinedRoom = FakeJoinedRoom(
            liveTimeline = liveTimeline,
            baseRoom = FakeBaseRoom(getUpdatedMemberResult = { Result.success(aRoomMember()) }),
        ).apply {
            givenRoomInfo(
                aRoomInfo(
                    isDirect = true,
                    activeMembersCount = 2,
                )
            )
        }
        val onNotifiableEventsReceivedResult = lambdaRecorder<List<NotifiableEvent>, Unit> { _ -> }
        val onNotifiableEventReceived = FakeOnNotifiableEventReceived(onNotifiableEventsReceivedResult = onNotifiableEventsReceivedResult)
        val sut = createNotificationBroadcastReceiverHandler(
            joinedRoom = joinedRoom,
            onNotifiableEventReceived = onNotifiableEventReceived,
            replyMessageExtractor = FakeReplyMessageExtractor(A_MESSAGE)
        )
        sut.onReceive(
            createIntent(
                action = actionIds.smartReply,
                roomId = A_ROOM_ID,
                eventId = AN_EVENT_ID,
                threadId = A_THREAD_ID,
            ),
        )
        runCurrent()
        sendMessage.assertions()
            .isNeverCalled()
        onNotifiableEventsReceivedResult.assertions()
            .isCalledOnce()
        replyMessage.assertions()
            .isCalledOnce()
            .with(
                value(AN_EVENT_ID),
                value(A_MESSAGE),
                value(null),
                value(emptyList<IntentionalMention>()),
                value(true),
                value(MsgType.MSG_TYPE_TEXT),
            )
    }

    @Test
    fun `Test send reply to a thread without a message to answer, never outside the thread`() = runTest {
        for (canCreateTimeline in listOf(true, false)) {
            val sent = mutableListOf<String>()
            val threadTimeline = FakeTimeline().apply {
                sendMessageLambda = { body, _, _, _, _ ->
                    sent.add(body)
                    Result.success(Unit)
                }
            }
            val createdFor = mutableListOf<CreateTimelineParams>()
            val shown = mutableListOf<NotifiableMessageEvent>()
            val sut = createNotificationBroadcastReceiverHandler(
                // The live timeline fails the test when something is sent there
                joinedRoom = FakeJoinedRoom(
                    baseRoom = FakeBaseRoom(getUpdatedMemberResult = { Result.success(aRoomMember()) }),
                    liveTimeline = FakeTimeline(),
                    createTimelineResult = { params ->
                        createdFor.add(params)
                        if (canCreateTimeline) Result.success(threadTimeline) else Result.failure(AN_EXCEPTION)
                    },
                ),
                onNotifiableEventReceived = FakeOnNotifiableEventReceived { events -> shown += events.filterIsInstance<NotifiableMessageEvent>() },
                replyMessageExtractor = FakeReplyMessageExtractor(A_MESSAGE),
            )
            sut.onReceive(createIntent(action = actionIds.smartReply, roomId = A_ROOM_ID, threadId = A_THREAD_ID))
            advanceUntilIdle()
            assertThat(createdFor).containsExactly(CreateTimelineParams.Threaded(A_THREAD_ID))
            assertThat(sent).isEqualTo(if (canCreateTimeline) listOf(A_MESSAGE) else emptyList<String>())
            assertThat(threadTimeline.closeCounter).isEqualTo(if (canCreateTimeline) 1 else 0)
            assertThat(shown.map { it.outGoingMessageFailed }).isEqualTo(if (canCreateTimeline) listOf(false) else listOf(false, true))
        }
    }

    @Test
    fun `Test mark as read covers messages that aren't synced yet, each in its timeline`() {
        val messages = listOf(
            MessageToRead(AN_EVENT_ID, threadId = null, timestamp = 1),
            MessageToRead(AN_EVENT_ID_2, A_THREAD_ID, timestamp = 1),
            MessageToRead(AN_EVENT_ID_3, A_THREAD_ID_2, timestamp = 1),
        )
        assertThat(testReceipts(messages, loaded = { setOf(AN_EVENT_ID, AN_EVENT_ID_2) })).containsExactly(
            "live marked with READ",
            "$A_THREAD_ID marked with READ",
            "$A_THREAD_ID_2 marked with READ",
            "$A_THREAD_ID_2 receipt on $AN_EVENT_ID_3 with READ",
        ).inOrder()
        assertThat(testReceipts(messages, isPublic = false)).containsExactly(
            "live marked with READ_PRIVATE",
            "live receipt on $AN_EVENT_ID with READ_PRIVATE",
            "$A_THREAD_ID marked with READ_PRIVATE",
            "$A_THREAD_ID receipt on $AN_EVENT_ID_2 with READ_PRIVATE",
            "$A_THREAD_ID_2 marked with READ_PRIVATE",
            "$A_THREAD_ID_2 receipt on $AN_EVENT_ID_3 with READ_PRIVATE",
        ).inOrder()
    }

    @Test
    fun `Test mark as read sends receipts in the order of the messages' times`() {
        val older = MessageToRead(AN_EVENT_ID, threadId = null, timestamp = 1)
        val newer = MessageToRead(AN_EVENT_ID_2, threadId = null, timestamp = 3)
        val receiptOnOlder = "live receipt on $AN_EVENT_ID with READ"
        val receiptOnNewer = "live receipt on $AN_EVENT_ID_2 with READ"
        val marked = "live marked with READ"
        // An old mention that isn't loaded, or an edit, never takes the receipt back
        assertThat(testReceipts(listOf(older), latestTimestamp = { Result.success(2) })).containsExactly(receiptOnOlder, marked).inOrder()
        assertThat(testReceipts(listOf(newer), latestTimestamp = { Result.success(2) })).containsExactly(marked, receiptOnNewer).inOrder()
        // Shown in another order than their times say
        assertThat(testReceipts(listOf(newer, older), latestTimestamp = { Result.success(2) }))
            .containsExactly(receiptOnOlder, marked, receiptOnNewer)
            .inOrder()
        // The clock of the synced one's homeserver is fast
        assertThat(testReceipts(listOf(newer, older), loaded = { setOf(AN_EVENT_ID_2) }, latestTimestamp = { Result.success(3) }))
            .containsExactly(receiptOnOlder, marked)
            .inOrder()
    }

    @Test
    fun `Test mark as read sends the receipt of a shown message last when the time of what is synced isn't known`() {
        val message = MessageToRead(AN_EVENT_ID_2, A_THREAD_ID, timestamp = 1)
        for (latestTimestamp in listOf(null, { Result.failure<Long>(AN_EXCEPTION) })) {
            assertThat(testReceipts(listOf(message), latestTimestamp = latestTimestamp)).containsExactly(
                "live marked with READ",
                "$A_THREAD_ID marked with READ",
                "$A_THREAD_ID receipt on $AN_EVENT_ID_2 with READ",
            ).inOrder()
        }
    }

    @Test
    fun `Test mark as read covers a message that is synced during the request`() {
        val loaded = mutableSetOf<EventId>()
        val receipts = testReceipts(
            messages = listOf(MessageToRead(AN_EVENT_ID, threadId = null, timestamp = 1)),
            loaded = { loaded },
            markAsReadResult = {
                loaded += AN_EVENT_ID
                Result.success(Unit)
            },
        )
        assertThat(receipts).containsExactly("live marked with READ", "live receipt on $AN_EVENT_ID with READ").inOrder()
    }

    @Test
    fun `Test mark as read goes on when a request fails`() {
        val messages = listOf(
            MessageToRead(AN_EVENT_ID, threadId = null, timestamp = 1),
            MessageToRead(AN_EVENT_ID_2, threadId = null, timestamp = 3),
        )
        val receipts = testReceipts(
            messages = messages,
            latestTimestamp = { Result.success(2) },
            markAsReadResult = { Result.failure(AN_EXCEPTION) },
            sendReadReceiptResult = { Result.failure(AN_EXCEPTION) },
        )
        assertThat(receipts).hasSize(3)
    }

    @Test
    fun `Test mark as read from a notification of an older version marks what is synced`() {
        assertThat(testReceipts(messages = null)).containsExactly("live marked with READ")
    }

    /** What is sent for [messages], or for a notification that doesn't tell them. The timelines are empty without [latestTimestamp]. */
    private fun testReceipts(
        messages: List<MessageToRead>?,
        isPublic: Boolean = true,
        loaded: () -> Set<EventId> = { emptySet() },
        latestTimestamp: (() -> Result<Long>)? = null,
        markAsReadResult: () -> Result<Unit> = { Result.success(Unit) },
        sendReadReceiptResult: () -> Result<Unit> = { Result.success(Unit) },
    ): List<String> {
        val receipts = mutableListOf<String>()
        val latestEventId = EventId("\$latest")
        fun timeline(name: String) = FakeTimeline(
            markAsReadResult = { type ->
                receipts += "$name marked with $type"
                markAsReadResult()
            },
            sendReadReceiptLambda = { eventId, type ->
                receipts += "$name receipt on $eventId with $type"
                sendReadReceiptResult()
            },
            getLatestEventIdResult = { Result.success(latestEventId.takeIf { latestTimestamp != null }) },
        ).apply { isEventLoadedLambda = { it in loaded() } }
        runTest {
            val sut = createNotificationBroadcastReceiverHandler(
                sessionPreferencesStore = FakeSessionPreferencesStoreFactory(
                    getLambda = lambdaRecorder<SessionId, CoroutineScope, SessionPreferencesStore> { _, _ ->
                        InMemorySessionPreferencesStore(isSendPublicReadReceiptsEnabled = isPublic)
                    },
                ),
                joinedRoom = FakeJoinedRoom(
                    baseRoom = FakeBaseRoom(
                        getEventTimestampResult = { eventId ->
                            assertThat(eventId).isEqualTo(latestEventId)
                            checkNotNull(latestTimestamp)()
                        },
                    ),
                    liveTimeline = timeline("live"),
                    createTimelineResult = { params -> Result.success(timeline((params as CreateTimelineParams.Threaded).threadRootEventId.value)) },
                ),
                notificationCleaner = FakeNotificationCleaner(clearMessagesForRoomLambda = { _, _ -> }),
            )
            val intent = createIntent(action = actionIds.markRoomRead, roomId = A_ROOM_ID)
            if (messages != null) {
                intent.putExtra(NotificationBroadcastReceiver.KEY_THREAD_IDS, messages.mapNotNull { it.threadId?.value }.toTypedArray())
                intent.putMessagesToRead(messages)
            }
            sut.onReceive(intent)
            advanceUntilIdle()
        }
        return receipts
    }

    private fun createIntent(
        action: String,
        sessionId: SessionId? = A_SESSION_ID,
        roomId: RoomId? = null,
        eventId: EventId? = null,
        threadId: ThreadId? = null,
    ) = Intent(action).apply {
        putExtra(NotificationBroadcastReceiver.KEY_SESSION_ID, sessionId?.value)
        putExtra(NotificationBroadcastReceiver.KEY_ROOM_ID, roomId?.value)
        putExtra(NotificationBroadcastReceiver.KEY_THREAD_ID, threadId?.value)
        putExtra(NotificationBroadcastReceiver.KEY_EVENT_ID, eventId?.value)
    }

    private fun TestScope.createNotificationBroadcastReceiverHandler(
        joinedRoom: FakeJoinedRoom? = FakeJoinedRoom(),
        joinRoom: (RoomId) -> Result<RoomInfo?> = { lambdaError() },
        matrixClient: MatrixClient? = FakeMatrixClient().apply {
            givenGetRoomResult(A_ROOM_ID, joinedRoom)
            joinRoomLambda = joinRoom
        },
        sessionPreferencesStore: SessionPreferencesStoreFactory = FakeSessionPreferencesStoreFactory(),
        notificationCleaner: NotificationCleaner = FakeNotificationCleaner(),
        systemClock: SystemClock = FakeSystemClock(),
        onNotifiableEventReceived: OnNotifiableEventReceived = FakeOnNotifiableEventReceived(),
        stringProvider: StringProvider = FakeStringProvider(),
        replyMessageExtractor: ReplyMessageExtractor = FakeReplyMessageExtractor(),
        activeRoomsHolder: ActiveRoomsHolder = DefaultActiveRoomsHolder(),
    ): NotificationBroadcastReceiverHandler {
        return NotificationBroadcastReceiverHandler(
            appCoroutineScope = this,
            matrixClientProvider = FakeMatrixClientProvider {
                if (matrixClient == null) {
                    Result.failure(Exception("No matrix client"))
                } else {
                    Result.success(matrixClient)
                }
            },
            sessionPreferencesStore = sessionPreferencesStore,
            notificationCleaner = notificationCleaner,
            actionIds = actionIds,
            systemClock = systemClock,
            onNotifiableEventReceived = onNotifiableEventReceived,
            stringProvider = stringProvider,
            replyMessageExtractor = replyMessageExtractor,
            activeRoomsHolder = activeRoomsHolder,
        )
    }
}
