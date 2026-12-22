/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import kotlinx.serialization.json.JsonObject

/**
 * What Telement reads from an `m.sticker`'s content beyond what Element does (TL-DAT-007).
 */
object StickerContentReader {
    private val packReferenceFields = listOf(WireKeys.IMAGE_SOURCE_PACKS, WireKeys.IMAGE_SOURCE_PACKS_UNSTABLE)
    private val packLinkPattern = Regex("^https?://[^/?#\\s]", RegexOption.IGNORE_CASE)
    private val stickerMajorTypes = setOf("image", "video")

    /**
     * The pack the sticker names as its source (MSC4459), keyed by the sticker's `url`: the stable
     * `m.image_source_packs` first, then the unstable `com.beeper.msc4459.image_source_packs`. A reference needs a
     * string `room_id` and `state_key`.
     */
    fun readPackReference(content: JsonObject): StickerPackReference? {
        val url = content["url"].stringOrNull()?.takeIf { it.isNotEmpty() } ?: return null
        return packReferenceFields.firstNotNullOfOrNull { field ->
            ((content[field] as? JsonObject)?.get(url) as? JsonObject)?.toPackReference()
        }
    }

    /**
     * The link to a bridged sticker's pack elsewhere, such as Telegram's: mautrix's
     * `info["fi.mau.bridged_sticker"].pack_url`, when it is an `http` or `https` URL with a host. As in a browser,
     * characters a strict URL parser refuses, such as spaces, don't make the link invalid.
     */
    fun readPackLink(content: JsonObject): String? {
        val bridged = (content["info"] as? JsonObject)?.get(WireKeys.BRIDGED_STICKER) as? JsonObject
        val link = bridged?.get("pack_url").stringOrNull() ?: return null
        return link.takeIf { packLinkPattern.containsMatchIn(it.trim()) }
    }

    /**
     * Whether a sticker shows as one: its mimetype, if any, is an image's or a video's, and its thumbnail's, if any, is
     * an image's. Element accepts only images; Telement plays video stickers. Other stickers show as files.
     */
    fun isShownAsSticker(mimetype: String?, thumbnailMimetype: String?): Boolean {
        return (thumbnailMimetype.isNullOrEmpty() || thumbnailMimetype.majorType() == "image") &&
            (mimetype.isNullOrEmpty() || mimetype.majorType() in stickerMajorTypes)
    }

    private fun String.majorType() = substringBefore('/')

    private fun JsonObject.toPackReference(): StickerPackReference? {
        val roomId = get("room_id").stringOrNull() ?: return null
        val stateKey = get("state_key").stringOrNull() ?: return null
        return StickerPackReference(
            roomId = roomId,
            stateKey = stateKey,
            shortcode = get("shortcode").stringOrNull(),
            via = get("via").stringList(),
            snapshotUrl = get(WireKeys.PACK_SNAPSHOT).stringOrNull()?.takeIf { it.startsWith("mxc://") },
        )
    }
}

/**
 * The pack a sticker names as its source (MSC4459).
 * @property roomId the pack's room, as the sticker names it.
 * @property stateKey the pack's state key in that room.
 * @property shortcode the sticker's shortcode in the pack.
 * @property via the servers to join the pack's room through.
 * @property snapshotUrl the `mxc://` URL of the pack's snapshot (TL-DAT-004), which shows the pack without joining its
 * room.
 */
data class StickerPackReference(
    val roomId: String,
    val stateKey: String,
    val shortcode: String?,
    val via: List<String>,
    val snapshotUrl: String?,
)
