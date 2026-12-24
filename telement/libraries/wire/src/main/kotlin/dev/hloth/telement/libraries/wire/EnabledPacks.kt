/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import kotlinx.serialization.json.JsonObject

/** The packs the user turned on for every room, which the account data has under two names (TL-DAT-002). */
object EnabledPacks {
    /**
     * The packs of both lists, as Cinny writes only the [unstable] one, [WireKeys.IMAGE_PACK_ROOMS_UNSTABLE]. For a pack in both, what the
     * [stable] one says goes first, [WireKeys.IMAGE_PACK_ROOMS]. A room without packs turns on none: that it once meant all of its packs was
     * dropped from the spec.
     */
    fun read(stable: JsonObject?, unstable: JsonObject?): List<EnabledPackEntry> {
        val stableEntries = stable.packEntries()
        val unstableEntries = unstable.packEntries()
        return (stableEntries.keys + unstableEntries.keys).map { pack ->
            val entry = unstableEntries[pack].orEmpty() + stableEntries[pack].orEmpty()
            EnabledPackEntry(pack = pack, order = entry[WireKeys.PACK_ORDER].stringOrNull())
        }
    }

    private fun JsonObject?.packEntries(): Map<ImagePackReference, JsonObject> = buildMap {
        (this@packEntries?.get("rooms") as? JsonObject)?.forEach { (roomId, packs) ->
            (packs as? JsonObject)?.forEach { (stateKey, entry) ->
                put(ImagePackReference(roomId, stateKey), entry as? JsonObject ?: JsonObject(emptyMap()))
            }
        }
    }
}

/** A pack the user turned on for every room. */
data class EnabledPackEntry(
    val pack: ImagePackReference,
    /** Its position, to compare as text. Null when it has none. */
    val order: String?,
)
