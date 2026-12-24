/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.mediavisibility.test

import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaChoice
import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaChoiceStore
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Choices without a homeserver or a disk. */
class FakeRoomMediaChoiceStore(
    private val defaultChoice: RoomMediaChoice = RoomMediaChoice.SameAsAccount,
    /** Asks the homeserver, which may change a choice through [givenChoice]. */
    private val onRefresh: suspend FakeRoomMediaChoiceStore.(RoomId) -> Result<Unit> = { Result.success(Unit) },
) : RoomMediaChoiceStore, RoomMediaChoiceStore.Factory {
    private val choices = MutableStateFlow(emptyMap<RoomId, RoomMediaChoice>())

    /** The rooms the homeserver was asked for. */
    val refreshedRooms = mutableListOf<RoomId>()

    fun givenChoice(roomId: RoomId, choice: RoomMediaChoice) {
        choices.value += roomId to choice
    }

    override fun observe(roomId: RoomId): Flow<RoomMediaChoice> = choices.map { it[roomId] ?: defaultChoice }.distinctUntilChanged()

    override suspend fun lastKnown(roomId: RoomId): RoomMediaChoice = choices.value[roomId] ?: defaultChoice

    override suspend fun refresh(roomId: RoomId): Result<Unit> {
        refreshedRooms += roomId
        return onRefresh(roomId)
    }

    override fun get(client: MatrixClient): RoomMediaChoiceStore = this
}
