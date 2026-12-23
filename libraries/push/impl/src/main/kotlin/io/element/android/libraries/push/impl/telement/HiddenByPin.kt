/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat.MessagingStyle
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.push.api.notifications.NotificationIdProvider
import io.element.android.libraries.push.impl.notifications.factories.DefaultNotificationCreator
import io.element.android.libraries.push.impl.notifications.factories.NotificationCreator
import io.element.android.libraries.push.impl.notifications.model.FallbackNotifiableEvent

/** The messages or the invite this notification shows, for the general one, which replaces it once an app PIN is set (TL-NTF-001). */
internal fun StatusBarNotification.eventsHiddenByPin(sessionId: SessionId): List<FallbackNotifiableEvent> {
    val roomId = tag?.let(NotificationCreator::getMessageNotificationRoomId) ?: return emptyList()
    val eventIds = when (id) {
        NotificationIdProvider.getRoomMessagesNotificationId(sessionId) ->
            MessagingStyle.extractMessagingStyleFromNotification(notification)?.messages.orEmpty().filter { it.person != null }.mapNotNull { it.eventId }
        NotificationIdProvider.getRoomInvitationNotificationId(sessionId) ->
            listOfNotNull(notification.extras.getString(DefaultNotificationCreator.MESSAGE_EVENT_ID)?.let(::EventId))
        else -> emptyList()
    }
    return eventIds.distinct().map { eventId ->
        FallbackNotifiableEvent(
            sessionId = sessionId,
            roomId = roomId,
            eventId = eventId,
            editedEventId = null,
            description = null,
            canBeReplaced = false,
            isRedacted = false,
            isUpdated = false,
            noisy = false,
            timestamp = postTime,
            cause = null,
        )
    }
}
