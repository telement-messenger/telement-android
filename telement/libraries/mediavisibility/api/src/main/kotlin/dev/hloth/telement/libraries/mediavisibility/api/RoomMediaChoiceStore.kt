/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.mediavisibility.api

import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.media.MediaPreviewValue
import kotlinx.coroutines.flow.Flow

/**
 * Each room's own choice of which media show. It is in the room's account data on the homeserver (TL-MED-009), and the Rust SDK's bindings
 * don't sync it, so this device keeps what it last heard.
 */
interface RoomMediaChoiceStore {
    /**
     * What is known of the room's choice, and its changes. The homeserver is asked when this is first observed, whenever the app returns to the
     * foreground or the network changes, and again and again as long as the choice is unknown.
     */
    fun observe(roomId: RoomId): Flow<RoomMediaChoice>

    /** What is known of the room's choice, without asking the homeserver. */
    suspend fun lastKnown(roomId: RoomId): RoomMediaChoice

    /** Asks the homeserver. When it doesn't answer, what is known stays. */
    suspend fun refresh(roomId: RoomId): Result<Unit>

    /**
     * Writes the room's own choice, or with null makes it follow the account's again. It counts here at once, and goes on when who asked for it
     * is gone. When it can't be written, what was known before counts again.
     */
    suspend fun set(roomId: RoomId, value: MediaPreviewValue?): Result<Unit>

    /** Gives the one store of each session, also to what lives as long as the app, such as notifications. */
    interface Factory {
        fun get(client: MatrixClient): RoomMediaChoiceStore
    }
}
