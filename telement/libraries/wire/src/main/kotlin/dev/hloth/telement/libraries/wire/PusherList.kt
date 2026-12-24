/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** The homeserver's answer to `GET /pushers` (TL-NTF-016). */
class PusherList private constructor(
    private val pushers: JsonArray,
) {
    /** Whether the pusher is in it. One that another session has turned off is, too (MSC3881). */
    fun has(pushKey: String, appId: String): Boolean = pushers.any {
        it is JsonObject && it["pushkey"].stringOrNull() == pushKey && it["app_id"].stringOrNull() == appId
    }

    companion object {
        /** Null when the answer isn't such a list. */
        fun parse(json: String): PusherList? = (parseJsonObject(json)?.get("pushers") as? JsonArray)?.let(::PusherList)
    }
}
