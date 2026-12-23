/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import android.content.Context
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationCompat.MessagingStyle
import dev.zacsweers.metro.Inject
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.push.api.notifications.NotificationIdProvider
import io.element.android.libraries.push.impl.notifications.ActiveNotificationsProvider
import io.element.android.libraries.push.impl.notifications.NotificationDisplayer
import io.element.android.libraries.push.impl.notifications.factories.DefaultNotificationCreator
import timber.log.Timber

/** Takes messages out of the notifications on the screen (TL-NTF-001). */
@Inject
class ShownMessages(
    @ApplicationContext private val context: Context,
    private val activeNotificationsProvider: ActiveNotificationsProvider,
    private val notificationDisplayer: NotificationDisplayer,
) {
    /**
     * Removes the messages that match from a chat's notifications, its threads' too. A notification shows the rest again
     * without a sound, or closes when no message from others is left, with the account's summary when that is all that
     * remains.
     */
    fun remove(sessionId: SessionId, roomId: RoomId, shouldRemove: (MessagingStyle.Message) -> Boolean) {
        activeNotificationsProvider.getAllMessageNotificationsForRoom(sessionId, roomId).forEach { shown ->
            remove(sessionId, shown, shouldRemove)
        }
    }

    private fun remove(sessionId: SessionId, shown: StatusBarNotification, shouldRemove: (MessagingStyle.Message) -> Boolean) {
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
            notificationDisplayer.showNotification(
                shown.tag,
                shown.id,
                NotificationCompat.Builder(context, shown.notification)
                    .setStyle(messagingStyle)
                    // It would keep the text of the last message, which may be the one that leaves
                    .setTicker(null)
                    .setOnlyAlertOnce(true)
                    .build()
            )
        }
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

/** The event a message in a notification shows. */
internal val MessagingStyle.Message.eventId: EventId?
    get() = extras.getString(DefaultNotificationCreator.MESSAGE_EVENT_ID)?.let(::EventId)
