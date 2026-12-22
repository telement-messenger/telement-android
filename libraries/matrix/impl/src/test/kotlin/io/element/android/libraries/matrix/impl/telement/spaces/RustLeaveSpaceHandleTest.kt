/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.spaces

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.RoomMembershipObserver
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustSpaceRoom
import io.element.android.libraries.matrix.impl.spaces.RustLeaveSpaceHandle
import io.element.android.libraries.matrix.impl.spaces.SpaceRoomMapper
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_ID_3
import io.element.android.libraries.matrix.test.A_ROOM_ID_4
import io.element.android.libraries.matrix.test.A_SPACE_ID
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.matrix.rustcomponents.sdk.LeaveSpaceRoom
import org.matrix.rustcomponents.sdk.RoomType

class RustLeaveSpaceHandleTest {
    @Test
    fun `rooms doesn't offer to leave image pack rooms`() = runTest {
        val sut = RustLeaveSpaceHandle(
            id = A_SPACE_ID,
            spaceRoomMapper = SpaceRoomMapper(),
            roomMembershipObserver = RoomMembershipObserver(),
            sessionCoroutineScope = backgroundScope,
            dispatcher = StandardTestDispatcher(testScheduler),
            innerProvider = {
                FakeFfiLeaveSpaceHandle(
                    roomsResult = {
                        listOf(
                            aLeaveSpaceRoom(A_SPACE_ID, RoomType.Space),
                            aLeaveSpaceRoom(A_ROOM_ID, RoomType.Room),
                            aLeaveSpaceRoom(A_ROOM_ID_2, RoomType.Custom("com.beeper.image_pack")),
                            aLeaveSpaceRoom(A_ROOM_ID_3, RoomType.Custom("m.image_pack")),
                            aLeaveSpaceRoom(A_ROOM_ID_4, RoomType.Custom("org.example.game")),
                        )
                    },
                )
            },
        )
        val roomIds = sut.rooms().getOrThrow().map { it.spaceRoom.roomId }
        assertThat(roomIds).containsExactly(A_SPACE_ID, A_ROOM_ID, A_ROOM_ID_4).inOrder()
    }

    private fun aLeaveSpaceRoom(roomId: RoomId, roomType: RoomType) = LeaveSpaceRoom(
        spaceRoom = aRustSpaceRoom(roomId = roomId, roomType = roomType),
        isLastOwner = false,
        areCreatorsPrivileged = false,
    )
}
