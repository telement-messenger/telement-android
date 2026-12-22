/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import kotlinx.serialization.json.JsonObject

/**
 * Whether an image moves, by MSC4230's flags (TL-DAT-008): Element reads only the unstable one, and mautrix, gomuks and
 * ruma only the stable one (spec v1.18).
 */
object AnimatedFlags {
    private val maybeAnimatedMimetypes = setOf("image/gif", "image/webp", "image/png", "image/apng", "image/avif")

    /** What an image's info says: the stable flag, else the unstable one; null when neither is a boolean. */
    fun readAnimatedFlag(info: JsonObject): Boolean? {
        return info[WireKeys.IS_ANIMATED].booleanValueOrNull() ?: info[WireKeys.IS_ANIMATED_UNSTABLE].booleanValueOrNull()
    }

    /**
     * Whether a sticker may move: a video sticker always does; any other as its [animatedFlag] says (see
     * [readAnimatedFlag]), else by its mimetype.
     */
    fun isAnimatedSticker(mimetype: String?, animatedFlag: Boolean?): Boolean {
        if (isVideoSticker(mimetype)) return true
        return animatedFlag ?: mayBeAnimated(mimetype)
    }

    /** Whether a sticker's file is a video, such as the WebM of a Telegram video sticker. */
    fun isVideoSticker(mimetype: String?): Boolean = mimetype?.startsWith("video/") == true

    /** Whether an image of this mimetype may move when its flags don't say. */
    fun mayBeAnimated(mimetype: String?): Boolean = mimetype in maybeAnimatedMimetypes
}
