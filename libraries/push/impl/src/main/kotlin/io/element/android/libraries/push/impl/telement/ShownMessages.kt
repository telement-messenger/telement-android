/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import android.app.Notification
import android.content.Context
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationCompat.MessagingStyle
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.push.api.notifications.NotificationIdProvider
import io.element.android.libraries.push.impl.notifications.ActiveNotificationsProvider
import io.element.android.libraries.push.impl.notifications.NotificationDisplayer
import io.element.android.libraries.push.impl.notifications.RoomEventGroupInfo
import io.element.android.libraries.push.impl.notifications.factories.DefaultNotificationCreator
import io.element.android.libraries.push.impl.notifications.factories.NotificationCreator
import io.element.android.services.toolbox.api.strings.StringProvider
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap

/** The messages of the notifications on the screen, which leave them one by one as they are read or deleted (TL-NTF-001). */
@SingleIn(AppScope::class)
@Inject
class ShownMessages(
    @ApplicationContext private val context: Context,
    private val activeNotificationsProvider: ActiveNotificationsProvider,
    private val notificationDisplayer: NotificationDisplayer,
    private val chatNotificationTarget: ChatNotificationTarget,
    private val stringProvider: StringProvider,
) {
    /** One for each account, so that one whose homeserver is slow holds back no other. */
    private val mutexes = ConcurrentHashMap<SessionId, Mutex>()

    /** Runs [post], which adds to an account's notifications, while nothing is removed from them: each would undo what the other does. */
    suspend fun whilePosting(sessionId: SessionId, post: suspend () -> Unit) = withLock(sessionId) { post() }

    private suspend fun withLock(sessionId: SessionId, block: suspend () -> Unit) = mutexes.getOrPut(sessionId) { Mutex() }.withLock { block() }

    /**
     * Removes the messages that match from a chat's notification. It shows the rest again without a sound, or closes when
     * no message from others is left, with the account's summary when that is all that remains.
     */
    suspend fun remove(sessionId: SessionId, roomId: RoomId, shouldRemove: (MessagingStyle.Message) -> Boolean) = withLock(sessionId) {
        activeNotificationsProvider.getMessageNotificationsForRoom(sessionId, roomId).forEach { shown ->
            remove(sessionId, roomId, shown, shouldRemove)
        }
    }

    /** Takes events out of the account's general notification, which closes with its last one. */
    suspend fun removeGeneral(sessionId: SessionId, eventIds: Set<EventId>) = removeGeneral(sessionId) { it.eventId in eventIds }

    suspend fun removeGeneral(sessionId: SessionId, shouldRemove: (GeneralEvent) -> Boolean) {
        withLock(sessionId) {
            activeNotificationsProvider.getFallbackNotification(sessionId)?.let { shown -> removeGeneral(sessionId, shown, shouldRemove) }
        }
    }

    private fun removeGeneral(sessionId: SessionId, shown: StatusBarNotification, shouldRemove: (GeneralEvent) -> Boolean) {
        val events = shown.notification.generalEvents()
        val left = events.filterNot(shouldRemove)
        if (left.size == events.size) return
        val count = shown.notification.generalEventCount() - (events.size - left.size)
        if (count == 0) {
            notificationDisplayer.cancelNotification(shown.tag, shown.id)
            cancelLoneSummary(sessionId, closed = shown)
        } else {
            val builder = NotificationCompat.Builder(context, shown.notification)
                .setGeneralEvents(left, count, stringProvider)
                .setOnlyAlertOnce(true)
            notificationDisplayer.showNotification(shown.tag, shown.id, builder.build())
        }
    }

    /** The messages from others in the account's notifications, by chat and in their order. */
    fun received(sessionId: SessionId): Map<RoomId, List<ShownMessage>> {
        val notificationId = NotificationIdProvider.getRoomMessagesNotificationId(sessionId)
        return activeNotificationsProvider.getNotificationsForSession(sessionId)
            .filter { it.id == notificationId }
            .mapNotNull { shown ->
                val roomId = shown.tag?.let(NotificationCreator::getMessageNotificationRoomId) ?: return@mapNotNull null
                val messages = MessagingStyle.extractMessagingStyleFromNotification(shown.notification)?.messages.orEmpty()
                    .filter { it.person != null }
                    .mapNotNull { message -> message.eventId?.let { ShownMessage(it, message.threadId, message.timestamp) } }
                    .distinctBy { it.eventId }
                (roomId to messages).takeIf { messages.isNotEmpty() }
            }
            .toMap()
    }

    /** The events of the account's general notification, by chat. */
    fun general(sessionId: SessionId): Map<RoomId, Set<EventId>> {
        return activeNotificationsProvider.getFallbackNotification(sessionId)?.notification?.generalEvents().orEmpty()
            .groupBy({ it.roomId }, { it.eventId })
            .mapValues { (_, eventIds) -> eventIds.toSet() }
    }

    /** Closes the notification of an invite, unless it is of a newer one by now, with the account's summary when that is all that remains. */
    suspend fun closeInvite(sessionId: SessionId, roomId: RoomId, postedAt: Long) = withLock(sessionId) {
        activeNotificationsProvider.getMembershipNotificationForRoom(sessionId, roomId).filter { it.postTime == postedAt }.forEach { shown ->
            notificationDisplayer.cancelNotification(shown.tag, shown.id)
            cancelLoneSummary(sessionId, closed = shown)
        }
    }

    private fun remove(sessionId: SessionId, roomId: RoomId, shown: StatusBarNotification, shouldRemove: (MessagingStyle.Message) -> Boolean) {
        val messagingStyle = MessagingStyle.extractMessagingStyleFromNotification(shown.notification)
        if (messagingStyle == null) {
            Timber.w("Unable to retrieve messaging style from notification")
            return
        }
        if (!messagingStyle.messages.removeAll { shouldRemove(it) }) return
        if (messagingStyle.messages.all { it.isOwnReply() }) {
            notificationDisplayer.cancelNotification(shown.tag, shown.id)
            cancelLoneSummary(sessionId, closed = shown)
        } else {
            val builder = NotificationCompat.Builder(context, shown.notification)
                .setStyle(messagingStyle)
                // It would keep the text of the last message, which may be the one that leaves
                .setTicker(null)
                .setOnlyAlertOnce(true)
            chatNotificationTarget.applyTo(
                builder = builder,
                roomInfo = RoomEventGroupInfo(sessionId = sessionId, roomId = roomId, roomDisplayName = messagingStyle.conversationTitle?.toString().orEmpty()),
                messages = messagingStyle.messages,
                newEventIds = emptySet(),
                canReply = shown.notification.hasReplyAction(),
            )
            notificationDisplayer.showNotification(shown.tag, shown.id, builder.build())
        }
    }

    private fun Notification.hasReplyAction(): Boolean = (0 until NotificationCompat.getActionCount(this)).any { index ->
        NotificationCompat.getAction(this, index)?.semanticAction == NotificationCompat.Action.SEMANTIC_ACTION_REPLY
    }

    /** The system may still list the closed notification, as it closes it in the background. */
    private fun cancelLoneSummary(sessionId: SessionId, closed: StatusBarNotification) {
        val summaryId = NotificationIdProvider.getSummaryNotificationId(sessionId)
        val left = activeNotificationsProvider.getNotificationsForSession(sessionId).filterNot { it.tag == closed.tag && it.id == closed.id }
        if (left.singleOrNull()?.id == summaryId) {
            notificationDisplayer.cancelNotification(null, summaryId)
        }
    }

    /** A reply sent from the notification, which has no person. One that failed to be sent has no event ID and stays. */
    private fun MessagingStyle.Message.isOwnReply() = person == null && eventId != null
}

/**
 * Adds a message. At the system's limit the oldest that can go makes room: the newest one from someone else in each
 * timeline stays, or nothing would be left of an unread thread (TL-NTF-001).
 */
internal fun MessagingStyle.addMessageKeepingTimelines(message: MessagingStyle.Message) {
    while (messages.size >= MessagingStyle.MAXIMUM_RETAINED_MESSAGES) {
        val oldestToGo = messages.indices.firstOrNull { index ->
            val shown = messages[index]
            shown.person == null || (messages.drop(index + 1) + message).any { it.person != null && it.threadId == shown.threadId }
        }
        messages.removeAt(oldestToGo ?: 0)
    }
    addMessage(message)
}

/**
 * A message from someone else in a chat's notification.
 * @property eventId the message.
 * @property threadId the thread it is in, or null for one outside threads.
 * @property timestamp when it was sent.
 */
data class ShownMessage(
    val eventId: EventId,
    val threadId: ThreadId?,
    val timestamp: Long,
)

/** The event a message in a notification shows. */
internal val MessagingStyle.Message.eventId: EventId?
    get() = extras.getString(DefaultNotificationCreator.MESSAGE_EVENT_ID)?.let(::EventId)

/** The thread a message in a notification is in, or null for one outside threads. */
internal val MessagingStyle.Message.threadId: ThreadId?
    get() = extras.getString(DefaultNotificationCreator.MESSAGE_THREAD_ID)?.let(::ThreadId)
