/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** An emoji in the user's history, and how often it was used. */
data class RecentEmoji(
    val emoji: String,
    val total: Long,
)

/** The user's emoji history in the account data, the most recent first (TL-DAT-017). */
object RecentEmojiContent {
    private const val FIELD = "recent_emoji"

    /** The largest number that every JSON reader keeps as it is. */
    private const val MAX_TOTAL = (1L shl 53) - 1

    /** The history in [WireKeys.RECENT_EMOJI]: `[{"emoji": "🔥", "total": 2}]`. Entries of any other form are skipped. */
    fun read(content: JsonObject): List<RecentEmoji> = content.entries { entry ->
        (entry as? JsonObject)?.let { recentEmoji(it["emoji"], it["total"]) }
    }

    /** The history in [WireKeys.RECENT_EMOJI_LEGACY]: `[["🔥", 2]]`. */
    fun readLegacy(content: JsonObject): List<RecentEmoji> = content.entries { entry ->
        (entry as? JsonArray)?.let { recentEmoji(it.getOrNull(0), it.getOrNull(1)) }
    }

    /** The [content] of [WireKeys.RECENT_EMOJI] with the [history] in place of its own, and everything else as it is. */
    fun write(content: JsonObject, history: List<RecentEmoji>): JsonObject {
        val entries = history.map { (emoji, total) ->
            JsonObject(mapOf("emoji" to JsonPrimitive(emoji), "total" to JsonPrimitive(total.coerceAtMost(MAX_TOTAL))))
        }
        return JsonObject(content + (FIELD to JsonArray(entries)))
    }

    private fun JsonObject.entries(read: (JsonElement) -> RecentEmoji?): List<RecentEmoji> = (this[FIELD] as? JsonArray)?.mapNotNull(read).orEmpty()

    private fun recentEmoji(emoji: JsonElement?, total: JsonElement?): RecentEmoji? {
        return RecentEmoji(
            emoji = emoji.stringOrNull()?.takeIf { it.isNotEmpty() } ?: return null,
            total = total.numberOrNull()?.takeIf { it in 0.0..MAX_TOTAL.toDouble() }?.toLong() ?: return null,
        )
    }
}
