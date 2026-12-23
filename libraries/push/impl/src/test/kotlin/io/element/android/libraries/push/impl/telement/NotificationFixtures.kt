/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import androidx.core.app.NotificationCompat.MessagingStyle
import androidx.core.app.Person
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_TIMESTAMP
import io.element.android.libraries.matrix.test.A_USER_ID_2
import io.element.android.libraries.matrix.test.A_USER_NAME_2
import io.element.android.libraries.matrix.test.core.aBuildMeta
import io.element.android.libraries.push.impl.notifications.ActiveNotificationsProvider
import io.element.android.libraries.push.impl.notifications.NotificationActionIds
import io.element.android.libraries.push.impl.notifications.NotificationDisplayer
import io.element.android.libraries.push.impl.notifications.factories.DefaultNotificationCreator
import io.element.android.libraries.push.impl.notifications.factories.FakeIntentProvider
import io.element.android.libraries.push.impl.notifications.factories.MARK_AS_READ_ACTION_TITLE
import io.element.android.libraries.push.impl.notifications.factories.PendingIntentFactory
import io.element.android.libraries.push.impl.notifications.factories.QUICK_REPLY_ACTION_TITLE
import io.element.android.libraries.push.impl.notifications.factories.action.MarkAsReadActionFactory
import io.element.android.libraries.push.impl.notifications.factories.action.QuickReplyActionFactory
import io.element.android.services.toolbox.test.strings.FakeStringProvider
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows

fun aShownMessage(
    text: String,
    eventId: EventId? = AN_EVENT_ID,
    threadId: ThreadId? = null,
    timestamp: Long = A_TIMESTAMP,
    isOwn: Boolean = false,
): MessagingStyle.Message {
    val sender = Person.Builder().setName(A_USER_NAME_2).setKey(A_USER_ID_2.value).build()
    return MessagingStyle.Message(text, timestamp, sender.takeIf { !isOwn }).also {
        it.extras.putString(DefaultNotificationCreator.MESSAGE_EVENT_ID, eventId?.value)
        it.extras.putString(DefaultNotificationCreator.MESSAGE_THREAD_ID, threadId?.value)
    }
}

fun createShownMessages(
    activeNotificationsProvider: ActiveNotificationsProvider,
    notificationDisplayer: NotificationDisplayer,
) = ShownMessages(
    context = RuntimeEnvironment.getApplication(),
    activeNotificationsProvider = activeNotificationsProvider,
    notificationDisplayer = notificationDisplayer,
    chatNotificationTarget = createChatNotificationTarget(),
    stringProvider = FakeStringProvider("test"),
)

fun createChatNotificationTarget(): ChatNotificationTarget {
    val context = RuntimeEnvironment.getApplication()
    val actionIds = NotificationActionIds(aBuildMeta())
    return ChatNotificationTarget(
        pendingIntentFactory = PendingIntentFactory(context, FakeIntentProvider(), FakeSystemClock(), actionIds),
        markAsReadActionFactory = MarkAsReadActionFactory(
            context = context,
            actionIds = actionIds,
            stringProvider = FakeStringProvider(MARK_AS_READ_ACTION_TITLE),
            clock = FakeSystemClock(),
        ),
        quickReplyActionFactory = QuickReplyActionFactory(
            context = context,
            actionIds = actionIds,
            stringProvider = FakeStringProvider(QUICK_REPLY_ACTION_TITLE),
            clock = FakeSystemClock(),
        ),
    )
}

fun Notification.openedThreadId(): String? = contentIntent.savedIntent().getStringExtra(FakeIntentProvider.EXTRA_THREAD_ID)

fun Notification.openedEventId(): String? = contentIntent.savedIntent().getStringExtra(FakeIntentProvider.EXTRA_EVENT_ID)

/** Whether a tap closes the notification with all its messages. */
fun Notification.closesOnTap(): Boolean = flags and Notification.FLAG_AUTO_CANCEL != 0

/** The intent of the action with this title, or null when the notification has no such action. */
fun Notification.actionIntent(title: String): Intent? = actions?.find { it.title == title }?.actionIntent?.savedIntent()

private fun PendingIntent.savedIntent(): Intent = Shadows.shadowOf(this).savedIntent
