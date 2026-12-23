/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.eventnames

import dev.hloth.telement.libraries.uistrings.TelementStrings
import dev.hloth.telement.libraries.wire.MessageContentReader
import dev.hloth.telement.libraries.wire.StickerEmoji
import dev.hloth.telement.libraries.wire.VideoNote
import dev.zacsweers.metro.Inject
import io.element.android.services.toolbox.api.strings.StringProvider
import kotlinx.serialization.json.JsonObject

/**
 * Telegram's short names for events whose body is a fallback for other apps (TL-LST-006). The chat list and notifications
 * (TL-NTF-001) both use them, so that they name these events alike.
 */
@Inject
class EventShortName(
    private val stringProvider: StringProvider,
) {
    /** The name of an event by its JSON, or null for an event that keeps its body. */
    fun of(type: String, content: JsonObject): String? = when {
        type == "m.sticker" -> sticker(StickerEmoji.read(content).firstOrNull())
        VideoNote.isVideoNote(content) -> videoMessage()
        MessageContentReader.messageType(content) == "m.key.verification.request" -> verificationRequest()
        else -> null
    }

    /** "😺 Sticker" from the sticker's first emoji, or "Sticker" without one, never its body. */
    fun sticker(firstEmoji: String?): String {
        val sticker = stringProvider.getString(TelementStrings.telement_stickers_sticker)
        return if (firstEmoji == null) sticker else "$firstEmoji $sticker"
    }

    fun videoMessage(): String = stringProvider.getString(TelementStrings.telement_video_note_preview)

    fun verificationRequest(): String = stringProvider.getString(TelementStrings.telement_room_list_verification_request_preview)
}
