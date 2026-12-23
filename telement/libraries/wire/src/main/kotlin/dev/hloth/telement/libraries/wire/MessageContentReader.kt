/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import kotlinx.serialization.json.JsonObject

/** What a message's content says, as it arrived, for what the Rust SDK leaves out or changes. */
object MessageContentReader {
    /** The message's `msgtype`, if it is a string. */
    fun messageType(content: JsonObject): String? = content["msgtype"].stringOrNull()

    /** The first message of the thread the event is in, if it is in one. */
    fun threadRoot(content: JsonObject): String? {
        val relation = content["m.relates_to"] as? JsonObject ?: return null
        return if (relation["rel_type"].stringOrNull() == "m.thread") relation["event_id"].stringOrNull() else null
    }
}
