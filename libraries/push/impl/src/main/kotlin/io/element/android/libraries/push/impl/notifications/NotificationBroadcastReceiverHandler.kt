/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.notifications

import android.content.Intent
import dev.zacsweers.metro.Inject
import io.element.android.libraries.core.extensions.flatMap
import io.element.android.libraries.core.log.logger.LoggerTag
import io.element.android.libraries.di.annotations.AppCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClientProvider
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.room.CreateTimelineParams
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.timeline.ReceiptType
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.preferences.api.store.SessionPreferencesStoreFactory
import io.element.android.libraries.push.api.notifications.NotificationCleaner
import io.element.android.libraries.push.impl.R
import io.element.android.libraries.push.impl.notifications.model.NotifiableMessageEvent
import io.element.android.libraries.push.impl.push.OnNotifiableEventReceived
import io.element.android.libraries.push.impl.telement.MessageToRead
import io.element.android.libraries.push.impl.telement.getMessagesToRead
import io.element.android.services.appnavstate.api.ActiveRoomsHolder
import io.element.android.services.toolbox.api.strings.StringProvider
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.UUID

private val loggerTag = LoggerTag("NotificationBroadcastReceiverHandler", LoggerTag.NotificationLoggerTag)

@Inject
class NotificationBroadcastReceiverHandler(
    @AppCoroutineScope
    private val appCoroutineScope: CoroutineScope,
    private val matrixClientProvider: MatrixClientProvider,
    private val sessionPreferencesStore: SessionPreferencesStoreFactory,
    private val notificationCleaner: NotificationCleaner,
    private val actionIds: NotificationActionIds,
    private val systemClock: SystemClock,
    private val onNotifiableEventReceived: OnNotifiableEventReceived,
    private val stringProvider: StringProvider,
    private val replyMessageExtractor: ReplyMessageExtractor,
    private val activeRoomsHolder: ActiveRoomsHolder,
) {
    fun onReceive(intent: Intent) {
        val sessionId = intent.getStringExtra(NotificationBroadcastReceiver.KEY_SESSION_ID)?.let(::SessionId) ?: return
        val roomId = intent.getStringExtra(NotificationBroadcastReceiver.KEY_ROOM_ID)?.let(::RoomId)
        val threadId = intent.getStringExtra(NotificationBroadcastReceiver.KEY_THREAD_ID)?.let(::ThreadId)
        val eventId = intent.getStringExtra(NotificationBroadcastReceiver.KEY_EVENT_ID)?.let(::EventId)

        Timber.tag(loggerTag.value).d("onReceive: ${intent.action} ${intent.data} for: ${roomId?.value}/${eventId?.value}")
        when (intent.action) {
            actionIds.smartReply -> if (roomId != null) {
                handleSmartReply(sessionId, roomId, eventId, threadId, intent)
            }
            // The system has closed it already, so what is on the screen by now is a newer one
            actionIds.dismissRoom,
            actionIds.dismissSummary,
            actionIds.dismissInvite,
            actionIds.dismissEvent -> notificationCleaner.onNotificationDismissed(sessionId)
            actionIds.markRoomRead -> if (roomId != null) {
                notificationCleaner.clearMessagesForRoom(sessionId, roomId)
                handleMarkAsRead(
                    sessionId = sessionId,
                    roomId = roomId,
                    threadIds = intent.getStringArrayExtra(NotificationBroadcastReceiver.KEY_THREAD_IDS).orEmpty().map(::ThreadId),
                    includesMainTimeline = intent.getBooleanExtra(NotificationBroadcastReceiver.KEY_MAIN_TIMELINE, true),
                    messages = intent.getMessagesToRead(),
                )
            }
            actionIds.join -> if (roomId != null) {
                notificationCleaner.clearMembershipNotificationForRoom(sessionId, roomId)
                handleJoinRoom(sessionId, roomId)
            }
            actionIds.reject -> if (roomId != null) {
                notificationCleaner.clearMembershipNotificationForRoom(sessionId, roomId)
                handleRejectRoom(sessionId, roomId)
            }
        }
    }

    private fun handleJoinRoom(sessionId: SessionId, roomId: RoomId) = appCoroutineScope.launch {
        val client = matrixClientProvider.getOrRestore(sessionId).getOrNull() ?: return@launch
        client.joinRoom(roomId)
    }

    private fun handleRejectRoom(sessionId: SessionId, roomId: RoomId) = appCoroutineScope.launch {
        val client = matrixClientProvider.getOrRestore(sessionId).getOrNull() ?: return@launch
        client.getRoom(roomId)?.leave()
    }

    @Suppress("unused")
    private fun handleMarkAsRead(
        sessionId: SessionId,
        roomId: RoomId,
        threadIds: List<ThreadId>,
        includesMainTimeline: Boolean,
        messages: List<MessageToRead>,
    ) = appCoroutineScope.launch {
        val client = matrixClientProvider.getOrRestore(sessionId).getOrNull() ?: return@launch
        val isSendPublicReadReceiptsEnabled = sessionPreferencesStore.get(
            sessionId = sessionId,
            // Make sure `sessionCoroutineScope` is used here, otherwise we'll have several instances using different coroutines,
            // and it will not work as expected.
            sessionCoroutineScope = client.sessionCoroutineScope,
        ).isSendPublicReadReceiptsEnabled().first()
        val receiptType = if (isSendPublicReadReceiptsEnabled) {
            ReceiptType.READ
        } else {
            ReceiptType.READ_PRIVATE
        }

        val (room, needsDestroy) = activeRoomsHolder.getActiveRoomMatching(sessionId, roomId)?.let { it to false }
            ?: client.getJoinedRoom(roomId)?.let { it to true }
            ?: return@launch
        // Telement: a chat's notification holds the messages of its threads too (TL-NTF-002)
        if (includesMainTimeline) {
            // With threads on, this timeline's receipt leaves out threads, so the SDK keeps the unread mark (TL-LST-014)
            room.setUnreadFlag(isUnread = false)
            room.markAsRead(room.liveTimeline, messages.filter { it.threadId == null }, receiptType, name = "room $roomId")
        }
        threadIds.forEach { threadId ->
            room.createTimeline(CreateTimelineParams.Threaded(threadId)).getOrNull()?.use { timeline ->
                room.markAsRead(timeline, messages.filter { it.threadId == threadId }, receiptType, name = "thread $threadId in room $roomId")
            }
        }

        if (needsDestroy) {
            room.destroy()
        }
    }

    /**
     * The SDK marks what this device has synced, and a message is on the screen before that: its push brings it, and the sync comes at
     * most once a minute. So [messages] that the timeline doesn't have get receipts of their own. Such a message can also be an edit, or
     * older than what is loaded, and some homeservers let a receipt go back, so all receipts go out in the order of the messages' times.
     */
    private suspend fun JoinedRoom.markAsRead(timeline: Timeline, messages: List<MessageToRead>, receiptType: ReceiptType, name: String) {
        // Asked before the first request, as the sync can bring the messages meanwhile
        val missing = messages.filterNot { timeline.isEventLoaded(it.eventId) }.sortedBy { it.timestamp }
        val latestEventId = if (missing.isEmpty()) null else timeline.getLatestEventId().getOrNull()
        val latestTimestamp = latestEventId?.let { getEventTimestamp(it).getOrNull() }
        val (older, newer) = missing.partition { latestTimestamp != null && it.timestamp < latestTimestamp }
        older.forEach { timeline.sendReceipt(it.eventId, receiptType, name) }
        timeline.markAsRead(receiptType)
            .onSuccess { Timber.d("Marked $name as read with receipt type $receiptType") }
            .onFailure { Timber.e(it, "Fails to mark $name as read with receipt type $receiptType") }
        newer.forEach { timeline.sendReceipt(it.eventId, receiptType, name) }
    }

    private suspend fun Timeline.sendReceipt(eventId: EventId, receiptType: ReceiptType, name: String) {
        sendReadReceipt(eventId, receiptType)
            .onSuccess { Timber.d("Marked $eventId, which isn't loaded, as read in $name") }
            .onFailure { Timber.e(it, "Fails to mark $eventId as read in $name") }
    }

    private fun handleSmartReply(
        sessionId: SessionId,
        roomId: RoomId,
        replyToEventId: EventId?,
        threadId: ThreadId?,
        intent: Intent,
    ) = appCoroutineScope.launch {
        val message = replyMessageExtractor.getReplyMessage(intent)
        if (message.isNullOrBlank()) {
            // ignore this event
            // Can this happen? should we update notification?
            return@launch
        }
        val client = matrixClientProvider.getOrRestore(sessionId).getOrNull() ?: return@launch
        val room = activeRoomsHolder.getActiveRoomMatching(sessionId, roomId) ?: client.getJoinedRoom(roomId)

        room?.let {
            sendMatrixEvent(
                sessionId = sessionId,
                roomId = roomId,
                replyToEventId = replyToEventId,
                threadId = threadId,
                room = it,
                message = message,
            )
        }
    }

    private suspend fun sendMatrixEvent(
        sessionId: SessionId,
        roomId: RoomId,
        threadId: ThreadId?,
        replyToEventId: EventId?,
        room: JoinedRoom,
        message: String,
    ) {
        // Create a new event to be displayed in the notification drawer, right now
        val notifiableMessageEvent = NotifiableMessageEvent(
            sessionId = sessionId,
            roomId = roomId,
            // Generate a Fake event id
            eventId = EventId("\$" + UUID.randomUUID().toString()),
            editedEventId = null,
            canBeReplaced = false,
            senderId = sessionId,
            noisy = false,
            timestamp = systemClock.epochMillis(),
            senderDisambiguatedDisplayName = room.getUpdatedMember(sessionId).getOrNull()
                ?.disambiguatedDisplayName
                ?: stringProvider.getString(R.string.notification_sender_me),
            body = message,
            imageUriString = null,
            imageMimeType = null,
            threadId = threadId,
            roomName = room.info().name,
            roomIsDm = room.isDm(),
            outGoingMessage = true,
        )
        onNotifiableEventReceived.onNotifiableEventsReceived(listOf(notifiableMessageEvent))

        when {
            threadId == null -> room.liveTimeline.sendMessage(
                body = message,
                htmlBody = null,
                intentionalMentions = emptyList()
            )
            replyToEventId != null -> room.liveTimeline.replyMessage(
                body = message,
                htmlBody = null,
                intentionalMentions = emptyList(),
                fromNotification = true,
                repliedToEventId = replyToEventId,
            )
            // Only the user's own reply is left in the notification, so there is no message to answer. It must not end up outside the thread
            else -> room.createTimeline(CreateTimelineParams.Threaded(threadId)).flatMap { timeline ->
                timeline.use { it.sendMessage(body = message, htmlBody = null, intentionalMentions = emptyList()) }
            }
        }.onFailure {
            Timber.e(it, "Failed to send smart reply message")
            onNotifiableEventReceived.onNotifiableEventsReceived(
                listOf(
                    notifiableMessageEvent.copy(
                        outGoingMessageFailed = true
                    )
                )
            )
        }
    }
}
