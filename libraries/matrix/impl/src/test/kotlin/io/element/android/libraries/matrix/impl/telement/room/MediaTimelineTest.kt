/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.room

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.featureflag.test.FakeFeatureFlagService
import io.element.android.libraries.matrix.api.room.CreateTimelineParams
import io.element.android.libraries.matrix.api.room.RoomMembershipObserver
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiRoom
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiRoomListService
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiTimeline
import io.element.android.libraries.matrix.impl.room.JoinedRustRoom
import io.element.android.libraries.matrix.impl.room.RoomContentForwarder
import io.element.android.libraries.matrix.impl.room.RoomInfoMapper
import io.element.android.libraries.matrix.impl.room.RoomSyncSubscriber
import io.element.android.libraries.matrix.impl.room.RustBaseRoom
import io.element.android.libraries.matrix.test.A_DEVICE_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.notificationsettings.FakeNotificationSettingsService
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.matrix.rustcomponents.sdk.TimelineFocus

class MediaTimelineTest {
    @Test
    fun `Media and files lists what was sent in threads, which the chat's timeline hides`() = runTest {
        var timelineFocus: TimelineFocus? = null
        val room = createJoinedRustRoom(
            innerRoom = FakeFfiRoom(
                testScope = backgroundScope,
                timelineWithConfigurationLambda = {
                    timelineFocus = it.focus
                    FakeFfiTimeline()
                },
            ),
        )
        assertThat(room.createTimeline(CreateTimelineParams.MediaOnly).isSuccess).isTrue()
        assertThat(timelineFocus).isEqualTo(TimelineFocus.Live(hideThreadedEvents = false))
        room.destroy()
    }

    private fun TestScope.createJoinedRustRoom(innerRoom: FakeFfiRoom): JoinedRustRoom {
        val dispatchers = testCoroutineDispatchers()
        return JoinedRustRoom(
            baseRoom = RustBaseRoom(
                sessionId = A_SESSION_ID,
                deviceId = A_DEVICE_ID,
                innerRoom = innerRoom,
                coroutineDispatchers = dispatchers,
                roomSyncSubscriber = RoomSyncSubscriber(FakeFfiRoomListService(), dispatchers),
                roomMembershipObserver = RoomMembershipObserver(),
                sessionCoroutineScope = backgroundScope,
                roomInfoMapper = RoomInfoMapper(),
                initialRoomInfo = aRoomInfo(),
            ),
            liveInnerTimeline = FakeFfiTimeline(),
            notificationSettingsService = FakeNotificationSettingsService(),
            coroutineDispatchers = dispatchers,
            systemClock = FakeSystemClock(),
            roomContentForwarder = RoomContentForwarder(FakeFfiRoomListService(), A_USER_ID),
            featureFlagService = FakeFeatureFlagService(),
        )
    }
}
