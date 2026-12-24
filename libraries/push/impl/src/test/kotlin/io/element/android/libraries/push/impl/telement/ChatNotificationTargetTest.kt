/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import android.app.Notification
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationCompat.MessagingStyle
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_THREAD_ID
import io.element.android.libraries.matrix.test.A_THREAD_ID_2
import io.element.android.libraries.push.impl.notifications.NotificationBroadcastReceiver
import io.element.android.libraries.push.impl.notifications.RoomEventGroupInfo
import io.element.android.libraries.push.impl.notifications.factories.FakeIntentProvider
import io.element.android.libraries.push.impl.notifications.factories.MARK_AS_READ_ACTION_TITLE
import io.element.android.libraries.push.impl.notifications.factories.QUICK_REPLY_ACTION_TITLE
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows

private val OLDER = EventId("\$older")
private val NEWER = EventId("\$newer")

class ChatNotificationTargetTest : RobolectricTest() {
    @Test
    fun `messages outside threads open the chat at the first new one, where a reply goes too`() {
        val notification = aNotification(
            aShownMessage("Older", OLDER),
            aShownMessage("New", AN_EVENT_ID),
            aShownMessage("Newest", NEWER),
            newEventIds = setOf(AN_EVENT_ID, NEWER),
        )
        assertThat(notification.openedRoomId()).isEqualTo(A_ROOM_ID.value)
        assertThat(notification.openedThreadId()).isNull()
        assertThat(notification.openedEventId()).isEqualTo(AN_EVENT_ID.value)
        assertThat(notification.replyThreadId()).isNull()
        assertThat(notification.markedThreadIds()).isEmpty()
        assertThat(notification.marksMainTimeline()).isTrue()
        assertThat(notification.closesOnTap()).isTrue()
    }

    @Test
    fun `messages all in one thread open it, and a reply answers its newest one`() {
        val notification = aNotification(
            aShownMessage("Older", OLDER, A_THREAD_ID),
            aShownMessage("New", AN_EVENT_ID, A_THREAD_ID),
            newEventIds = setOf(AN_EVENT_ID),
        )
        assertThat(notification.openedThreadId()).isEqualTo(A_THREAD_ID.value)
        assertThat(notification.openedEventId()).isEqualTo(AN_EVENT_ID.value)
        assertThat(notification.replyThreadId()).isEqualTo(A_THREAD_ID.value)
        assertThat(notification.repliedEventId()).isEqualTo(AN_EVENT_ID.value)
        assertThat(notification.markedThreadIds()).containsExactly(A_THREAD_ID.value)
        assertThat(notification.marksMainTimeline()).isFalse()
        assertThat(notification.closesOnTap()).isTrue()
    }

    @Test
    fun `messages in and outside a thread open the chat at one outside it, and are all marked as read`() {
        val notification = aNotification(
            aShownMessage("In the chat", OLDER),
            aShownMessage("In a thread", AN_EVENT_ID, A_THREAD_ID),
            newEventIds = setOf(AN_EVENT_ID),
        )
        assertThat(notification.openedThreadId()).isNull()
        assertThat(notification.openedEventId()).isEqualTo(OLDER.value)
        assertThat(notification.replyThreadId()).isNull()
        assertThat(notification.markedThreadIds()).containsExactly(A_THREAD_ID.value)
        assertThat(notification.marksMainTimeline()).isTrue()
        assertThat(notification.closesOnTap()).isFalse()
    }

    @Test
    fun `messages in two threads open the chat, at no message`() {
        val notification = aNotification(
            aShownMessage("In a thread", AN_EVENT_ID, A_THREAD_ID),
            aShownMessage("In another thread", AN_EVENT_ID_2, A_THREAD_ID_2),
            newEventIds = setOf(AN_EVENT_ID, AN_EVENT_ID_2),
        )
        assertThat(notification.openedRoomId()).isEqualTo(A_ROOM_ID.value)
        assertThat(notification.openedThreadId()).isNull()
        assertThat(notification.openedEventId()).isNull()
        assertThat(notification.markedThreadIds()).containsExactly(A_THREAD_ID.value, A_THREAD_ID_2.value)
        assertThat(notification.marksMainTimeline()).isFalse()
        assertThat(notification.closesOnTap()).isFalse()
    }

    @Test
    fun `the user's own reply, whose event ID is made up, is never opened or answered`() {
        val notification = aNotification(
            aShownMessage("In a thread", AN_EVENT_ID, A_THREAD_ID),
            aShownMessage("My reply", EventId("\$made-up"), A_THREAD_ID, isOwn = true),
            newEventIds = setOf(EventId("\$made-up")),
        )
        assertThat(notification.openedThreadId()).isEqualTo(A_THREAD_ID.value)
        assertThat(notification.openedEventId()).isEqualTo(AN_EVENT_ID.value)
        assertThat(notification.repliedEventId()).isEqualTo(AN_EVENT_ID.value)
    }

    @Test
    fun `with only the user's own reply left, a reply still goes to its thread, but answers nothing`() {
        val notification = aNotification(
            aShownMessage("My reply", EventId("\$made-up"), A_THREAD_ID, isOwn = true),
            newEventIds = setOf(EventId("\$made-up")),
        )
        assertThat(notification.replyThreadId()).isEqualTo(A_THREAD_ID.value)
        assertThat(notification.repliedEventId()).isNull()
    }

    @Test
    fun `marking as read covers the newest and the last shown message of each timeline, never the user's own reply`() {
        val notification = aNotification(
            aShownMessage("In the chat", OLDER, timestamp = 1),
            aShownMessage("In a thread", AN_EVENT_ID, A_THREAD_ID, timestamp = 3),
            aShownMessage("Delivered late in the thread", AN_EVENT_ID_2, A_THREAD_ID, timestamp = 2),
            aShownMessage("Newer in the chat", NEWER, timestamp = 4),
            aShownMessage("My reply", EventId("\$made-up"), isOwn = true, timestamp = 5),
            newEventIds = emptySet(),
        )
        assertThat(notification.messagesToRead()).containsExactly(
            MessageToRead(NEWER, threadId = null, timestamp = 4),
            MessageToRead(AN_EVENT_ID, A_THREAD_ID, timestamp = 3),
            MessageToRead(AN_EVENT_ID_2, A_THREAD_ID, timestamp = 2),
        )
    }

    @Test
    fun `with only the user's own reply left, marking as read names no message`() {
        val ownReply = aNotification(aShownMessage("My reply", EventId("\$made-up"), A_THREAD_ID, isOwn = true), newEventIds = emptySet())
        assertThat(ownReply.markedThreadIds()).containsExactly(A_THREAD_ID.value)
        assertThat(ownReply.messagesToRead()).isEmpty()
    }

    @Test
    fun `without permission to write there is no reply action`() {
        val notification = aNotification(aShownMessage("In the chat", AN_EVENT_ID), newEventIds = setOf(AN_EVENT_ID), canReply = false)
        assertThat(notification.actionIntent(QUICK_REPLY_ACTION_TITLE)).isNull()
        assertThat(notification.actionIntent(MARK_AS_READ_ACTION_TITLE)).isNotNull()
    }

    private fun aNotification(vararg messages: MessagingStyle.Message, newEventIds: Set<EventId>, canReply: Boolean = true): Notification {
        val builder = NotificationCompat.Builder(RuntimeEnvironment.getApplication(), "aChannel")
        createChatNotificationTarget().applyTo(
            builder = builder,
            roomInfo = RoomEventGroupInfo(sessionId = A_SESSION_ID, roomId = A_ROOM_ID, roomDisplayName = "A room"),
            messages = messages.toList(),
            newEventIds = newEventIds,
            canReply = canReply,
        )
        return builder.build()
    }

    private fun Notification.openedRoomId() = Shadows.shadowOf(contentIntent).savedIntent.getStringExtra(FakeIntentProvider.EXTRA_ROOM_ID)

    private fun Notification.replyThreadId() = actionIntent(QUICK_REPLY_ACTION_TITLE)?.getStringExtra(NotificationBroadcastReceiver.KEY_THREAD_ID)

    private fun Notification.repliedEventId() = actionIntent(QUICK_REPLY_ACTION_TITLE)?.getStringExtra(NotificationBroadcastReceiver.KEY_EVENT_ID)

    private fun Notification.markedThreadIds(): List<String> {
        return actionIntent(MARK_AS_READ_ACTION_TITLE)?.getStringArrayExtra(NotificationBroadcastReceiver.KEY_THREAD_IDS).orEmpty().toList()
    }

    private fun Notification.messagesToRead() = actionIntent(MARK_AS_READ_ACTION_TITLE)?.getMessagesToRead().orEmpty()

    private fun Notification.marksMainTimeline() =
        actionIntent(MARK_AS_READ_ACTION_TITLE)?.getBooleanExtra(NotificationBroadcastReceiver.KEY_MAIN_TIMELINE, true)
}
