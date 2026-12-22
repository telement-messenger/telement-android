/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import kotlinx.serialization.json.JsonObject

/**
 * The type of rooms that hold image packs (MSC4476). They aren't chats, so Telement hides them (TL-LST-023).
 */
object ImagePackRoomType {
    fun isImagePack(type: String?): Boolean {
        return type == WireKeys.IMAGE_PACK_ROOM_TYPE_UNSTABLE || type == WireKeys.IMAGE_PACK_ROOM_TYPE_STABLE
    }

    /** Whether the `content` of a room's `m.room.create` event gives it that type. */
    fun isImagePackRoom(createContentJson: String): Boolean {
        val content = EventJson.parse(createContentJson) as? JsonObject
        return isImagePack(content?.get("type").stringOrNull())
    }
}
