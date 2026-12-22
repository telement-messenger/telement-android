/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telement.room

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.room.recent.getRecentlyVisitedRoomInfoFlow
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Test

class RecentRoomTest {
    @Test
    fun `a recently visited image pack room isn't suggested`() = runTest {
        val client = FakeMatrixClient().apply {
            listOf(
                aRoomInfo(id = A_ROOM_ID),
                aRoomInfo(id = A_ROOM_ID_2, isImagePackRoom = true),
            ).forEach { roomInfo ->
                givenGetRoomResult(roomInfo.id, FakeBaseRoom(roomId = roomInfo.id, initialRoomInfo = roomInfo))
                trackRecentlyVisitedRoom(roomInfo.id)
            }
        }
        assertThat(client.getRecentlyVisitedRoomInfoFlow { true }.toList().map { it.id }).containsExactly(A_ROOM_ID)
    }
}
