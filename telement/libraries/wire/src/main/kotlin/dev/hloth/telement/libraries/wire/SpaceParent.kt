/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import kotlinx.serialization.json.JsonArray

/** A room's `m.space.parent` event, which names a space the room is in. */
object SpaceParent {
    /** Whether the space is the room's canonical one. Without servers to join it through the event doesn't count. */
    fun isCanonical(contentJson: String): Boolean {
        val content = parseJsonObject(contentJson) ?: return false
        return content["canonical"].isTrue() && (content["via"] as? JsonArray).orEmpty().isNotEmpty()
    }
}
