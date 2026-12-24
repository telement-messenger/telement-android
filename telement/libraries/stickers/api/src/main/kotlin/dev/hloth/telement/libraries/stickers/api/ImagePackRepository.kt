/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.stickers.api

import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.flow.Flow

/** The sticker packs the user can send from (TL-STK-003). All of it changes as the rooms and the account do. */
interface ImagePackRepository {
    /**
     * The packs with stickers to offer in a room, each once: those that are on for every room, the room's own, those of its canonical space
     * and that one's, three levels up, and the legacy personal pack. A pack the user has a copy of is offered only as the copy.
     */
    fun stickerPacks(roomId: RoomId): Flow<List<ImagePack>>

    /** The packs the user turned on for every room, in their order. A deleted one is left out while the user is in its room. */
    val enabledPacks: Flow<List<EnabledPack>>

    /** The packs in the user's own pack rooms, the oldest room first, whether they are on for every room or not. */
    val ownPacks: Flow<List<ImagePack>>
}
