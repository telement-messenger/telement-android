/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.notifications.factories

import android.app.Notification
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.common.truth.Truth.assertThat
import io.element.android.appconfig.NotificationConfig
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.meta.BuildMeta
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.timeline.item.event.EventType
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.A_COLOR_INT
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_THREAD_ID
import io.element.android.libraries.matrix.test.core.aBuildMeta
import io.element.android.libraries.matrix.ui.components.aMatrixUser
import io.element.android.libraries.matrixmedia.test.FakeImageLoader
import io.element.android.libraries.matrixmedia.test.FakeInitialsAvatarBitmapGenerator
import io.element.android.libraries.push.api.notifications.NotificationBitmapLoader
import io.element.android.libraries.push.impl.notifications.DefaultNotificationBitmapLoader
import io.element.android.libraries.push.impl.notifications.NotificationActionIds
import io.element.android.libraries.push.impl.notifications.RoomEventGroupInfo
import io.element.android.libraries.push.impl.notifications.channels.DefaultNotificationChannels
import io.element.android.libraries.push.impl.notifications.channels.FakeNotificationChannels
import io.element.android.libraries.push.impl.notifications.channels.NotificationChannels
import io.element.android.libraries.push.impl.notifications.factories.action.AcceptInvitationActionFactory
import io.element.android.libraries.push.impl.notifications.factories.action.RejectInvitationActionFactory
import io.element.android.libraries.push.impl.notifications.fixtures.aFallbackNotifiableEvent
import io.element.android.libraries.push.impl.notifications.fixtures.aNotifiableMessageEvent
import io.element.android.libraries.push.impl.notifications.model.InviteNotifiableEvent
import io.element.android.libraries.push.impl.notifications.model.NotifiableMessageEvent
import io.element.android.libraries.push.impl.notifications.model.SimpleNotifiableEvent
import io.element.android.libraries.push.impl.notifications.shortcut.createShortcutId
import io.element.android.libraries.push.impl.telement.MAX_GENERAL_EVENTS
import io.element.android.libraries.push.impl.telement.closesOnTap
import io.element.android.libraries.push.impl.telement.createChatNotificationTarget
import io.element.android.libraries.push.impl.telement.openedThreadId
import io.element.android.services.toolbox.test.sdk.FakeBuildVersionSdkIntProvider
import io.element.android.services.toolbox.test.strings.FakeStringProvider
import io.element.android.services.toolbox.test.systemclock.A_FAKE_TIMESTAMP
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

class DefaultNotificationCreatorTest : RobolectricTest() {
    @Test
    fun `test createDiagnosticNotification`() {
        val sut = createNotificationCreator()
        val result = sut.createDiagnosticNotification(
            color = A_COLOR_INT,
        )
        result.commonAssertions(
            expectedGroup = null,
            expectedCategory = NotificationCompat.CATEGORY_STATUS,
        )
    }

    @Test
    fun `test createUnregistrationNotification`() {
        val sut = createNotificationCreator()
        val matrixUser = aMatrixUser()
        val result = sut.createUnregistrationNotification(
            notificationAccountParams = aNotificationAccountParams(
                user = matrixUser,
            ),
        )
        result.commonAssertions(
            expectedGroup = matrixUser.userId.value,
            expectedCategory = NotificationCompat.CATEGORY_ERROR,
        )
    }

    @Test
    fun `test createFallbackNotification`() {
        val channelIdForMessage = lambdaRecorder<SessionId, Boolean, String> { _, _ -> A_CHANNEL_ID }
        val sut = createNotificationCreator(
            notificationChannels = FakeNotificationChannels(channelIdForMessage = channelIdForMessage),
        )
        val result = sut.createFallbackNotification(
            existingNotification = null,
            notificationAccountParams = aNotificationAccountParams(),
            fallbackNotifiableEvents = listOf(
                aFallbackNotifiableEvent(),
            )
        )
        result.commonAssertions(
            expectedCategory = null,
        )
        assertThat(result.channelId).isEqualTo(A_CHANNEL_ID)
        // The notification must be posted on the silent channel.
        channelIdForMessage.assertions().isCalledOnce().with(value(A_SESSION_ID), value(false))
    }

    @Test
    fun `test createFallbackNotification noisy`() {
        val channelIdForMessage = lambdaRecorder<SessionId, Boolean, String> { _, _ -> A_CHANNEL_ID }
        val sut = createNotificationCreator(
            notificationChannels = FakeNotificationChannels(channelIdForMessage = channelIdForMessage),
        )
        val result = sut.createFallbackNotification(
            existingNotification = null,
            notificationAccountParams = aNotificationAccountParams(),
            fallbackNotifiableEvents = listOf(
                aFallbackNotifiableEvent(noisy = true),
            )
        )
        result.commonAssertions(
            expectedCategory = null,
        )
        assertThat(result.channelId).isEqualTo(A_CHANNEL_ID)
        // The notification must be posted on the noisy channel.
        channelIdForMessage.assertions().isCalledOnce().with(value(A_SESSION_ID), value(true))
    }

    @Test
    fun `test createFallbackNotification is noisy when at least one event is noisy`() {
        val channelIdForMessage = lambdaRecorder<SessionId, Boolean, String> { _, _ -> A_CHANNEL_ID }
        val sut = createNotificationCreator(
            notificationChannels = FakeNotificationChannels(channelIdForMessage = channelIdForMessage),
        )
        val result = sut.createFallbackNotification(
            existingNotification = null,
            notificationAccountParams = aNotificationAccountParams(),
            fallbackNotifiableEvents = listOf(
                aFallbackNotifiableEvent(noisy = false),
                aFallbackNotifiableEvent(eventId = AN_EVENT_ID_2, noisy = true),
            )
        )
        result.commonAssertions(
            expectedCategory = null,
        )
        channelIdForMessage.assertions().isCalledOnce().with(value(A_SESSION_ID), value(true))
    }

    @Test
    fun `a fallback notification counts messages in its text and chats in its number`() {
        val sut = createNotificationCreator()
        val existingNotification = sut.createFallbackNotification(
            existingNotification = null,
            notificationAccountParams = aNotificationAccountParams(),
            fallbackNotifiableEvents = listOf(
                aFallbackNotifiableEvent(roomId = A_ROOM_ID),
                aFallbackNotifiableEvent(roomId = A_ROOM_ID_2, eventId = AN_EVENT_ID_2),
            )
        )
        assertThat(existingNotification.number).isEqualTo(2)
        val result = sut.createFallbackNotification(
            existingNotification = existingNotification,
            notificationAccountParams = aNotificationAccountParams(),
            fallbackNotifiableEvents = listOf(aFallbackNotifiableEvent(roomId = A_ROOM_ID, eventId = EventId("\$third")))
        )
        assertThat(result.number).isEqualTo(2)
        assertThat(result.extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString()).isEqualTo("test (3) 3")
        val afterRetry = sut.createFallbackNotification(
            existingNotification = result,
            notificationAccountParams = aNotificationAccountParams(),
            fallbackNotifiableEvents = listOf(aFallbackNotifiableEvent(roomId = A_ROOM_ID_2, eventId = AN_EVENT_ID_2))
        )
        assertThat(afterRetry.extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString()).isEqualTo("test (3) 3")
        val withForgotten = sut.createFallbackNotification(
            existingNotification = afterRetry,
            notificationAccountParams = aNotificationAccountParams(),
            fallbackNotifiableEvents = List(MAX_GENERAL_EVENTS) { aFallbackNotifiableEvent(eventId = EventId("\$more$it")) },
        )
        assertThat(withForgotten.extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString()).isEqualTo("test (503) 503")
    }

    @Test
    fun `test createSimpleEventNotification`() {
        val sut = createNotificationCreator()
        val result = sut.createSimpleEventNotification(
            notificationAccountParams = aNotificationAccountParams(),
            SimpleNotifiableEvent(
                sessionId = A_SESSION_ID,
                roomId = A_ROOM_ID,
                eventId = AN_EVENT_ID,
                editedEventId = null,
                noisy = false,
                title = "title",
                description = "description",
                type = null,
                timestamp = A_FAKE_TIMESTAMP,
                soundName = null,
                canBeReplaced = false,
                isRedacted = false,
                isUpdated = false,
            ),
        )
        result.commonAssertions(
            expectedCategory = null,
        )
    }

    @Test
    fun `test createSimpleEventNotification noisy`() {
        val sut = createNotificationCreator()
        val result = sut.createSimpleEventNotification(
            notificationAccountParams = aNotificationAccountParams(),
            SimpleNotifiableEvent(
                sessionId = A_SESSION_ID,
                roomId = A_ROOM_ID,
                eventId = AN_EVENT_ID,
                editedEventId = null,
                noisy = true,
                title = "title",
                description = "description",
                type = null,
                timestamp = A_FAKE_TIMESTAMP,
                soundName = null,
                canBeReplaced = false,
                isRedacted = false,
                isUpdated = false,
            ),
        )
        result.commonAssertions(
            expectedCategory = null,
        )
    }

    @Test
    fun `test createRoomInvitationNotification`() {
        val sut = createNotificationCreator()
        val result = sut.createRoomInvitationNotification(
            notificationAccountParams = aNotificationAccountParams(),
            InviteNotifiableEvent(
                sessionId = A_SESSION_ID,
                roomId = A_ROOM_ID,
                eventId = AN_EVENT_ID,
                editedEventId = null,
                noisy = false,
                title = "title",
                description = "description",
                type = null,
                timestamp = A_FAKE_TIMESTAMP,
                soundName = null,
                canBeReplaced = false,
                isRedacted = false,
                isUpdated = false,
                roomName = "roomName",
            ),
        )
        result.commonAssertions(
            expectedCategory = null,
        )
        val actionTitles = result.actions?.map { it.title }
        assertThat(actionTitles).isEqualTo(
            listOfNotNull(
                REJECT_INVITATION_ACTION_TITLE.takeIf { NotificationConfig.SHOW_ACCEPT_AND_DECLINE_INVITE_ACTIONS },
                ACCEPT_INVITATION_ACTION_TITLE.takeIf { NotificationConfig.SHOW_ACCEPT_AND_DECLINE_INVITE_ACTIONS },
            )
        )
    }

    @Test
    fun `test createRoomInvitationNotification noisy`() {
        val sut = createNotificationCreator()
        val result = sut.createRoomInvitationNotification(
            notificationAccountParams = aNotificationAccountParams(),
            InviteNotifiableEvent(
                sessionId = A_SESSION_ID,
                roomId = A_ROOM_ID,
                eventId = AN_EVENT_ID,
                editedEventId = null,
                noisy = true,
                title = "title",
                description = "description",
                type = null,
                timestamp = A_FAKE_TIMESTAMP,
                soundName = null,
                canBeReplaced = false,
                isRedacted = false,
                isUpdated = false,
                roomName = "roomName",
            ),
        )
        result.commonAssertions(
            expectedCategory = null,
        )
    }

    @Test
    fun `test createSummaryListNotification`() {
        val sut = createNotificationCreator()
        val matrixUser = aMatrixUser()
        val result = sut.createSummaryListNotification(
            notificationAccountParams = aNotificationAccountParams(user = matrixUser),
            compatSummary = "compatSummary",
            noisy = false,
            lastMessageTimestamp = 123_456L,
        )
        result.commonAssertions(
            expectedGroup = matrixUser.userId.value,
        )
    }

    @Test
    fun `test createSummaryListNotification noisy`() {
        val sut = createNotificationCreator()
        val matrixUser = aMatrixUser()
        val result = sut.createSummaryListNotification(
            notificationAccountParams = aNotificationAccountParams(user = matrixUser),
            compatSummary = "compatSummary",
            noisy = true,
            lastMessageTimestamp = 123_456L,
        )
        result.commonAssertions(
            expectedGroup = matrixUser.userId.value,
        )
    }

    @Test
    fun `test createMessagesListNotification`() = runTest {
        val sut = createNotificationCreator()
        val result = sut.createMessagesListNotification(
            notificationAccountParams = aNotificationAccountParams(),
            roomInfo = RoomEventGroupInfo(
                sessionId = A_SESSION_ID,
                roomId = A_ROOM_ID,
                roomDisplayName = "roomDisplayName",
                hasSmartReplyError = false,
                shouldBing = false,
                customSound = null,
                isUpdated = false,
            ),
            largeIcon = null,
            lastMessageTimestamp = 123_456L,
            tickerText = "tickerText",
            existingNotification = null,
            imageLoader = FakeImageLoader(),
            events = listOf(aNotifiableMessageEvent()),
        )
        result.commonAssertions()
        assertThat(result.actions?.map { it.title }).isEqualTo(
            listOfNotNull(
                MARK_AS_READ_ACTION_TITLE.takeIf { NotificationConfig.SHOW_MARK_AS_READ_ACTION },
                QUICK_REPLY_ACTION_TITLE.takeIf { NotificationConfig.SHOW_QUICK_REPLY_ACTION },
            )
        )
    }

    @Test
    fun `test createMessagesListNotification when user cannot send message does not add quick reply action`() = runTest {
        val sut = createNotificationCreator()
        val result = sut.createMessagesListNotification(
            notificationAccountParams = aNotificationAccountParams(),
            roomInfo = RoomEventGroupInfo(
                sessionId = A_SESSION_ID,
                roomId = A_ROOM_ID,
                roomDisplayName = "roomDisplayName",
                canSendMessage = false,
            ),
            largeIcon = null,
            lastMessageTimestamp = 123_456L,
            tickerText = "tickerText",
            existingNotification = null,
            imageLoader = FakeImageLoader(),
            events = listOf(aNotifiableMessageEvent(canSendMessage = false)),
        )
        result.commonAssertions()
        assertThat(result.actions?.map { it.title }).isEqualTo(
            listOfNotNull(
                MARK_AS_READ_ACTION_TITLE.takeIf { NotificationConfig.SHOW_MARK_AS_READ_ACTION },
            )
        )
    }

    @Test
    fun `test createMessagesListNotification should bing`() = runTest {
        val sut = createNotificationCreator()
        val result = sut.createMessagesListNotification(
            notificationAccountParams = aNotificationAccountParams(),
            roomInfo = RoomEventGroupInfo(
                sessionId = A_SESSION_ID,
                roomId = A_ROOM_ID,
                roomDisplayName = "roomDisplayName",
                hasSmartReplyError = false,
                shouldBing = true,
                customSound = null,
                isUpdated = false,
            ),
            largeIcon = null,
            lastMessageTimestamp = 123_456L,
            tickerText = "tickerText",
            existingNotification = null,
            imageLoader = FakeImageLoader(),
            events = listOf(aNotifiableMessageEvent()),
        )
        result.commonAssertions()
    }

    @Test
    fun `test createMessagesListNotification does not add an event which is already displayed`() = runTest {
        val sut = createNotificationCreator()
        val event = aNotifiableMessageEvent(body = "A message")
        val existingNotification = sut.createRoomNotification(events = listOf(event))
        assertThat(existingNotification.flags and Notification.FLAG_ONLY_ALERT_ONCE).isEqualTo(0)
        val result = sut.createRoomNotification(events = listOf(event), existingNotification = existingNotification)
        assertThat(result.messageTexts()).containsExactly("A message")
        assertThat(result.flags and Notification.FLAG_ONLY_ALERT_ONCE).isNotEqualTo(0)
    }

    @Test
    fun `test createMessagesListNotification adds a new event to the already displayed ones`() = runTest {
        val sut = createNotificationCreator()
        val existingNotification = sut.createRoomNotification(events = listOf(aNotifiableMessageEvent(body = "A message")))
        val result = sut.createRoomNotification(
            events = listOf(aNotifiableMessageEvent(eventId = AN_EVENT_ID_2, body = "Another message")),
            existingNotification = existingNotification,
        )
        assertThat(result.messageTexts()).containsExactly("A message", "Another message").inOrder()
    }

    @Test
    fun `a chat's notification counts as one, however many messages it has`() = runTest {
        val sut = createNotificationCreator()
        val existingNotification = sut.createRoomNotification(
            events = listOf(aNotifiableMessageEvent(), aNotifiableMessageEvent(eventId = AN_EVENT_ID_2)),
        )
        assertThat(existingNotification.number).isEqualTo(1)
        val result = sut.createRoomNotification(
            events = listOf(aNotifiableMessageEvent(eventId = EventId("\$third"))),
            existingNotification = existingNotification,
        )
        assertThat(result.messageTexts()).hasSize(3)
        assertThat(result.number).isEqualTo(1)
    }

    @Test
    fun `test createMessagesListNotification adds the smart reply error of an already displayed event`() = runTest {
        val sut = createNotificationCreator()
        val event = aNotifiableMessageEvent(body = "A message").copy(outGoingMessage = true)
        val existingNotification = sut.createRoomNotification(events = listOf(event))
        val result = sut.createRoomNotification(
            events = listOf(event.copy(outGoingMessageFailed = true)),
            existingNotification = existingNotification,
        )
        assertThat(result.messageTexts()).containsExactly("A message", "test").inOrder()
    }

    @Test
    fun `test createMessagesListNotification does not add an image and its caption twice`() = runTest {
        val sut = createNotificationCreator()
        val event = aNotifiableMessageEvent(body = "A caption").copy(
            imageUriString = "aUri",
            imageMimeType = "image/jpeg",
        )
        val existingNotification = sut.createRoomNotification(events = listOf(event))
        assertThat(existingNotification.messageTexts()).containsExactly("test", "A caption").inOrder()
        // A deleted picture takes its caption along (TL-NTF-001)
        assertThat(existingNotification.messageEventIds()).containsExactly(AN_EVENT_ID.value, AN_EVENT_ID.value)
        val result = sut.createRoomNotification(events = listOf(event), existingNotification = existingNotification)
        assertThat(result.messageTexts()).containsExactly("test", "A caption").inOrder()
    }

    @Test
    fun `test createMessagesListNotification for a room not joined by another account is a conversation without account info`() = runTest {
        val sut = createNotificationCreator()
        val result = sut.createRoomNotification(
            events = listOf(aNotifiableMessageEvent()),
            // Several accounts are signed in, but the room is only joined by one of them
            notificationAccountParams = aNotificationAccountParams(showSessionId = true),
            showSessionId = false,
        )
        assertThat(NotificationCompat.getShortcutId(result)).isEqualTo(createShortcutId(A_SESSION_ID, A_ROOM_ID))
        assertThat(result.subText()).isNull()
        assertThat(result.conversationTitle()).isEqualTo("roomDisplayName")
    }

    @Test
    fun `test createMessagesListNotification for a room joined by another account is not a conversation and shows the account info`() = runTest {
        val sut = createNotificationCreator()
        val result = sut.createRoomNotification(
            events = listOf(aNotifiableMessageEvent()),
            notificationAccountParams = aNotificationAccountParams(showSessionId = true),
            showSessionId = true,
        )
        assertThat(NotificationCompat.getShortcutId(result)).isNull()
        assertThat(result.subText()).isEqualTo(A_SESSION_ID.value)
        assertThat(result.conversationTitle()).isEqualTo("${A_SESSION_ID.value} · roomDisplayName")
    }

    @Test
    fun `test createMessagesListNotification updates the account info of an existing notification`() = runTest {
        val sut = createNotificationCreator()
        val existingNotification = sut.createRoomNotification(
            events = listOf(aNotifiableMessageEvent(body = "A message")),
            showSessionId = false,
        )
        val sharedResult = sut.createRoomNotification(
            events = listOf(aNotifiableMessageEvent(eventId = AN_EVENT_ID_2, body = "Another message")),
            existingNotification = existingNotification,
            showSessionId = true,
        )
        assertThat(NotificationCompat.getShortcutId(sharedResult)).isNull()
        assertThat(sharedResult.subText()).isEqualTo(A_SESSION_ID.value)
        assertThat(sharedResult.conversationTitle()).isEqualTo("${A_SESSION_ID.value} · roomDisplayName")
        val notSharedResult = sut.createRoomNotification(
            events = listOf(aNotifiableMessageEvent(eventId = AN_EVENT_ID_2, body = "Another message")),
            existingNotification = sharedResult,
            showSessionId = false,
        )
        assertThat(NotificationCompat.getShortcutId(notSharedResult)).isEqualTo(createShortcutId(A_SESSION_ID, A_ROOM_ID))
        assertThat(notSharedResult.subText()).isNull()
        assertThat(notSharedResult.conversationTitle()).isEqualTo("roomDisplayName")
    }

    // A chat's threads share its notification (TL-NTF-002)
    @Test
    fun `messages all in one thread keep the chat's title and conversation, and open the thread`() = runTest {
        val result = createNotificationCreator().createRoomNotification(events = listOf(aNotifiableMessageEvent(threadId = A_THREAD_ID)))
        assertThat(result.conversationTitle()).isEqualTo("roomDisplayName")
        assertThat(NotificationCompat.getShortcutId(result)).isEqualTo(createShortcutId(A_SESSION_ID, A_ROOM_ID))
        assertThat(result.openedThreadId()).isEqualTo(A_THREAD_ID.value)
        assertThat(result.messages().map { it.extras.getString(DefaultNotificationCreator.MESSAGE_THREAD_ID) }).containsExactly(A_THREAD_ID.value)
    }

    @Test
    fun `a thread's message added to the chat's others opens the chat, whichever came first`() = runTest {
        val sut = createNotificationCreator()
        val inChat = aNotifiableMessageEvent(body = "In the chat")
        val inThread = aNotifiableMessageEvent(eventId = AN_EVENT_ID_2, body = "In a thread", threadId = A_THREAD_ID)
        for ((first, second) in listOf(inChat to inThread, inThread to inChat)) {
            val existingNotification = sut.createRoomNotification(events = listOf(first))
            val result = sut.createRoomNotification(events = listOf(second), existingNotification = existingNotification)
            assertThat(result.messageTexts()).containsExactly(first.body, second.body).inOrder()
            assertThat(result.openedThreadId()).isNull()
            assertThat(result.closesOnTap()).isFalse()
        }
    }

    @Test
    fun `a thread's only message outlasts the system's limit of 25`() = runTest {
        val sut = createNotificationCreator()
        val inThread = aNotifiableMessageEvent(eventId = EventId("\$thread"), body = "In a thread", threadId = A_THREAD_ID)
        val inChat = List(25) { aNotifiableMessageEvent(eventId = EventId("\$chat$it"), body = "Message $it") }
        val expected = listOf("In a thread") + List(24) { "Message ${it + 1}" }
        assertThat(sut.createRoomNotification(events = listOf(inThread) + inChat).messageTexts()).isEqualTo(expected)
        val existingNotification = sut.createRoomNotification(events = listOf(inThread) + inChat.take(24))
        assertThat(existingNotification.messageTexts()).hasSize(25)
        val result = sut.createRoomNotification(events = inChat.takeLast(1), existingNotification = existingNotification)
        assertThat(result.messageTexts()).isEqualTo(expected)
    }

    @Test
    fun `a thread's only message outlasts pictures with captions, which take two places each`() = runTest {
        val inThread = aNotifiableMessageEvent(eventId = EventId("\$thread"), body = "In a thread", threadId = A_THREAD_ID)
        val pictures = List(13) {
            aNotifiableMessageEvent(eventId = EventId("\$picture$it"), body = "Caption $it").copy(imageUriString = "aUri", imageMimeType = "image/jpeg")
        }
        val texts = createNotificationCreator().createRoomNotification(events = listOf(inThread) + pictures).messageTexts()
        assertThat(texts).hasSize(25)
        assertThat(texts.first()).isEqualTo("In a thread")
        assertThat(texts.last()).isEqualTo("Caption 12")
    }

    @Test
    fun `an update takes the channel of the messages it adds, except for the user's own reply`() = runTest {
        val sut = createNotificationCreator(
            notificationChannels = FakeNotificationChannels(channelIdForMessage = { _, noisy -> if (noisy) "noisy" else "silent" }),
        )
        val silent = aNotifiableMessageEvent(eventId = AN_EVENT_ID)
        val noisyInThread = aNotifiableMessageEvent(eventId = AN_EVENT_ID_2, threadId = A_THREAD_ID, noisy = true)
        val ownReply = aNotifiableMessageEvent(eventId = EventId("\$reply")).copy(outGoingMessage = true)
        val silentNotification = sut.createRoomNotification(events = listOf(silent))
        assertThat(silentNotification.channelId).isEqualTo("silent")
        val noisyNotification = sut.createRoomNotification(events = listOf(noisyInThread), existingNotification = silentNotification)
        assertThat(noisyNotification.channelId).isEqualTo("noisy")
        assertThat(sut.createRoomNotification(events = listOf(ownReply), existingNotification = noisyNotification).channelId).isEqualTo("noisy")
        assertThat(sut.createRoomNotification(events = listOf(silent), existingNotification = noisyNotification).channelId).isEqualTo("noisy")
        val another = silent.copy(eventId = EventId("\$another"))
        assertThat(sut.createRoomNotification(events = listOf(another), existingNotification = noisyNotification).channelId).isEqualTo("silent")
    }

    // Only a silenced device has a call without a sound (TL-NTF-001)
    @Test
    fun `a call without a sound takes the silent call channel, also in a notification that was noisy`() = runTest {
        val sut = createNotificationCreator(
            notificationChannels = FakeNotificationChannels(
                channelForIncomingCall = { "call" },
                channelForSilencedCall = { "silencedCall" },
                channelIdForMessage = { _, noisy -> if (noisy) "noisy" else "silent" },
            ),
        )
        val noisyCall = aNotifiableMessageEvent(eventId = AN_EVENT_ID_2, type = EventType.RTC_NOTIFICATION, noisy = true)
        val silentCall = noisyCall.copy(noisy = false)
        assertThat(sut.createRoomNotification(events = listOf(noisyCall)).channelId).isEqualTo("call")
        assertThat(sut.createRoomNotification(events = listOf(silentCall)).channelId).isEqualTo("silencedCall")
        val existingNotification = sut.createRoomNotification(events = listOf(aNotifiableMessageEvent(noisy = true)))
        assertThat(existingNotification.channelId).isEqualTo("noisy")
        val result = sut.createRoomNotification(events = listOf(silentCall), existingNotification = existingNotification)
        assertThat(result.channelId).isEqualTo("silencedCall")
    }

    @Suppress("DEPRECATION")
    @Test
    @Config(sdk = [Build.VERSION_CODES.N])
    fun `on Android 7, which has no channels, a call without a sound has no sound or vibration of its own`() = runTest {
        val silentCall = aNotifiableMessageEvent(type = EventType.RTC_NOTIFICATION, noisy = false)
        val result = createNotificationCreator().createRoomNotification(events = listOf(silentCall))
        assertThat(result.sound).isNull()
        assertThat(result.vibrate).isNull()
        assertThat(result.defaults and (Notification.DEFAULT_SOUND or Notification.DEFAULT_VIBRATE)).isEqualTo(0)
    }

    private suspend fun NotificationCreator.createRoomNotification(
        events: List<NotifiableMessageEvent>,
        existingNotification: Notification? = null,
        notificationAccountParams: NotificationAccountParams = aNotificationAccountParams(),
        showSessionId: Boolean = false,
    ) = createMessagesListNotification(
        notificationAccountParams = notificationAccountParams,
        roomInfo = RoomEventGroupInfo(
            sessionId = A_SESSION_ID,
            roomId = A_ROOM_ID,
            roomDisplayName = "roomDisplayName",
            hasSmartReplyError = false,
            shouldBing = events.any { it.noisy },
            customSound = null,
            isUpdated = false,
            showSessionId = showSessionId,
        ),
        largeIcon = null,
        lastMessageTimestamp = 123_456L,
        tickerText = "tickerText",
        existingNotification = existingNotification,
        imageLoader = FakeImageLoader(),
        events = events,
    )

    private fun Notification.conversationTitle(): String? =
        NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(this)?.conversationTitle?.toString()

    private fun Notification.subText(): String? = extras.getCharSequence(NotificationCompat.EXTRA_SUB_TEXT)?.toString()

    private fun Notification.messageTexts(): List<String?> = messages().map { it.text?.toString() }

    private fun Notification.messageEventIds(): List<String?> = messages().map { it.extras.getString(DefaultNotificationCreator.MESSAGE_EVENT_ID) }

    private fun Notification.messages(): List<NotificationCompat.MessagingStyle.Message> {
        return checkNotNull(NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(this)).messages
    }

    private fun Notification.commonAssertions(
        expectedGroup: String? = aMatrixUser().userId.value,
        expectedCategory: String? = NotificationCompat.CATEGORY_MESSAGE,
    ) {
        assertThat(contentIntent).isNotNull()
        assertThat(group).isEqualTo(expectedGroup)
        assertThat(category).isEqualTo(expectedCategory)
    }
}

private const val A_CHANNEL_ID = "aChannelId"

const val MARK_AS_READ_ACTION_TITLE = "MarkAsReadAction"
const val QUICK_REPLY_ACTION_TITLE = "QuickReplyAction"
const val ACCEPT_INVITATION_ACTION_TITLE = "AcceptInvitationAction"
const val REJECT_INVITATION_ACTION_TITLE = "RejectInvitationAction"

fun createNotificationCreator(
    context: Context = RuntimeEnvironment.getApplication(),
    buildMeta: BuildMeta = aBuildMeta(),
    notificationChannels: NotificationChannels = createNotificationChannels(),
    bitmapLoader: NotificationBitmapLoader = DefaultNotificationBitmapLoader(
        context = context,
        sdkIntProvider = FakeBuildVersionSdkIntProvider(Build.VERSION_CODES.R),
        initialsAvatarBitmapGenerator = FakeInitialsAvatarBitmapGenerator(),
    ),
): NotificationCreator {
    return DefaultNotificationCreator(
        context = context,
        notificationChannels = notificationChannels,
        stringProvider = FakeStringProvider("test"),
        buildMeta = buildMeta,
        pendingIntentFactory = PendingIntentFactory(
            context,
            FakeIntentProvider(),
            FakeSystemClock(),
            NotificationActionIds(buildMeta),
        ),
        chatNotificationTarget = createChatNotificationTarget(),
        bitmapLoader = bitmapLoader,
        acceptInvitationActionFactory = AcceptInvitationActionFactory(
            context = context,
            actionIds = NotificationActionIds(buildMeta),
            stringProvider = FakeStringProvider(ACCEPT_INVITATION_ACTION_TITLE),
            clock = FakeSystemClock(),
        ),
        rejectInvitationActionFactory = RejectInvitationActionFactory(
            context = context,
            actionIds = NotificationActionIds(buildMeta),
            stringProvider = FakeStringProvider(REJECT_INVITATION_ACTION_TITLE),
            clock = FakeSystemClock(),
        ),
    )
}

fun createNotificationChannels(): NotificationChannels { // Telement: no channel per account (TL-FND-002)
    val context = RuntimeEnvironment.getApplication()
    val notificationManagerCompat = NotificationManagerCompat.from(context)
    return DefaultNotificationChannels(
        notificationManager = notificationManagerCompat,
        stringProvider = FakeStringProvider(""),
        context = context,
        appPreferencesStore = io.element.android.libraries.preferences.test.InMemoryAppPreferencesStore(),
        coroutineDispatchers = CoroutineDispatchers.Default,
    )
}
