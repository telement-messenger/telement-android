/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationCompat.MessagingStyle
import dev.zacsweers.metro.Inject
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.push.impl.notifications.RoomEventGroupInfo
import io.element.android.libraries.push.impl.notifications.factories.PendingIntentFactory
import io.element.android.libraries.push.impl.notifications.factories.action.MarkAsReadActionFactory
import io.element.android.libraries.push.impl.notifications.factories.action.QuickReplyActionFactory

/**
 * What a chat's notification opens, replies to and marks as read. The messages of the chat's threads share it (TL-NTF-002),
 * so this follows the messages it shows: a thread when they are all in it, else the chat. A tap closes the notification
 * only when it opens all of them; else the opened timeline's leave it and the others stay (TL-NTF-001).
 */
@Inject
class ChatNotificationTarget(
    private val pendingIntentFactory: PendingIntentFactory,
    private val markAsReadActionFactory: MarkAsReadActionFactory,
    private val quickReplyActionFactory: QuickReplyActionFactory,
) {
    /** Sets what a tap opens and the actions of a notification that shows [messages], at the first of the new ones. */
    fun applyTo(
        builder: NotificationCompat.Builder,
        roomInfo: RoomEventGroupInfo,
        messages: List<MessagingStyle.Message>,
        newEventIds: Set<EventId>,
        canReply: Boolean,
    ) {
        // The user's own replies have a made-up event ID until they are synced
        val received = messages.filter { it.person != null }.ifEmpty { messages }
        val threadIds = received.mapNotNull { it.threadId }.distinct()
        val showsMainTimeline = received.any { it.threadId == null }
        val threadId = threadIds.singleOrNull().takeIf { !showsMainTimeline }
        val targeted = received.filter { it.person != null && it.threadId == threadId }.mapNotNull { it.eventId }
        val openAt = targeted.firstOrNull { it in newEventIds } ?: targeted.firstOrNull()
        val sessionId = roomInfo.sessionId
        val roomId = roomInfo.roomId
        builder
            .setContentIntent(
                if (threadId != null) {
                    pendingIntentFactory.createOpenThreadPendingIntent(sessionId, roomId, openAt, threadId)
                } else {
                    pendingIntentFactory.createOpenRoomPendingIntent(sessionId, roomId, openAt)
                }
            )
            .setAutoCancel(received.all { it.threadId == threadId })
            .clearActions()
            .addAction(markAsReadActionFactory.create(roomInfo, threadIds, showsMainTimeline, received.messagesToRead()))
        if (canReply) {
            builder.addAction(quickReplyActionFactory.create(roomInfo, targeted.lastOrNull(), threadId))
        }
    }

    /**
     * Up to two messages from others for each timeline: the newest one and the last one shown. They differ when one was delivered or fetched
     * late, or when a homeserver's clock is wrong, and then either can be the last one in the chat's order.
     */
    private fun List<MessagingStyle.Message>.messagesToRead(): List<MessageToRead> {
        return filter { it.person != null }
            .mapNotNull { message -> message.eventId?.let { MessageToRead(it, message.threadId, message.timestamp) } }
            .groupBy { it.threadId }
            .values
            .flatMap { messages -> setOf(messages.sortedBy { it.timestamp }.last(), messages.last()) }
    }
}
