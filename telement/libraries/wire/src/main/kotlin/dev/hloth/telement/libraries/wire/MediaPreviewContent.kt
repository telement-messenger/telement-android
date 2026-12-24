/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Which media and invite avatars show, as MSC4278's account data has it for the account or a room (TL-MED-009). */
object MediaPreviewContent {
    private const val MEDIA_PREVIEWS = "media_previews"
    private const val INVITE_AVATARS = "invite_avatars"
    private const val ON = "on"
    private const val OFF = "off"

    /**
     * The content that counts, of the stable type's JSON and the unstable one's: the stable one as a whole when there is any, else the
     * unstable one. An empty one counts as absent, as homeservers with MSC3391 delete account data that is set to `{}`.
     */
    fun of(stable: String?, unstable: String?): JsonObject? = contentOf(stable) ?: contentOf(unstable)

    /** The content of one type's JSON. Null when there is none or an empty one. */
    fun contentOf(json: String?): JsonObject? = json?.let { parseJsonObject(it) }?.takeIf { it.isNotEmpty() }

    /** What `media_previews` says, any string. */
    fun mediaPreviews(content: JsonObject): String? = content[MEDIA_PREVIEWS].stringOrNull()

    /** Whether the avatars of invites are hidden: only `off` does. */
    fun hidesInviteAvatars(content: JsonObject): Boolean = content[INVITE_AVATARS].stringOrNull() == OFF

    /** The content with another choice of media, and everything else as it is. */
    fun withMediaPreviews(content: JsonObject, value: String): JsonObject = JsonObject(content + (MEDIA_PREVIEWS to JsonPrimitive(value)))

    /** The content with the avatars of invites hidden or not, and everything else as it is. */
    fun withInviteAvatarsHidden(content: JsonObject, isHidden: Boolean): JsonObject {
        return JsonObject(content + (INVITE_AVATARS to JsonPrimitive(if (isHidden) OFF else ON)))
    }
}
