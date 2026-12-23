/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.timeline

import dev.hloth.telement.libraries.wire.SharedLocation
import io.element.android.libraries.matrix.api.core.EventId
import org.matrix.rustcomponents.sdk.AssetType
import org.matrix.rustcomponents.sdk.LocationContent
import org.matrix.rustcomponents.sdk.Mentions
import org.matrix.rustcomponents.sdk.MessageType
import org.matrix.rustcomponents.sdk.Timeline
import org.matrix.rustcomponents.sdk.messageEventContentNew

/**
 * Sends the user's own position as the SDK's `sendLocation` does, but with the time and `m.mentions` (TL-ROM-022, TL-TML-034).
 * The SDK takes no extra fields for a reply, which goes without the time. A pin can't be sent this way: a location built from
 * its parts is always the sender's.
 */
internal suspend fun Timeline.sendOwnLocation(body: String, geoUri: String, epochMillis: Long, inReplyToEventId: EventId?) {
    val location = LocationContent(body = body, geoUri = geoUri, description = null, zoomLevel = null, asset = AssetType.SENDER)
    val content = messageEventContentNew(MessageType.Location(location)).withMentions(Mentions(emptyList(), false))
    if (inReplyToEventId == null) {
        sendWithExtraContent(content, SharedLocation.timestampJson(epochMillis))
    } else {
        sendReply(content, inReplyToEventId.value)
    }
}
