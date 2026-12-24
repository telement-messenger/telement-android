/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import com.google.common.truth.Truth.assertThat
import io.element.android.features.networkmonitor.test.FakeNetworkMonitor
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID_2
import io.element.android.libraries.matrix.test.FakeMatrixClientProvider
import io.element.android.libraries.push.impl.notifications.createDefaultNotificationDrawerManager
import io.element.android.libraries.push.impl.notifications.fixtures.aFallbackNotifiableEvent
import io.element.android.libraries.push.impl.notifications.fixtures.aNotifiableMessageEvent
import io.element.android.libraries.push.impl.notifications.fixtures.anInviteNotifiableEvent
import io.element.android.libraries.push.impl.push.DefaultOnNotifiableEventReceived
import io.element.android.libraries.workmanager.api.WorkManagerRequestBuilder
import io.element.android.libraries.workmanager.api.WorkManagerWorkerType
import io.element.android.libraries.workmanager.test.FakeWorkManagerScheduler
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ClearReadNotificationsSchedulerTest : RobolectricTest() {
    private val drawer = InMemoryNotificationDrawer()
    private val submitted = mutableListOf<WorkManagerRequestBuilder>()
    private val systemClock = FakeSystemClock(epochMillisResult = 0)
    private val scheduler = ClearReadNotificationsScheduler(
        readNotifications = ReadNotifications(
            matrixClientProvider = FakeMatrixClientProvider(),
            activeNotificationsProvider = drawer.activeNotificationsProvider,
            shownMessages = createShownMessages(drawer.activeNotificationsProvider, drawer),
        ),
        networkMonitor = FakeNetworkMonitor(),
        workManagerScheduler = FakeWorkManagerScheduler(submitLambda = { submitted.add(it) }),
        systemClock = systemClock,
    )

    @Test
    fun `counts that come without a message or an invite on the screen start no work`() = runTest {
        drawer.showSummary()
        scheduler.onCounts(A_SESSION_ID)
        assertThat(submitted).isEmpty()
    }

    @Test
    fun `counts that come with a message or an invite on the screen start the session's run anew, once there is a network`() = runTest {
        drawer.showMessages(aShownMessage("Read"))
        scheduler.onCounts(A_SESSION_ID)
        drawer.clearAll()
        drawer.showInvite()
        scheduler.onCounts(A_SESSION_ID)
        assertThat(submitted).hasSize(2)
        val work = submitted.first().build().getOrThrow().single()
        assertThat(work.type).isEqualTo(WorkManagerWorkerType.Unique("read-notifications-$A_SESSION_ID", ExistingWorkPolicy.REPLACE))
        assertThat(work.request.workSpec.workerClassName).isEqualTo(ClearReadNotificationsWorker::class.java.name)
        assertThat(work.request.workSpec.input.getString(ClearReadNotificationsWorker.SESSION_ID)).isEqualTo(A_SESSION_ID.value)
        assertThat(work.request.workSpec.constraints.requiredNetworkType).isEqualTo(NetworkType.CONNECTED)
        assertThat(work.request.workSpec.expedited).isFalse()
    }

    @Test
    fun `dropped pushes start a run of their own, also without a message on the screen`() = runTest {
        scheduler.onDropped(A_SESSION_ID)
        val work = submitted.single().build().getOrThrow().single()
        assertThat(work.type).isEqualTo(WorkManagerWorkerType.Unique("dropped-pushes-$A_SESSION_ID", ExistingWorkPolicy.REPLACE))
        assertThat(work.request.workSpec.input.getBoolean(ClearReadNotificationsWorker.WERE_DROPPED, false)).isTrue()
    }

    @Test
    fun `counts that come before the message is on the screen start the work once it is`() = runTest {
        val onNotifiableEventReceived = DefaultOnNotifiableEventReceived(
            defaultNotificationDrawerManager = createDefaultNotificationDrawerManager(
                notificationDisplayer = drawer,
                activeNotificationsProvider = drawer.activeNotificationsProvider,
            ),
            clearReadNotificationsScheduler = scheduler,
            coroutineScope = this,
        )
        val message = aNotifiableMessageEvent(timestamp = 1_000)
        onNotifiableEventReceived.onNotifiableEventsReceived(listOf(message))
        advanceUntilIdle()
        assertThat(submitted).isEmpty()

        systemClock.epochMillisResult = 1_500
        scheduler.onCounts(A_SESSION_ID)
        assertThat(submitted).isEmpty()
        onNotifiableEventReceived.onNotifiableEventsReceived(listOf(message))
        advanceUntilIdle()
        assertThat(submitted).hasSize(1)
    }

    @Test
    fun `counts from before the messages were sent, or of another session, start nothing`() = runTest {
        systemClock.epochMillisResult = 1_500
        scheduler.onCounts(A_SESSION_ID)
        scheduler.onShown(listOf(aNotifiableMessageEvent(timestamp = 1_501), aNotifiableMessageEvent(sessionId = A_SESSION_ID_2, timestamp = 1_000)))
        assertThat(submitted).isEmpty()
        scheduler.onShown(listOf(aNotifiableMessageEvent(timestamp = 1_501), aNotifiableMessageEvent(timestamp = 1_500)))
        assertThat(submitted).hasSize(1)
    }

    @Test
    fun `counts from any time before start the work for an invite or an unreadable message, whose time is when they were handled`() = runTest {
        val events = listOf(aFallbackNotifiableEvent(timestamp = 2_000), anInviteNotifiableEvent().copy(timestamp = 2_000))
        events.forEach { scheduler.onShown(listOf(it)) }
        assertThat(submitted).isEmpty()
        systemClock.epochMillisResult = 1_500
        scheduler.onCounts(A_SESSION_ID)
        events.forEach { scheduler.onShown(listOf(it)) }
        assertThat(submitted).hasSize(2)
    }
}
