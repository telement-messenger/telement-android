/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import android.app.Notification
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID_2
import io.element.android.libraries.matrix.test.A_THREAD_ID
import io.element.android.libraries.matrix.test.A_THREAD_ID_2
import io.element.android.libraries.push.api.notifications.NotificationIdProvider
import io.element.android.libraries.push.impl.notifications.NotificationBroadcastReceiver
import io.element.android.libraries.push.impl.notifications.RoomEventGroupInfo
import io.element.android.libraries.push.impl.notifications.factories.MARK_AS_READ_ACTION_TITLE
import io.element.android.libraries.push.impl.notifications.factories.QUICK_REPLY_ACTION_TITLE
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Test
import org.robolectric.RuntimeEnvironment

class ShownMessagesTest : RobolectricTest() {
    private val drawer = InMemoryNotificationDrawer()
    private val shownMessages = createShownMessages(drawer.activeNotificationsProvider, drawer)

    private val inChat = aShownMessage("In the chat", AN_EVENT_ID)
    private val inThread = aShownMessage("In a thread", AN_EVENT_ID_2, A_THREAD_ID)
    private val inOtherThread = aShownMessage("In another thread", EventId("\$third"), A_THREAD_ID_2)

    @Test
    fun `when the chat's messages leave, its thread's stay and the notification opens the thread`() = runTest {
        drawer.showMessages(inChat, inThread)
        shownMessages.remove(A_SESSION_ID, A_ROOM_ID) { it.threadId == null }
        assertThat(drawer.messageTexts()).containsExactly("In a thread")
        val notification = checkNotNull(drawer.messagesNotification())
        assertThat(notification.openedThreadId()).isEqualTo(A_THREAD_ID.value)
        assertThat(notification.openedEventId()).isEqualTo(AN_EVENT_ID_2.value)
        assertThat(notification.threadIdsToMarkAsRead()).containsExactly(A_THREAD_ID.value)
        assertThat(notification.marksMainTimelineAsRead()).isFalse()
        assertThat(notification.actionIntent(MARK_AS_READ_ACTION_TITLE)?.getMessagesToRead())
            .containsExactly(MessageToRead(AN_EVENT_ID_2, A_THREAD_ID, inThread.timestamp))
        assertThat(notification.closesOnTap()).isTrue()
        assertThat(notification.flags and Notification.FLAG_ONLY_ALERT_ONCE).isNotEqualTo(0)
    }

    @Test
    fun `when a thread's messages leave, the chat's and the other threads' stay`() = runTest {
        drawer.showMessages(inChat, inThread, inOtherThread)
        shownMessages.remove(A_SESSION_ID, A_ROOM_ID) { it.threadId == A_THREAD_ID }
        assertThat(drawer.messageTexts()).containsExactly("In the chat", "In another thread").inOrder()
        val notification = checkNotNull(drawer.messagesNotification())
        assertThat(notification.openedThreadId()).isNull()
        assertThat(notification.openedEventId()).isEqualTo(AN_EVENT_ID.value)
        assertThat(notification.threadIdsToMarkAsRead()).containsExactly(A_THREAD_ID_2.value)
        assertThat(notification.marksMainTimelineAsRead()).isTrue()
        assertThat(notification.closesOnTap()).isFalse()
    }

    @Test
    fun `the notification closes with its last message, and the lone summary with it`() = runTest {
        drawer.showSummary()
        drawer.showMessages(inThread)
        shownMessages.remove(A_SESSION_ID, A_ROOM_ID) { it.threadId == A_THREAD_ID }
        assertThat(drawer.messageTexts()).isNull()
        assertThat(drawer.isSummaryShown()).isFalse()
    }

    @Test
    fun `other chats' notifications stay, and the summary with them`() = runTest {
        drawer.showSummary()
        drawer.showMessages(inChat)
        drawer.showMessages(inChat, roomId = A_ROOM_ID_2)
        shownMessages.remove(A_SESSION_ID, A_ROOM_ID) { true }
        assertThat(drawer.messageTexts(A_ROOM_ID)).isNull()
        assertThat(drawer.messageTexts(A_ROOM_ID_2)).containsExactly("In the chat")
        assertThat(drawer.isSummaryShown()).isTrue()
    }

    @Test
    fun `an invite to the same room isn't touched`() = runTest {
        drawer.showInvite(A_ROOM_ID)
        shownMessages.remove(A_SESSION_ID, A_ROOM_ID) { true }
        assertThat(drawer.isInviteShown(A_ROOM_ID)).isTrue()
    }

    @Test
    fun `a notification keeps its reply action only if it had one`() = runTest {
        drawer.showMessages(inChat, inThread)
        shownMessages.remove(A_SESSION_ID, A_ROOM_ID) { it.threadId == null }
        val withoutReply = checkNotNull(drawer.messagesNotification())
        assertThat(withoutReply.actionIntent(QUICK_REPLY_ACTION_TITLE)).isNull()

        val builder = NotificationCompat.Builder(RuntimeEnvironment.getApplication(), withoutReply)
        createChatNotificationTarget().applyTo(
            builder = builder,
            roomInfo = RoomEventGroupInfo(sessionId = A_SESSION_ID, roomId = A_ROOM_ID, roomDisplayName = "A room"),
            messages = listOf(inThread, inOtherThread),
            newEventIds = emptySet(),
            canReply = true,
        )
        val style = NotificationCompat.MessagingStyle(Person.Builder().setName("Me").build()).addMessage(inThread).addMessage(inOtherThread)
        drawer.showNotification(A_ROOM_ID.value, NotificationIdProvider.getRoomMessagesNotificationId(A_SESSION_ID), builder.setStyle(style).build())
        shownMessages.remove(A_SESSION_ID, A_ROOM_ID) { it.threadId == A_THREAD_ID }
        val reply = checkNotNull(drawer.messagesNotification()).actionIntent(QUICK_REPLY_ACTION_TITLE)
        assertThat(reply?.getStringExtra(NotificationBroadcastReceiver.KEY_THREAD_ID)).isEqualTo(A_THREAD_ID_2.value)
    }

    @Test
    fun `an event leaves the general notification, which counts the rest and closes with the last one`() = runTest {
        val first = GeneralEvent(A_ROOM_ID, AN_EVENT_ID)
        val second = GeneralEvent(A_ROOM_ID_2, AN_EVENT_ID_2)
        drawer.showSummary()
        drawer.showGeneral(first, second)
        shownMessages.removeGeneral(A_SESSION_ID, setOf(EventId("\$another")))
        assertThat(drawer.generalNotification()?.generalEvents()).containsExactly(first, second)
        shownMessages.removeGeneral(A_SESSION_ID, setOf(AN_EVENT_ID))
        val notification = checkNotNull(drawer.generalNotification())
        assertThat(notification.generalEvents()).containsExactly(second)
        assertThat(notification.number).isEqualTo(1)
        assertThat(notification.extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString()).isEqualTo("test (1) 1")
        shownMessages.removeGeneral(A_SESSION_ID, setOf(AN_EVENT_ID_2))
        assertThat(drawer.generalNotification()).isNull()
        assertThat(drawer.isSummaryShown()).isFalse()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `messages leave only after the ones being posted are on the screen`() = runTest {
        val isPosted = CompletableDeferred<Unit>()
        val posting = async {
            shownMessages.whilePosting(A_SESSION_ID) {
                isPosted.await()
                drawer.showMessages(inChat, inThread)
            }
        }
        val removing = async { shownMessages.remove(A_SESSION_ID, A_ROOM_ID) { it.threadId == null } }
        runCurrent()
        assertThat(removing.isCompleted).isFalse()
        isPosted.complete(Unit)
        posting.await()
        removing.await()
        assertThat(drawer.messageTexts()).containsExactly("In a thread")
    }

    @Test
    fun `an account whose notification takes long holds back no other`() = runTest {
        val posting = launch { shownMessages.whilePosting(A_SESSION_ID_2) { awaitCancellation() } }
        yield()
        drawer.showMessages(inChat)
        shownMessages.remove(A_SESSION_ID, A_ROOM_ID) { true }
        assertThat(drawer.messageTexts()).isNull()
        posting.cancel()
    }

    @Test
    fun `the general notification stays while it counts events it doesn't remember`() = runTest {
        val events = List(MAX_GENERAL_EVENTS + 1) { GeneralEvent(A_ROOM_ID, EventId("\$event$it")) }
        drawer.showGeneral(*events.toTypedArray())
        val remembered = checkNotNull(drawer.generalNotification()).generalEvents()
        assertThat(remembered).isEqualTo(events.drop(1))
        shownMessages.removeGeneral(A_SESSION_ID, remembered.map { it.eventId }.toSet())
        assertThat(drawer.generalNotification()?.generalEventCount()).isEqualTo(1)
    }

    private fun Notification.threadIdsToMarkAsRead(): List<String> {
        return actionIntent(MARK_AS_READ_ACTION_TITLE)?.getStringArrayExtra(NotificationBroadcastReceiver.KEY_THREAD_IDS).orEmpty().toList()
    }

    private fun Notification.marksMainTimelineAsRead(): Boolean? {
        return actionIntent(MARK_AS_READ_ACTION_TITLE)?.getBooleanExtra(NotificationBroadcastReceiver.KEY_MAIN_TIMELINE, true)
    }
}
