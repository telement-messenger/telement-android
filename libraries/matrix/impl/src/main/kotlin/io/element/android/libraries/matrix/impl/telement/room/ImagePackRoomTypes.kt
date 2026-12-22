/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.room

import dev.hloth.telement.libraries.wire.ImagePackRoomType
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.core.RoomId
import org.matrix.rustcomponents.sdk.Room
import timber.log.Timber
import uniffi.ruma_events.StateEventType
import java.util.concurrent.ConcurrentHashMap

/**
 * Which rooms of a session hold image packs (TL-LST-023). The SDK gives no room type for the rooms it knows, so it comes
 * from their create event in the SDK's store. A room's type never changes, so each room is read once.
 */
class ImagePackRoomTypes {
    private val checkedRooms = ConcurrentHashMap<RoomId, Boolean>()

    /** Whether the room is known to hold image packs. False until [check] has read it. */
    fun isImagePackRoom(roomId: RoomId): Boolean = checkedRooms[roomId] == true

    /** Whether the room holds image packs. A room whose create event can't be read is an ordinary room for now. */
    suspend fun check(room: Room): Boolean {
        val roomId = RoomId(room.id())
        checkedRooms[roomId]?.let { return it }
        val createEvent = runCatchingExceptions { room.stateEvents(StateEventType.RoomCreate) }
            .onFailure { Timber.w(it, "Failed to read the create event of $roomId") }
            .getOrNull()
            ?.firstOrNull { it.stateKey.isEmpty() }
            ?: return false
        return ImagePackRoomType.isImagePackRoom(createEvent.contentJson).also { checkedRooms[roomId] = it }
    }
}
