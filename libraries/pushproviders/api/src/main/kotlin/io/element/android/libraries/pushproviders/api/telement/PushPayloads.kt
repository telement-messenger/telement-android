/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.api.telement

import dev.hloth.telement.libraries.pushcrypto.PushPayload
import io.element.android.libraries.core.data.tryOrNull
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.pushproviders.api.PushData

/** What the push says. Null when it is incomplete, with one ID alone or without any and a number, or when an ID isn't one. */
fun PushPayload.toReceivedPush(): ReceivedPush? {
    val room = roomId?.let { tryOrNull { RoomId(it) } }
    val event = eventId?.let { tryOrNull { EventId(it) } }
    return when {
        room != null && event != null -> ReceivedPush.Event(PushData(eventId = event, roomId = room, unread = unread, clientSecret = clientSecret))
        roomId == null && eventId == null -> unread?.let { ReceivedPush.Counts(clientSecret = clientSecret, unread = it) }
        else -> null
    }
}
