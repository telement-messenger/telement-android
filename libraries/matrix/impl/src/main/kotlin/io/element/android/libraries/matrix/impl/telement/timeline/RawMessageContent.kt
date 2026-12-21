/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.timeline

import dev.hloth.telement.libraries.wire.EventJson
import dev.hloth.telement.libraries.wire.VideoNote
import io.element.android.libraries.matrix.api.timeline.item.event.EventContent
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.MessageType
import io.element.android.libraries.matrix.api.timeline.item.event.VideoMessageType
import kotlinx.serialization.json.JsonObject

/**
 * Telement's one raw JSON hook per timeline item: it completes what the Rust SDK maps with what the SDK doesn't read,
 * from the item's latest JSON (its latest edit's, else its own). It asks for that JSON once, and only for the items
 * that need it, as each call crosses the FFI.
 */
internal object RawMessageContent {
    fun complete(content: EventContent, latestJson: () -> String?): EventContent {
        if (!content.needsRawJson()) return content
        val raw = latestJson()?.let(EventJson::latestContent) ?: return content
        if (content is MessageContent) return content.copy(type = content.type.complete(raw))
        return content
    }

    private fun EventContent.needsRawJson(): Boolean = this is MessageContent && type.needsRawJson()

    private fun MessageType.needsRawJson(): Boolean {
        // The SDK reads only MSC4546's unstable flag
        return this is VideoMessageType && !isCircle
    }

    private fun MessageType.complete(raw: JsonObject): MessageType {
        if (this is VideoMessageType) return copy(isCircle = VideoNote.isVideoNote(raw))
        return this
    }
}
