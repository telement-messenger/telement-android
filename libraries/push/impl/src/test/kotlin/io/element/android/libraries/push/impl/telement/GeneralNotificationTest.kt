/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import androidx.core.app.NotificationCompat
import com.google.common.truth.Truth.assertThat
import io.element.android.features.lockscreen.test.FakeLockScreenService
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.push.impl.notifications.createDefaultNotificationDrawerManager
import io.element.android.libraries.push.impl.notifications.factories.createNotificationCreator
import io.element.android.libraries.push.impl.notifications.fixtures.aFallbackNotifiableEvent
import io.element.android.libraries.push.impl.notifications.fixtures.aNotifiableMessageEvent
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test

class GeneralNotificationTest : RobolectricTest() {
    private val drawer = InMemoryNotificationDrawer()

    @Test
    fun `an event that can't be shown joins the account's notifications and closes none`() = runTest {
        drawer.showMessages(aShownMessage("Unread", AN_EVENT_ID), roomId = A_ROOM_ID)
        drawer.showInvite(A_ROOM_ID_2)
        drawer.showSummary()
        createDrawerManager(isPinSetup = false).onNotifiableEventsReceived(listOf(aFallbackNotifiableEvent(eventId = AN_EVENT_ID_2)))
        assertThat(drawer.messageTexts(A_ROOM_ID)).containsExactly("Unread")
        assertThat(drawer.isInviteShown(A_ROOM_ID_2)).isTrue()
        assertThat(drawer.isSummaryShown()).isTrue()
        assertThat(generalText()).isEqualTo("test (1) 1")
    }

    @Test
    fun `with an app PIN, the general notification takes over what was shown before it was set`() = runTest {
        drawer.showMessages(aShownMessage("Shown before", AN_EVENT_ID), aShownMessage("My reply", isOwn = true), roomId = A_ROOM_ID)
        drawer.showInvite(A_ROOM_ID_2, AN_EVENT_ID_2)
        drawer.showSummary()
        val sut = createDrawerManager(isPinSetup = true)
        sut.onNotifiableEventsReceived(listOf(aNotifiableMessageEvent(eventId = EventId("\$new"))))
        assertThat(drawer.messageTexts(A_ROOM_ID)).isNull()
        assertThat(drawer.isInviteShown(A_ROOM_ID_2)).isFalse()
        assertThat(generalText()).isEqualTo("test (3) 3")
        sut.onNotifiableEventsReceived(listOf(aNotifiableMessageEvent(eventId = EventId("\$newer"))))
        assertThat(generalText()).isEqualTo("test (4) 4")
    }

    private fun generalText(): String? = drawer.generalNotification()?.extras?.getCharSequence(NotificationCompat.EXTRA_TEXT)?.toString()

    private fun TestScope.createDrawerManager(isPinSetup: Boolean) = createDefaultNotificationDrawerManager(
        notificationDisplayer = drawer,
        activeNotificationsProvider = drawer.activeNotificationsProvider,
        notificationCreator = createNotificationCreator(),
        lockScreenService = FakeLockScreenService().apply { setIsPinSetup(isPinSetup) },
    )
}
