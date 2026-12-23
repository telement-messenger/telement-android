/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.push

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.push.impl.notifications.model.ResolvedPushEvent
import io.element.android.libraries.push.impl.telement.ShownMessages
import io.element.android.libraries.push.impl.telement.eventId

interface OnRedactedEventReceived {
    suspend fun onRedactedEventsReceived(redactions: List<ResolvedPushEvent.Redaction>)
}

@ContributesBinding(AppScope::class)
class DefaultOnRedactedEventReceived(
    private val shownMessages: ShownMessages, // Telement: a deleted message leaves its notification (TL-NTF-001)
) : OnRedactedEventReceived {
    override suspend fun onRedactedEventsReceived(redactions: List<ResolvedPushEvent.Redaction>) {
        val redactionsBySessionIdAndRoom = redactions.groupBy { redaction ->
            redaction.sessionId to redaction.roomId
        }
        for ((keys, roomRedactions) in redactionsBySessionIdAndRoom) {
            val (sessionId, roomId) = keys
            val redactedEventIds = roomRedactions.map { it.redactedEventId }.toSet()
            shownMessages.remove(sessionId, roomId) { it.eventId in redactedEventIds }
            shownMessages.removeGeneral(sessionId, redactedEventIds)
        }
    }
}
