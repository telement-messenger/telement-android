/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.stickers.api

import dev.hloth.telement.libraries.wire.ImagePackContent
import io.element.android.libraries.matrix.api.core.RoomId

/** A sticker pack. */
data class ImagePack(
    /** Null for the legacy personal pack, which is in no room. */
    val id: ImagePackId?,
    val source: ImagePackSource,
    /** Whether it is in one of the user's own pack rooms, where they can change it. */
    val isOwn: Boolean,
    /** Its own, or its room's. Null only for a legacy pack without one. */
    val name: String?,
    /** The `mxc://` URL of its own icon, of its room's avatar, or of its first sticker. */
    val iconUrl: String?,
    val content: ImagePackContent,
)

/** A pack by its room and its state key there. */
data class ImagePackId(
    val roomId: RoomId,
    val stateKey: String,
)

/** Where a pack comes from, in the order in which the sources are offered. */
enum class ImagePackSource {
    /** On for every room. */
    Enabled,

    /** In the state of the room. */
    Room,

    /** In the state of a space the room is in. */
    Space,

    /** The personal pack in the account data, from before the spec. */
    Legacy,
}

/** A pack the user turned on for every room. */
data class EnabledPack(
    val id: ImagePackId,
    /** Null while the user isn't in the pack's room, so that it can't be read. */
    val pack: ImagePack?,
)
