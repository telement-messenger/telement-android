/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.roomlist

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.roomlist.DynamicRoomList
import io.element.android.libraries.matrix.api.roomlist.RoomList
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiRoom
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiRoomList
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiRoomListDynamicEntriesController
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiRoomListEntriesWithDynamicAdaptersResult
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiRoomListService
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiTaskHandle
import io.element.android.libraries.matrix.impl.telement.room.ImagePackRoomTypes
import io.element.android.libraries.matrix.impl.telement.room.aRustRoomCreateEvent
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_ID_3
import io.element.android.libraries.matrix.test.A_ROOM_ID_4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.matrix.rustcomponents.sdk.LatestEventValue
import org.matrix.rustcomponents.sdk.RoomListEntriesUpdate
import org.matrix.rustcomponents.sdk.RoomListLoadingState
import org.matrix.rustcomponents.sdk.RoomListLoadingStateResult
import kotlin.coroutines.EmptyCoroutineContext

class RoomListFactoryTest {
    private val anImagePackRoomId = RoomId("!pack:domain")

    @Test
    fun `createRoomList should work`() = runTest {
        val sut = RoomListFactory(
            innerRoomListService = FakeFfiRoomListService(),
            imagePackRoomTypes = ImagePackRoomTypes(), // Telement: which rooms aren't chats (TL-LST-023)
        )
        sut.createRoomList(
            pageSize = 10,
            coroutineContext = EmptyCoroutineContext,
            coroutineScope = backgroundScope,
        ) {
            FakeFfiRoomList()
        }
    }

    @Test
    fun `when the room list scope is cancelled, the destroyed controller is not used anymore`() = runTest {
        val controller = FakeFfiRoomListDynamicEntriesController()
        val roomListScope = CoroutineScope(coroutineContext + Job())
        val sut = RoomListFactory(
            innerRoomListService = FakeFfiRoomListService(),
            imagePackRoomTypes = ImagePackRoomTypes(),
        )
        val roomList = sut.createRoomList(
            pageSize = 10,
            coroutineContext = EmptyCoroutineContext,
            coroutineScope = roomListScope,
        ) {
            FakeFfiRoomList(
                entriesWithDynamicAdaptersResult = { FakeFfiRoomListEntriesWithDynamicAdaptersResult(controller) },
            )
        }
        runCurrent()
        roomListScope.cancel()
        runCurrent()
        assertThat(controller.isDestroyed).isTrue()
        roomList.loadMore()
    }

    @Test
    fun `image pack rooms are left out, and later updates still hit the right rooms`() = runTest {
        val innerRoomList = aRustRoomList()
        val roomList = createRoomList(innerRoomList)
        innerRoomList.emitEntries(RoomListEntriesUpdate.Reset(listOf(aRustRoom(A_ROOM_ID), anImagePackRoom(), aRustRoom(A_ROOM_ID_2))))
        runCurrent()
        assertThat(roomList.roomIds()).containsExactly(A_ROOM_ID, A_ROOM_ID_2).inOrder()
        innerRoomList.emitEntries(RoomListEntriesUpdate.Insert(2u, aRustRoom(A_ROOM_ID_3)))
        runCurrent()
        assertThat(roomList.roomIds()).containsExactly(A_ROOM_ID, A_ROOM_ID_3, A_ROOM_ID_2).inOrder()
        innerRoomList.emitEntries(RoomListEntriesUpdate.Set(3u, aRustRoom(A_ROOM_ID_4)))
        runCurrent()
        assertThat(roomList.roomIds()).containsExactly(A_ROOM_ID, A_ROOM_ID_3, A_ROOM_ID_4).inOrder()
        innerRoomList.emitEntries(RoomListEntriesUpdate.Remove(2u))
        runCurrent()
        assertThat(roomList.roomIds()).containsExactly(A_ROOM_ID, A_ROOM_ID_4).inOrder()
        innerRoomList.emitEntries(RoomListEntriesUpdate.Remove(1u))
        runCurrent()
        assertThat(roomList.roomIds()).containsExactly(A_ROOM_ID, A_ROOM_ID_4).inOrder()
    }

    @Test
    fun `no list ever has an image pack room`() = runTest {
        val innerRoomList = aRustRoomList()
        val roomList = createRoomList(innerRoomList)
        roomList.summaries.test {
            innerRoomList.emitEntries(RoomListEntriesUpdate.PushBack(anImagePackRoom()), RoomListEntriesUpdate.PushBack(aRustRoom(A_ROOM_ID)))
            assertThat(awaitItem().map { it.roomId }).containsExactly(A_ROOM_ID)
        }
    }

    @Test
    fun `the number of rooms leaves out the image pack rooms`() = runTest {
        val innerRoomList = aRustRoomList(numberOfRooms = 3u)
        val roomList = createRoomList(innerRoomList)
        assertThat(roomList.loadingState.value).isEqualTo(RoomList.LoadingState.Loaded(numberOfRooms = 3))
        innerRoomList.emitEntries(RoomListEntriesUpdate.Reset(listOf(aRustRoom(A_ROOM_ID), anImagePackRoom(), aRustRoom(A_ROOM_ID_2))))
        runCurrent()
        assertThat(roomList.loadingState.value).isEqualTo(RoomList.LoadingState.Loaded(numberOfRooms = 2))
    }

    @Test
    fun `an account with only image pack rooms has no rooms`() = runTest {
        val innerRoomList = aRustRoomList(numberOfRooms = 1u)
        val roomList = createRoomList(innerRoomList)
        innerRoomList.emitEntries(RoomListEntriesUpdate.Append(listOf(anImagePackRoom())))
        runCurrent()
        assertThat(roomList.roomIds()).isEmpty()
        assertThat(roomList.loadingState.value).isEqualTo(RoomList.LoadingState.Loaded(numberOfRooms = 0))
    }

    @Test
    fun `imagePackRooms has only the image pack rooms and repeats nothing for updates of chats`() = runTest {
        val innerRoomList = aRustRoomList()
        val roomList = createRoomList(innerRoomList)
        roomList.imagePackRooms.test {
            innerRoomList.emitEntries(RoomListEntriesUpdate.Reset(listOf(aRustRoom(A_ROOM_ID), anImagePackRoom(), aRustRoom(A_ROOM_ID_2))))
            assertThat(awaitItem().map { it.roomId }).containsExactly(anImagePackRoomId)
            innerRoomList.emitEntries(RoomListEntriesUpdate.Remove(0u))
            runCurrent()
            expectNoEvents()
            innerRoomList.emitEntries(RoomListEntriesUpdate.Remove(0u))
            assertThat(awaitItem()).isEmpty()
        }
    }

    private fun TestScope.createRoomList(innerRoomList: FakeFfiRoomList): RustDynamicRoomList {
        return RoomListFactory(
            innerRoomListService = FakeFfiRoomListService(),
            imagePackRoomTypes = ImagePackRoomTypes(),
        ).createRoomList(
            pageSize = 10,
            coroutineContext = EmptyCoroutineContext,
            coroutineScope = backgroundScope,
        ) {
            innerRoomList
        }.also {
            // Let the list listen to its entries
            runCurrent()
        }
    }

    private fun aRustRoomList(numberOfRooms: UInt? = null) = FakeFfiRoomList(
        entriesWithDynamicAdaptersResult = { FakeFfiRoomListEntriesWithDynamicAdaptersResult() },
        loadingStateResult = {
            RoomListLoadingStateResult(
                state = RoomListLoadingState.Loaded(maximumNumberOfRooms = numberOfRooms),
                stateStream = FakeFfiTaskHandle(),
            )
        },
    )

    private fun aRustRoom(roomId: RoomId, roomType: String? = null) = FakeFfiRoom(
        roomId = roomId,
        latestEventLambda = { LatestEventValue.None },
        stateEventsLambda = { listOf(aRustRoomCreateEvent(roomType = roomType)) },
    )

    private fun anImagePackRoom() = aRustRoom(anImagePackRoomId, roomType = "com.beeper.image_pack")

    private fun DynamicRoomList.roomIds() = summaries.replayCache.last().map { it.roomId }
}
