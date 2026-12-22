/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.roomdirectory

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.roomdirectory.RoomDirectoryList
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustRoomDescription
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiRoomDirectorySearch
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_ID_3
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.matrix.rustcomponents.sdk.RoomDirectorySearch
import org.matrix.rustcomponents.sdk.RoomDirectorySearchEntryUpdate

@OptIn(ExperimentalCoroutinesApi::class)
class RustBaseRoomDirectoryListTest {
    @Test
    fun `check that the state emits the expected values`() = runTest {
        val roomDirectorySearch = FakeFfiRoomDirectorySearch()
        val mapper = RoomDescriptionMapper()
        val sut = createRustRoomDirectoryList(
            roomDirectorySearch = roomDirectorySearch,
        )
        // Let the mxCallback be ready
        runCurrent()
        sut.state.test {
            sut.filter(filter = "", batchSize = 20, viaServerName = null)
            roomDirectorySearch.emitResult(
                listOf(
                    RoomDirectorySearchEntryUpdate.Append(listOf(aRustRoomDescription()))
                )
            )
            val initialItem = awaitItem()
            assertThat(initialItem).isEqualTo(
                RoomDirectoryList.SearchResult(
                    hasMoreToLoad = true,
                    items = listOf(mapper.map(aRustRoomDescription()))
                )
            )
            assertThat(initialItem.hasMoreToLoad).isTrue()
            roomDirectorySearch.isAtLastPage = true
            sut.loadMore()
            roomDirectorySearch.emitResult(
                listOf(
                    RoomDirectorySearchEntryUpdate.Append(listOf(aRustRoomDescription(A_ROOM_ID_2.value)))
                )
            )
            val nextItem = awaitItem()
            assertThat(nextItem).isEqualTo(
                RoomDirectoryList.SearchResult(
                    hasMoreToLoad = false,
                    items = listOf(
                        mapper.map(aRustRoomDescription()),
                    )
                )
            )
            val finalItem = awaitItem()
            assertThat(finalItem).isEqualTo(
                RoomDirectoryList.SearchResult(
                    hasMoreToLoad = false,
                    items = listOf(
                        mapper.map(aRustRoomDescription()),
                        mapper.map(aRustRoomDescription(A_ROOM_ID_2.value)),
                    )
                )
            )
        }
    }

    // Telement: image pack rooms aren't chats (TL-LST-023)
    @Test
    fun `a known image pack room is left out, and a later removal still hits the right room`() = runTest {
        val roomDirectorySearch = FakeFfiRoomDirectorySearch()
        val sut = createRustRoomDirectoryList(
            roomDirectorySearch = roomDirectorySearch,
            isImagePackRoom = { it == A_ROOM_ID },
        )
        // Let the mxCallback be ready
        runCurrent()
        sut.state.test {
            roomDirectorySearch.emitResult(
                listOf(
                    RoomDirectorySearchEntryUpdate.Append(
                        listOf(A_ROOM_ID, A_ROOM_ID_2, A_ROOM_ID_3).map { aRustRoomDescription(it.value) }
                    )
                )
            )
            assertThat(awaitItem().items.map { it.roomId }).containsExactly(A_ROOM_ID_2, A_ROOM_ID_3).inOrder()
            roomDirectorySearch.emitResult(listOf(RoomDirectorySearchEntryUpdate.Remove(1u)))
            assertThat(awaitItem().items.map { it.roomId }).containsExactly(A_ROOM_ID_3)
        }
    }

    private fun TestScope.createRustRoomDirectoryList(
        roomDirectorySearch: RoomDirectorySearch = FakeFfiRoomDirectorySearch(),
        isImagePackRoom: (RoomId) -> Boolean = { false },
    ) = RustRoomDirectoryList(
        inner = roomDirectorySearch,
        coroutineScope = backgroundScope,
        coroutineContext = StandardTestDispatcher(testScheduler),
        isImagePackRoom = isImagePackRoom,
    )
}
