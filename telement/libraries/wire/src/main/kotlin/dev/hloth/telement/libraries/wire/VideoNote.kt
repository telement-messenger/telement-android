/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import kotlinx.serialization.json.JsonObject

object VideoNote {
    /**
     * Whether a message's content is a round video message (TL-DAT-009): an `m.video` whose MSC4546 flag, unstable or
     * stable, is exactly `true`. mautrix-telegram's `fi.mau.telegram.round_message` is ignored on purpose.
     */
    fun isVideoNote(content: JsonObject): Boolean {
        return content["msgtype"].stringOrNull() == "m.video" &&
            (content[WireKeys.VIDEO_NOTE_UNSTABLE].isTrue() || content[WireKeys.VIDEO_NOTE_STABLE].isTrue())
    }
}
