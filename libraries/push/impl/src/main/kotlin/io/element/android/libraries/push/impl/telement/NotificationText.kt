/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import dev.hloth.telement.libraries.eventnames.EventShortName
import dev.hloth.telement.libraries.wire.EventJson
import dev.zacsweers.metro.Inject

/** What a notification says of an event, where Telement's text differs from Element's (TL-NTF-001). */
@Inject
class NotificationText(
    private val eventShortName: EventShortName,
) {
    /** A sticker's first emoji and "Sticker", or "Sticker" alone. */
    fun ofSticker(rawEvent: String?): String = shortName(rawEvent) ?: eventShortName.sticker(firstEmoji = null)

    /** The name of a round video message or a verification request, or null for a message that keeps its body. */
    fun shortName(rawEvent: String?): String? {
        return rawEvent?.let(EventJson::ownContent)?.let { eventShortName.of(type = it.type, content = it.content) }
    }
}
