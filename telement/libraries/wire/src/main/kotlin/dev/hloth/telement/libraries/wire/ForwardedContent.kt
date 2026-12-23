/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import kotlinx.serialization.json.JsonObject

/** The fields of a message that go with it to another chat (TL-ROM-014), to complete what the Rust SDK reads and writes itself. */
object ForwardedContent {
    private val contextFields = setOf("m.relates_to", "m.mentions", "m.new_content")

    // Under these, other apps show the message as somebody else's, and a bridge takes it for its own and doesn't deliver it
    private val senderFields = setOf(WireKeys.PER_MESSAGE_PROFILE, WireKeys.PER_MESSAGE_PROFILE_UNSTABLE, WireKeys.DOUBLE_PUPPET_SOURCE)
    private val captionFields = setOf(
        "format",
        "formatted_body",
        "org.matrix.msc1767.text",
        "org.matrix.msc1767.html",
        "org.matrix.msc1767.message",
        "com.beeper.linkpreviews",
    )

    /** All fields but those about the chat the message comes from and about its sender. */
    fun fields(content: JsonObject): JsonObject = JsonObject(content - contextFields - senderFields)

    /** The same without those of its caption, for a picture or file whose caption was changed since. */
    fun fieldsBesideCaption(content: JsonObject): JsonObject = JsonObject(fields(content) - captionFields)
}
