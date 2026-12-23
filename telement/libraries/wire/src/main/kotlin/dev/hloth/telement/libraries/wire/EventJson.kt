/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

object EventJson {
    /**
     * The content an event's JSON shows: an edit's `m.new_content`, as a message shows its latest edit, else the event's
     * own content. Null when the JSON isn't an event.
     */
    fun latestContent(eventJson: String): JsonObject? {
        val event = parse(eventJson) as? JsonObject ?: return null
        val content = event["content"] as? JsonObject ?: return null
        val relation = content["m.relates_to"] as? JsonObject
        val newContent = content["m.new_content"] as? JsonObject
        return if (relation?.get("rel_type").stringOrNull() == "m.replace" && newContent != null) newContent else content
    }

    /**
     * An event's type and own content, for a notification, which shows the event as it arrived (TL-DAT-009): an edit's is
     * its fallback, not its `m.new_content`. Null when the JSON isn't an event.
     */
    fun ownContent(eventJson: String): TypedContent? {
        val event = parse(eventJson) as? JsonObject ?: return null
        return TypedContent(
            type = event["type"].stringOrNull() ?: return null,
            content = event["content"] as? JsonObject ?: return null,
        )
    }

    /**
     * Whether an event is a thread message that names the one before it only for clients without threads, so that it quotes
     * nothing (TL-TML-034). It takes the message's own JSON: an edit's relation is to the message it edits.
     */
    fun isThreadFallback(eventJson: String): Boolean {
        val content = (parse(eventJson) as? JsonObject)?.get("content") as? JsonObject
        val relation = content?.get("m.relates_to") as? JsonObject ?: return false
        return relation["rel_type"].stringOrNull() == "m.thread" && relation["is_falling_back"].isTrue()
    }

    internal fun parse(json: String): JsonElement? {
        return try {
            Json.parseToJsonElement(json)
        } catch (ignored: SerializationException) {
            null
        }
    }
}

/** An event's type and content. */
data class TypedContent(
    val type: String,
    val content: JsonObject,
)
