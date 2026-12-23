/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.notifications.factories

import android.content.Intent
import android.os.Bundle
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.push.impl.intent.IntentProvider

class FakeIntentProvider : IntentProvider {
    override fun getViewRoomIntent(
        sessionId: SessionId,
        roomId: RoomId?,
        threadId: ThreadId?,
        eventId: EventId?,
        extras: Bundle?,
    ) = Intent(Intent.ACTION_VIEW)
        // Telement: what a notification opens follows its messages (TL-NTF-002)
        .putExtra(EXTRA_ROOM_ID, roomId?.value)
        .putExtra(EXTRA_THREAD_ID, threadId?.value)
        .putExtra(EXTRA_EVENT_ID, eventId?.value)

    companion object {
        const val EXTRA_ROOM_ID = "roomId"
        const val EXTRA_THREAD_ID = "threadId"
        const val EXTRA_EVENT_ID = "eventId"
    }
}
