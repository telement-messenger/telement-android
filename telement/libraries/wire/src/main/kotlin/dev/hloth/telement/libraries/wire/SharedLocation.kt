/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * A shared location's MSC3488 parts under the unstable names Element writes or the stable ones (TL-ROM-022), read as
 * Element reads them: the unstable part when it is there, else the stable one.
 */
object SharedLocation {
    /** The asset type of the sender's own position, and of a location that names none. */
    const val ASSET_SELF = "m.self"

    /** The asset type of a pin the sender dropped. */
    const val ASSET_PIN = "m.pin"

    /** The type of the asset a static location shows, [ASSET_SELF] when it names none. */
    fun readAssetType(content: JsonObject): String {
        val type = (content.either(WireKeys.LOCATION_ASSET_UNSTABLE, WireKeys.LOCATION_ASSET) as? JsonObject)?.get("type")
        return if (type == null || type == JsonNull) ASSET_SELF else type.stringOrNull() ?: type.toString()
    }

    /** The location part of a static location, if it has one. */
    fun readLocation(content: JsonObject): LocationPart? {
        val location = content.either(WireKeys.LOCATION_UNSTABLE, WireKeys.LOCATION) as? JsonObject ?: return null
        return LocationPart(
            uri = location["uri"].stringOrNull(),
            description = location["description"].stringOrNull(),
        )
    }

    /** The time of a location that is sent now, which the Rust SDK leaves out. */
    fun timestampJson(epochMillis: Long): String = buildJsonObject { put(WireKeys.LOCATION_TIMESTAMP_UNSTABLE, epochMillis) }.toString()

    private fun JsonObject.either(unstable: String, stable: String): JsonElement? {
        return get(unstable).takeIf { it.isTruthy() } ?: get(stable)
    }
}

/**
 * MSC3488's location part.
 * @property uri the `geo:` URI, which Element prefers to the message's `geo_uri`.
 * @property description the location's label.
 */
data class LocationPart(
    val uri: String?,
    val description: String?,
)
