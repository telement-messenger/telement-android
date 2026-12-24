/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import kotlinx.serialization.json.JsonObject

/** A sticker pack as its state event has it, or the legacy personal pack in the account data (TL-DAT-001). */
data class ImagePackContent(
    val displayName: String?,
    /** An `mxc://` URL. */
    val avatarUrl: String?,
    /** For a copy, the pack it was made from. */
    val copiedFrom: ImagePackReference?,
    /** Its images that are stickers, in their order. */
    val stickers: List<PackSticker>,
    /** All of it, with what Telement doesn't know, which a change has to keep. */
    val json: JsonObject,
) {
    companion object {
        private const val STICKER_USAGE = "sticker"

        /** Null for a deleted pack, which has no `images`: apps delete a pack with `{}`, and a redaction leaves that too. */
        fun read(content: JsonObject): ImagePackContent? {
            val images = content["images"] as? JsonObject ?: return null
            val pack = content["pack"] as? JsonObject
            return ImagePackContent(
                displayName = pack?.get("display_name").stringOrNull()?.takeIf { it.isNotEmpty() },
                avatarUrl = pack?.get("avatar_url").mxcUrlOrNull(),
                copiedFrom = (pack?.get(WireKeys.PACK_SOURCE) as? JsonObject)?.toPackReference(),
                stickers = readStickers(images, packUsage = pack?.get("usage").stringList()),
                json = content,
            )
        }

        /** Malformed shortcodes stay, as the spec asks apps to still show them. */
        private fun readStickers(images: JsonObject, packUsage: List<String>): List<PackSticker> {
            return images
                .mapNotNull { (shortcode, image) -> (image as? JsonObject)?.let { shortcode to it } }
                .filter { (_, image) -> image.isSticker(packUsage) }
                .sortedWith(compareBy({ (_, image) -> image.order() }, { (shortcode, _) -> shortcode }))
                .mapNotNull { (shortcode, image) -> PackSticker.read(shortcode, image) }
        }

        /** An image's own usage, which only MSC2545 has, goes over the pack's. Without any it is for every use. */
        private fun JsonObject.isSticker(packUsage: List<String>): Boolean {
            val usage = get("usage").stringList().ifEmpty { packUsage }
            return usage.isEmpty() || STICKER_USAGE in usage
        }

        private fun JsonObject.order(): Double = get(WireKeys.IMAGE_ORDER).numberOrNull()?.takeIf { it.isFinite() } ?: 0.0

        private fun JsonObject.toPackReference(): ImagePackReference? {
            return ImagePackReference(
                roomId = get("room_id").stringOrNull() ?: return null,
                stateKey = get("state_key").stringOrNull() ?: return null,
            )
        }
    }
}

/** A sticker of a pack. */
data class PackSticker(
    /** Its key in the pack. */
    val shortcode: String,
    /** The `mxc://` URL of its file. */
    val url: String,
    val body: String?,
    /** What its emoji are, see [StickerEmoji]. */
    val emoji: List<String>,
    /** All of its `info`, which goes along with a sticker that is sent. */
    val info: JsonObject,
) {
    /** The `mxc://` URL of the image for where a video can't be, as in a pack's icon. A video without a still has none. */
    val stillUrl: String?
        get() = if (AnimatedFlags.isVideoSticker(info["mimetype"].stringOrNull())) {
            // Some apps give the video itself as its thumbnail
            info["thumbnail_url"].mxcUrlOrNull()?.takeIf { it != url }
        } else {
            url
        }

    companion object {
        /** Null for an image from anywhere but the media repository, which the spec forbids to load. */
        internal fun read(shortcode: String, image: JsonObject): PackSticker? {
            return PackSticker(
                shortcode = shortcode,
                url = image["url"].mxcUrlOrNull() ?: return null,
                body = image["body"].stringOrNull()?.takeIf { it.isNotEmpty() },
                emoji = StickerEmoji.read(image),
                info = image["info"] as? JsonObject ?: JsonObject(emptyMap()),
            )
        }
    }
}

/** A pack by its room and its state key there. */
data class ImagePackReference(
    /** As it is written, which may not be a valid room ID. */
    val roomId: String,
    val stateKey: String,
)
