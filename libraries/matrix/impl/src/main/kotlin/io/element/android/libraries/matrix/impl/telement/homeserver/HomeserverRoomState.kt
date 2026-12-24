/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.homeserver

import dev.hloth.telement.libraries.wire.RoomStateSync
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.telement.room.RawStateEvent

/**
 * Room state on the homeserver of types the Rust SDK never asks for.
 *
 * The request for one event gives only its content, without its time, and needs its state key. The one for all of a room's state gives
 * every member too. So this is a sliding sync request of its own, which every homeserver the app can be used with answers. It starts from
 * nothing each time and doesn't wait for news.
 */
internal class HomeserverRoomState(
    private val api: HomeserverApi,
) {
    /** The state events of the [eventType] by room. A room is missing when the homeserver gives nothing of it, as when the user isn't in it. */
    suspend fun get(eventType: String, roomIds: Set<RoomId>): Map<RoomId, List<RawStateEvent>> {
        val answer = api.post(
            path = listOf("_matrix", "client", "unstable", "org.matrix.simplified_msc3575", "sync"),
            query = mapOf("timeout" to "0"),
            body = RoomStateSync.request(eventType, roomIds.map { it.value }),
        )
        val rooms = checkNotNull(RoomStateSync.read(answer, eventType)) { "The homeserver's answer isn't a sync" }
        return roomIds
            .filter { it.value in rooms }
            .associateWith { roomId ->
                rooms.getValue(roomId.value).map { RawStateEvent(stateKey = it.stateKey, contentJson = it.contentJson, timestamp = it.timestamp) }
            }
    }
}
