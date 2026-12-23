/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.push

import android.app.Notification
import android.net.Uri
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationCompat.MessagingStyle
import androidx.core.app.Person
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_THREAD_ID
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.A_USER_NAME
import io.element.android.libraries.push.api.notifications.NotificationIdProvider
import io.element.android.libraries.push.impl.notifications.factories.DefaultNotificationCreator
import io.element.android.libraries.push.impl.notifications.fake.FakeActiveNotificationsProvider
import io.element.android.libraries.push.impl.notifications.fake.FakeNotificationDisplayer
import io.element.android.libraries.push.impl.notifications.model.ResolvedPushEvent
import io.element.android.libraries.push.impl.telement.ShownMessages
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

private const val NOTIFICATION_ID = 1

// Telement: a deleted message leaves its notification (TL-NTF-001)
class DefaultOnRedactedEventReceivedTest : RobolectricTest() {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val sender = Person.Builder().setName(A_USER_NAME).setKey(A_USER_ID.value).build()
    private val summary = mockk<StatusBarNotification> {
        every { id } returns NotificationIdProvider.getSummaryNotificationId(A_SESSION_ID)
        every { tag } returns null
    }

    private val shownNotifications = mutableListOf<Notification>()
    private val showNotificationResult = lambdaRecorder<String?, Int, Notification, Boolean> { _, _, notification ->
        shownNotifications.add(notification)
    }
    private val cancelNotificationResult = lambdaRecorder<String?, Int, Unit> { _, _ -> }

    @Test
    fun `when no notifications are found, nothing happens`() = runTest {
        redact(listOf(AN_EVENT_ID), notifications = emptyList())
        showNotificationResult.assertions().isNeverCalled()
        cancelNotificationResult.assertions().isNeverCalled()
    }

    @Test
    fun `a deleted message leaves and the others show again without a sound`() = runTest {
        redact(listOf(AN_EVENT_ID), notifications = listOf(aNotification(aMessage("Deleted", AN_EVENT_ID), aMessage("Kept", AN_EVENT_ID_2))))
        showNotificationResult.assertions().isCalledOnce().with(value(A_ROOM_ID.value), value(NOTIFICATION_ID), value(shownNotifications.single()))
        assertThat(shownNotifications.single().messageTexts()).containsExactly("Kept")
        assertThat(shownNotifications.single().tickerText).isNull()
        assertThat(shownNotifications.single().flags and Notification.FLAG_ONLY_ALERT_ONCE).isNotEqualTo(0)
        cancelNotificationResult.assertions().isNeverCalled()
    }

    @Test
    fun `when the only message is deleted, the notification closes and the lone summary with it`() = runTest {
        redact(listOf(AN_EVENT_ID), notifications = listOf(aNotification(aMessage("Deleted", AN_EVENT_ID))))
        showNotificationResult.assertions().isNeverCalled()
        cancelNotificationResult.assertions().isCalledExactly(2).withSequence(
            listOf(value(A_ROOM_ID.value), value(NOTIFICATION_ID)),
            listOf(value(null), value(NotificationIdProvider.getSummaryNotificationId(A_SESSION_ID))),
        )
    }

    @Test
    fun `the summary stays while another chat's notification is on the screen`() = runTest {
        val otherChat = mockk<StatusBarNotification> {
            every { id } returns NOTIFICATION_ID
            every { tag } returns "!other:example.org"
        }
        redact(listOf(AN_EVENT_ID), notifications = listOf(aNotification(aMessage("Deleted", AN_EVENT_ID))), otherNotifications = listOf(summary, otherChat))
        cancelNotificationResult.assertions().isCalledOnce().with(value(A_ROOM_ID.value), value(NOTIFICATION_ID))
    }

    @Test
    fun `an own reply doesn't keep the notification open, but one that failed to be sent does`() = runTest {
        val ownReply = aMessage("Thanks", EventId("\$reply"), person = null)
        redact(listOf(AN_EVENT_ID), notifications = listOf(aNotification(aMessage("Deleted", AN_EVENT_ID), ownReply)))
        showNotificationResult.assertions().isNeverCalled()

        val failure = aMessage("Failed to send", eventId = null, person = null)
        redact(listOf(AN_EVENT_ID), notifications = listOf(aNotification(aMessage("Deleted", AN_EVENT_ID), ownReply, failure)))
        assertThat(shownNotifications.single().messageTexts()).containsExactly("Thanks", "Failed to send").inOrder()
    }

    @Test
    fun `messages deleted together leave together`() = runTest {
        val third = EventId("\$third")
        redact(
            listOf(AN_EVENT_ID, third),
            notifications = listOf(aNotification(aMessage("Deleted", AN_EVENT_ID), aMessage("Kept", AN_EVENT_ID_2), aMessage("Deleted too", third))),
        )
        assertThat(shownNotifications.single().messageTexts()).containsExactly("Kept")
    }

    @Test
    fun `a deleted picture takes its caption along`() = runTest {
        val picture = aMessage("Image", AN_EVENT_ID).setData("image/jpeg", Uri.parse("content://example/picture"))
        redact(listOf(AN_EVENT_ID), notifications = listOf(aNotification(picture, aMessage("Caption", AN_EVENT_ID), aMessage("Kept", AN_EVENT_ID_2))))
        assertThat(shownNotifications.single().messageTexts()).containsExactly("Kept")
    }

    @Test
    fun `a message that isn't shown changes nothing`() = runTest {
        redact(listOf(AN_EVENT_ID), notifications = listOf(aNotification(aMessage("Kept", AN_EVENT_ID_2))))
        showNotificationResult.assertions().isNeverCalled()
        cancelNotificationResult.assertions().isNeverCalled()
    }

    @Test
    fun `a deleted thread message leaves its thread's notification`() = runTest {
        redact(
            listOf(AN_EVENT_ID),
            notifications = listOf(
                aNotification(aMessage("Kept", AN_EVENT_ID_2)),
                aNotification(aMessage("Deleted", AN_EVENT_ID), notificationTag = "$A_ROOM_ID|$A_THREAD_ID"),
            ),
            otherNotifications = emptyList(),
        )
        cancelNotificationResult.assertions().isCalledOnce().with(value("$A_ROOM_ID|$A_THREAD_ID"), value(NOTIFICATION_ID))
        showNotificationResult.assertions().isNeverCalled()
    }

    private suspend fun redact(
        eventIds: List<EventId>,
        notifications: List<StatusBarNotification>,
        otherNotifications: List<StatusBarNotification> = listOf(summary),
    ) {
        val activeNotificationsProvider = FakeActiveNotificationsProvider(
            getAllMessageNotificationsForRoomResult = { _, _ -> notifications },
            getNotificationsForSessionResult = { notifications + otherNotifications },
        )
        val sut = DefaultOnRedactedEventReceived(
            shownMessages = ShownMessages(
                context = context,
                activeNotificationsProvider = activeNotificationsProvider,
                notificationDisplayer = FakeNotificationDisplayer(
                    showNotificationResult = showNotificationResult,
                    cancelNotificationResult = cancelNotificationResult,
                ),
            ),
        )
        sut.onRedactedEventsReceived(eventIds.map { ResolvedPushEvent.Redaction(A_SESSION_ID, A_ROOM_ID, it, null) })
    }

    private fun aMessage(text: String, eventId: EventId?, person: Person? = sender) = MessagingStyle.Message(text, 0L, person).also {
        if (eventId != null) it.extras.putString(DefaultNotificationCreator.MESSAGE_EVENT_ID, eventId.value)
    }

    private fun aNotification(vararg messages: MessagingStyle.Message, notificationTag: String = A_ROOM_ID.value): StatusBarNotification {
        val style = MessagingStyle(sender)
        messages.forEach { style.addMessage(it) }
        val builtNotification = NotificationCompat.Builder(context, "aChannel")
            .setStyle(style)
            .setTicker("Deleted")
            .setGroup(A_SESSION_ID.value)
            .build()
        return mockk {
            every { id } returns NOTIFICATION_ID
            every { tag } returns notificationTag
            every { notification } returns builtNotification
        }
    }

    private fun Notification.messageTexts(): List<String?> {
        return checkNotNull(MessagingStyle.extractMessagingStyleFromNotification(this)).messages.map { it.text?.toString() }
    }
}
