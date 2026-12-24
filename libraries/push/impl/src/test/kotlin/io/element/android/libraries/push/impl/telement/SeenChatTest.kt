/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import com.google.common.truth.Truth.assertThat
import io.element.android.features.lockscreen.api.LockScreenLockState
import io.element.android.features.lockscreen.test.FakeLockScreenService
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.AN_EVENT_ID_3
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_THREAD_ID
import io.element.android.libraries.push.impl.notifications.createDefaultNotificationDrawerManager
import io.element.android.libraries.push.impl.notifications.fixtures.A_NOTIFICATION
import io.element.android.libraries.push.impl.notifications.fixtures.aNotifiableMessageEvent
import io.element.android.services.appnavstate.api.AppNavigationState
import io.element.android.services.appnavstate.test.FakeAppNavigationStateService
import io.element.android.services.appnavstate.test.aNavigationState
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SeenChatTest : RobolectricTest() {
    private val drawer = InMemoryNotificationDrawer()
    private val lockScreenService = FakeLockScreenService().apply { setLockState(LockScreenLockState.Unlocked) }
    private val inChat = aNavigationState(A_SESSION_ID, A_ROOM_ID)
    private val appNavigationStateService = FakeAppNavigationStateService(AppNavigationState(inChat, isInForeground = false))

    @Test
    fun `the messages of a chat behind a call stay and new ones notify, until the chat is visible`() = runTest {
        drawer.showMessages(aShownMessage("Unread", AN_EVENT_ID))
        val sut = createDrawerManager()
        runCurrent()
        assertThat(drawer.messageTexts()).containsExactly("Unread")
        sut.onNotifiableEventsReceived(listOf(aNotifiableMessageEvent(eventId = AN_EVENT_ID_2)))
        assertThat(drawer.messagesNotification()).isEqualTo(A_NOTIFICATION)

        drawer.showMessages(aShownMessage("Unread", AN_EVENT_ID))
        appNavigationStateService.emitNavigationState(AppNavigationState(inChat, isInForeground = true))
        runCurrent()
        assertThat(drawer.messagesNotification()).isNull()
        sut.onNotifiableEventsReceived(listOf(aNotifiableMessageEvent(eventId = AN_EVENT_ID_2)))
        assertThat(drawer.messagesNotification()).isNull()
    }

    @Test
    fun `locking the phone in a thread leaves the messages of the chat behind it`() = runTest {
        drawer.showMessages(aShownMessage("In the chat", AN_EVENT_ID))
        appNavigationStateService.emitNavigationState(AppNavigationState(aNavigationState(A_SESSION_ID, A_ROOM_ID, A_THREAD_ID), isInForeground = true))
        createDrawerManager()
        runCurrent()
        // The thread's screen goes back to the chat as it stops
        appNavigationStateService.emitNavigationState(AppNavigationState(inChat, isInForeground = false))
        runCurrent()
        assertThat(drawer.messageTexts()).containsExactly("In the chat")
    }

    @Test
    fun `with the app locked, nothing is seen before it is unlocked`() = runTest {
        drawer.showMessages(aShownMessage("Unread", AN_EVENT_ID))
        lockScreenService.setLockState(LockScreenLockState.Locked)
        appNavigationStateService.emitNavigationState(AppNavigationState(inChat, isInForeground = true))
        createDrawerManager()
        runCurrent()
        assertThat(drawer.messageTexts()).containsExactly("Unread")
        lockScreenService.setLockState(LockScreenLockState.Unlocked)
        runCurrent()
        assertThat(drawer.messagesNotification()).isNull()
    }

    @Test
    fun `the open chat's messages leave the general notification, once the chat is visible`() = runTest {
        drawer.showGeneral(GeneralEvent(A_ROOM_ID, AN_EVENT_ID), GeneralEvent(A_ROOM_ID_2, AN_EVENT_ID_2), GeneralEvent(A_ROOM_ID, AN_EVENT_ID_3))
        drawer.showSummary()
        lockScreenService.setLockState(LockScreenLockState.Locked)
        appNavigationStateService.emitNavigationState(AppNavigationState(inChat, isInForeground = true))
        createDrawerManager()
        runCurrent()
        assertThat(drawer.generalNotification()?.generalEvents()).hasSize(3)

        lockScreenService.setLockState(LockScreenLockState.Unlocked)
        runCurrent()
        assertThat(drawer.generalNotification()?.generalEvents()).containsExactly(GeneralEvent(A_ROOM_ID_2, AN_EVENT_ID_2))
        assertThat(drawer.generalNotification()?.generalEventCount()).isEqualTo(1)

        appNavigationStateService.emitNavigationState(AppNavigationState(aNavigationState(A_SESSION_ID, A_ROOM_ID_2), isInForeground = true))
        runCurrent()
        assertThat(drawer.generalNotification()).isNull()
        assertThat(drawer.isSummaryShown()).isFalse()
    }

    @Test
    fun `an open thread leaves the chat's messages in the general notification`() = runTest {
        drawer.showGeneral(GeneralEvent(A_ROOM_ID, AN_EVENT_ID))
        appNavigationStateService.emitNavigationState(AppNavigationState(aNavigationState(A_SESSION_ID, A_ROOM_ID, A_THREAD_ID), isInForeground = true))
        createDrawerManager()
        runCurrent()
        assertThat(drawer.generalNotification()?.generalEvents()).hasSize(1)
    }

    @Test
    fun `missed messages that no chat is known for leave the general notification when the app comes back on a chat or a thread`() = runTest {
        for (threadId in listOf(null, A_THREAD_ID)) {
            drawer.showGeneral(GeneralEvent(UNKNOWN_CHAT, missedIn(UNKNOWN_CHAT)), GeneralEvent(A_ROOM_ID_2, AN_EVENT_ID))
            appNavigationStateService.emitNavigationState(AppNavigationState(aNavigationState(A_SESSION_ID, A_ROOM_ID, threadId), isInForeground = true))
            createDrawerManager()
            runCurrent()
            assertThat(drawer.generalNotification()?.generalEvents()).containsExactly(GeneralEvent(A_ROOM_ID_2, AN_EVENT_ID))
        }
    }

    private fun TestScope.createDrawerManager() = createDefaultNotificationDrawerManager(
        notificationDisplayer = drawer,
        activeNotificationsProvider = drawer.activeNotificationsProvider,
        appNavigationStateService = appNavigationStateService,
        lockScreenService = lockScreenService,
    )
}
