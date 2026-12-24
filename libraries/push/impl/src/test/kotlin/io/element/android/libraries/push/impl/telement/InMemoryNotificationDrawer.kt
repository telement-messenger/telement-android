/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import android.app.Notification
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationCompat.MessagingStyle
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.push.api.notifications.NotificationIdProvider
import io.element.android.libraries.push.impl.notifications.ActiveNotificationsProvider
import io.element.android.libraries.push.impl.notifications.DefaultActiveNotificationsProvider
import io.element.android.libraries.push.impl.notifications.DefaultNotificationDataFactory
import io.element.android.libraries.push.impl.notifications.NotificationDisplayer
import io.element.android.libraries.push.impl.notifications.factories.DefaultNotificationCreator
import io.element.android.libraries.push.impl.notifications.fake.FakeNotificationDisplayer
import io.element.android.services.toolbox.test.strings.FakeStringProvider
import io.mockk.every
import io.mockk.mockk
import org.robolectric.RuntimeEnvironment

/** The notifications on the screen, which follow what the app shows and cancels. */
class InMemoryNotificationDrawer(
    private val sessionId: SessionId = A_SESSION_ID,
) : NotificationDisplayer by FakeNotificationDisplayer() {
    private val shown = linkedMapOf<Pair<String?, Int>, StatusBarNotification>()
    private var lastPostTime = 0L

    /** Whether the system still lists what was shown before, as it does for a moment after each post. */
    var listsPostsLate = false
        set(value) {
            field = value
            listed = shown.values.toList()
        }
    private var listed = emptyList<StatusBarNotification>()

    val activeNotificationsProvider: ActiveNotificationsProvider = DefaultActiveNotificationsProvider(
        notificationManager = mockk<NotificationManagerCompat> {
            every { activeNotifications } answers { if (listsPostsLate) listed else shown.values.toList() }
        }
    )

    override fun showNotification(tag: String?, id: Int, notification: Notification): Boolean {
        shown[tag to id] = aStatusBarNotification(tag, id, notification, postTime = ++lastPostTime)
        return true
    }

    override fun cancelNotification(tag: String?, id: Int) {
        shown.remove(tag to id)
        // Android closes the whole group with its summary
        if (tag == null && id == NotificationIdProvider.getSummaryNotificationId(sessionId)) shown.clear()
    }

    fun clearAll() = shown.clear()

    fun showMessages(vararg messages: MessagingStyle.Message, roomId: RoomId = A_ROOM_ID) {
        showNotification(roomId.value, NotificationIdProvider.getRoomMessagesNotificationId(sessionId), aMessagesNotification(messages.toList()))
    }

    fun showInvite(roomId: RoomId = A_ROOM_ID, eventId: EventId = AN_EVENT_ID) {
        val builder = aNotificationBuilder()
        builder.extras.putString(DefaultNotificationCreator.MESSAGE_EVENT_ID, eventId.value)
        showNotification(roomId.value, NotificationIdProvider.getRoomInvitationNotificationId(sessionId), builder.build())
    }

    fun showGeneral(vararg events: GeneralEvent) {
        showNotification(
            DefaultNotificationDataFactory.FALLBACK_NOTIFICATION_TAG,
            NotificationIdProvider.getFallbackNotificationId(sessionId),
            aNotificationBuilder().setGeneralEvents(events.toList(), events.size, FakeStringProvider("test")).build(),
        )
    }

    /** The general notification, or null when it isn't on the screen. */
    fun generalNotification(): Notification? = activeNotificationsProvider.getFallbackNotification(sessionId)?.notification

    fun showSummary() {
        showNotification(null, NotificationIdProvider.getSummaryNotificationId(sessionId), aNotificationBuilder().build())
    }

    fun messagesNotification(roomId: RoomId = A_ROOM_ID): Notification? {
        return shown[roomId.value to NotificationIdProvider.getRoomMessagesNotificationId(sessionId)]?.notification
    }

    /** The texts of a chat's notification, or null when it isn't on the screen. */
    fun messageTexts(roomId: RoomId = A_ROOM_ID): List<String>? = messagesNotification(roomId)?.let { notification ->
        checkNotNull(MessagingStyle.extractMessagingStyleFromNotification(notification)).messages.map { it.text.toString() }
    }

    fun isInviteShown(roomId: RoomId = A_ROOM_ID): Boolean {
        return roomId.value to NotificationIdProvider.getRoomInvitationNotificationId(sessionId) in shown
    }

    fun isSummaryShown(): Boolean = null to NotificationIdProvider.getSummaryNotificationId(sessionId) in shown

    private fun aMessagesNotification(messages: List<MessagingStyle.Message>): Notification {
        val style = MessagingStyle(Person.Builder().setName("Me").build())
            .setConversationTitle("A room")
        messages.forEach { style.addMessage(it) }
        return aNotificationBuilder().setStyle(style).build()
    }

    private fun aNotificationBuilder() = NotificationCompat.Builder(RuntimeEnvironment.getApplication(), "aChannel").setGroup(sessionId.value)

    private fun aStatusBarNotification(tag: String?, id: Int, notification: Notification, postTime: Long) = mockk<StatusBarNotification> {
        every { this@mockk.tag } returns tag
        every { this@mockk.id } returns id
        every { this@mockk.notification } returns notification
        every { this@mockk.postTime } returns postTime
    }
}
