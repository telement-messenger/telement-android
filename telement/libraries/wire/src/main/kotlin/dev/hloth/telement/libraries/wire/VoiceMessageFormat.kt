/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What Element writes in every voice message (TL-DAT-010), in English whatever the app's language is. */
object VoiceMessageFormat {
    const val FILE_NAME = "Voice message.ogg"

    private const val TEXT = "Voice message"

    /** The fields the Rust SDK doesn't write. MSC1767's file isn't among them, as its URL is known only once it is uploaded. */
    val extraContentJson: String = buildJsonObject { put(WireKeys.EXTENSIBLE_TEXT_UNSTABLE, TEXT) }.toString()
}
