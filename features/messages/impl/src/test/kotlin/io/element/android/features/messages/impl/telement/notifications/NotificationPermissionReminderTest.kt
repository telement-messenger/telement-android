/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telement.notifications

import android.Manifest
import android.os.Build
import androidx.compose.runtime.Composable
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.element.android.features.messages.impl.timeline.aTimelineItemEvent
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.matrix.api.room.SendQueueUpdate
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.A_TRANSACTION_ID
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.permissions.api.PermissionsEvent
import io.element.android.libraries.permissions.api.PermissionsPresenter
import io.element.android.libraries.permissions.api.PermissionsState
import io.element.android.libraries.permissions.api.aPermissionsState
import io.element.android.libraries.permissions.test.FakePermissionStateProvider
import io.element.android.libraries.permissions.test.InMemoryPermissionsStore
import io.element.android.libraries.push.test.telement.FakeSharedNotificationSwitch
import io.element.android.services.toolbox.test.sdk.FakeBuildVersionSdkIntProvider
import io.element.android.tests.testutils.test
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationPermissionReminderTest {
    private val requests = mutableListOf<PermissionsEvent>()
    private val aSentMessage = SendQueueUpdate.SentEvent(A_TRANSACTION_ID, AN_EVENT_ID)
    private val aTimeline = persistentListOf(aTimelineItemEvent(eventId = AN_EVENT_ID_2, transactionId = A_TRANSACTION_ID, isMine = true))

    @Test
    fun `asks Android once after the first message, whichever chat it is in`() = runTest {
        val permissionsStore = InMemoryPermissionsStore(permissionDenied = true)

        send(aSentMessage, aSentMessage, permissionsStore = permissionsStore)

        assertThat(requests).containsExactly(PermissionsEvent.ForceRequestPermissions)
        assertThat(permissionsStore.isPermissionAskedAgain(Manifest.permission.POST_NOTIFICATIONS).first()).isTrue()

        send(aSentMessage, permissionsStore = permissionsStore)
        assertThat(requests).hasSize(1)
    }

    @Test
    fun `finds the message by its event too, as the homeserver may have sent it back already`() = runTest {
        send(aSentMessage, timelineItems = persistentListOf(aTimelineItemEvent(eventId = AN_EVENT_ID, isMine = true)))

        assertThat(requests).hasSize(1)
    }

    @Test
    fun `doesn't ask while a message waits or after it failed`() = runTest {
        send(SendQueueUpdate.NewLocalEvent(A_TRANSACTION_ID), SendQueueUpdate.SendError(A_TRANSACTION_ID, isRecoverable = false))

        assertThat(requests).isEmpty()
    }

    @Test
    fun `doesn't ask for what isn't a message on this screen`() = runTest {
        // A reaction, which the timeline has no item for, or a message in a thread
        send(aSentMessage, timelineItems = persistentListOf(aTimelineItemEvent(eventId = AN_EVENT_ID_2)))

        assertThat(requests).isEmpty()
    }

    @Test
    fun `doesn't ask in a chat with only the user`() = runTest {
        send(aSentMessage, activeMembersCount = 1)

        assertThat(requests).isEmpty()
    }

    @Test
    fun `asks only a user who put it off and still wants notifications`() = runTest {
        assertNeverAsks("Allowed", isGranted = true)
        assertNeverAsks("Not put off", permissionsStore = InMemoryPermissionsStore(permissionAsked = true))
        assertNeverAsks("Asked again before", permissionsStore = InMemoryPermissionsStore(permissionDenied = true, permissionAskedAgain = true))
        assertNeverAsks("Turned off in the app", isSwitchOn = false)
        assertNeverAsks("Before Android 13", sdkInt = Build.VERSION_CODES.S_V2)
    }

    @Test
    fun `notices when the permission was granted while the chat was open`() = runTest {
        val permissionStateProvider = FakePermissionStateProvider(permissionGranted = false)
        val permissionsStore = InMemoryPermissionsStore(permissionDenied = true)

        send(aSentMessage, permissionsStore = permissionsStore, permissionStateProvider = permissionStateProvider) {
            permissionStateProvider.setPermissionGranted()
        }

        assertThat(requests).isEmpty()
        assertThat(permissionsStore.isPermissionAskedAgain(Manifest.permission.POST_NOTIFICATIONS).first()).isTrue()
    }

    @Test
    fun `doesn't ask when the user allowed it after all, and took that back in Android's settings`() = runTest {
        val permissionsStore = InMemoryPermissionsStore(permissionDenied = true)
        send(permissionsStore = permissionsStore, permissionStateProvider = FakePermissionStateProvider(permissionGranted = true))

        send(aSentMessage, permissionsStore = permissionsStore)

        assertThat(requests).isEmpty()
    }

    private suspend fun TestScope.assertNeverAsks(
        reason: String,
        isGranted: Boolean = false,
        permissionsStore: InMemoryPermissionsStore = InMemoryPermissionsStore(permissionDenied = true),
        isSwitchOn: Boolean = true,
        sdkInt: Int = Build.VERSION_CODES.TIRAMISU,
    ) {
        send(
            aSentMessage,
            permissionsStore = permissionsStore,
            permissionStateProvider = FakePermissionStateProvider(permissionGranted = isGranted),
            isSwitchOn = isSwitchOn,
            sdkInt = sdkInt,
        )
        assertWithMessage(reason).that(requests).isEmpty()
    }

    /** Opens a chat, sends the [updates] of its send queue and leaves it. */
    private suspend fun TestScope.send(
        vararg updates: SendQueueUpdate,
        timelineItems: ImmutableList<TimelineItem> = aTimeline,
        activeMembersCount: Long = 2,
        permissionsStore: InMemoryPermissionsStore = InMemoryPermissionsStore(permissionDenied = true),
        permissionStateProvider: FakePermissionStateProvider = FakePermissionStateProvider(permissionGranted = false),
        isSwitchOn: Boolean = true,
        sdkInt: Int = Build.VERSION_CODES.TIRAMISU,
        whileOpen: () -> Unit = {},
    ) {
        val room = FakeJoinedRoom().apply { givenRoomInfo(aRoomInfo(activeMembersCount = activeMembersCount)) }
        val reminder = NotificationPermissionReminder(
            room = room,
            permissionStateProvider = permissionStateProvider,
            permissionsStore = permissionsStore,
            permissionsPresenterFactory = createPermissionsPresenterFactory(),
            sharedNotificationSwitch = FakeSharedNotificationSwitch().apply { set(isSwitchOn) },
            buildVersionSdkIntProvider = FakeBuildVersionSdkIntProvider(sdkInt),
        )
        Presenter { reminder.Remind(timelineItems) }.test {
            advanceUntilIdle()
            whileOpen()
            for (update in updates) {
                room.givenSendQueueUpdate(update)
                advanceUntilIdle()
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun createPermissionsPresenterFactory() = object : PermissionsPresenter.Factory {
        override fun create(permission: String) = object : PermissionsPresenter {
            @Composable
            override fun present(): PermissionsState {
                assertThat(permission).isEqualTo(Manifest.permission.POST_NOTIFICATIONS)
                return aPermissionsState(showDialog = false).copy(eventSink = { requests += it })
            }
        }
    }
}
