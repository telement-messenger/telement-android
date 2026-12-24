/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** A sliding sync request (MSC4186) for state that the Rust SDK doesn't sync, and its answer. */
object RoomStateSync {
    /** A connection of its own, so that the homeserver keeps it apart from the Rust SDK's. */
    private const val CONNECTION_ID = "dev.hloth.telement.packs"

    /** The body that asks for the rooms' state events of a type, whatever their state key, and for nothing else. */
    fun request(eventType: String, roomIds: Collection<String>): String = buildJsonObject {
        put("conn_id", CONNECTION_ID)
        putJsonObject("room_subscriptions") {
            for (roomId in roomIds) {
                putJsonObject(roomId) {
                    putJsonArray("required_state") {
                        addJsonArray {
                            add(eventType)
                            add("*")
                        }
                    }
                    put("timeline_limit", 0)
                }
            }
        }
    }.toString()

    /** The state events of the type by room. A room the user isn't in is missing. Null when the JSON isn't an answer to it. */
    fun read(responseJson: String, eventType: String): Map<String, List<SyncedStateEvent>>? {
        val response = parseJsonObject(responseJson)?.takeIf { "pos" in it } ?: return null
        val rooms = response["rooms"] as? JsonObject
        return rooms.orEmpty().mapValues { (_, room) ->
            ((room as? JsonObject)?.get("required_state") as? JsonArray).orEmpty()
                .mapNotNull { it as? JsonObject }
                .filter { it["type"].stringOrNull() == eventType }
                .mapNotNull { it.toStateEvent() }
        }
    }

    private fun JsonObject.toStateEvent(): SyncedStateEvent? {
        return SyncedStateEvent(
            stateKey = get("state_key").stringOrNull() ?: return null,
            contentJson = (get("content") as? JsonObject ?: return null).toString(),
            timestamp = (get("origin_server_ts") as? JsonPrimitive)?.longOrNull,
        )
    }
}

/** A state event as sliding sync gives it. */
data class SyncedStateEvent(
    val stateKey: String,
    val contentJson: String,
    val timestamp: Long?,
)
