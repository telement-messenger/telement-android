/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.homeserver

import dev.hloth.telement.libraries.wire.parseJsonObject
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId

/** The account data on the homeserver. The Rust SDK's bindings give only its own copy, which is as old as the last sync, and nothing of a room's. */
internal class HomeserverAccountData(
    private val api: HomeserverApi,
    userId: UserId,
) {
    private val user = listOf("_matrix", "client", "v3", "user", userId.value)

    /** The JSON of the user's global account data of the [eventType]. Null when there is none. */
    suspend fun get(eventType: String): String? = api.get(user + accountData(eventType))?.also(::checkIsJsonObject)

    /** The JSON of the user's account data of the [eventType] in the room. Null when there is none. */
    suspend fun getOfRoom(roomId: RoomId, eventType: String): String? {
        return api.get(user + room(roomId) + accountData(eventType))?.also(::checkIsJsonObject)
    }

    /** Sets the user's account data of the [eventType] in the room to the JSON object [content]. */
    suspend fun setOfRoom(roomId: RoomId, eventType: String, content: String) {
        checkIsJsonObject(api.put(user + room(roomId) + accountData(eventType), content))
    }

    /** A proxy can answer with a page of its own and the status of a success. Then nothing is known, and nothing was written. */
    private fun checkIsJsonObject(answer: String) {
        checkNotNull(parseJsonObject(answer)) { "The homeserver's answer isn't a JSON object" }
    }

    private fun room(roomId: RoomId) = listOf("rooms", roomId.value)

    private fun accountData(eventType: String) = listOf("account_data", eventType)
}
