/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.poll.impl.actions

import dev.zacsweers.metro.ContributesBinding
import io.element.android.features.poll.api.actions.EndPollAction
import io.element.android.features.poll.impl.telement.actions.pollEndText
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.sync.SyncService
import io.element.android.libraries.matrix.api.sync.SyncState
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.api.timeline.item.event.PollContent
import io.element.android.services.toolbox.api.strings.StringProvider
import kotlinx.coroutines.flow.first

@ContributesBinding(RoomScope::class)
class DefaultEndPollAction(
    private val stringProvider: StringProvider,
    private val syncService: SyncService,
) : EndPollAction { // Telement: no analytics event when a poll ends (TL-FND-015), and its text names the top answer (TL-ROM-021)
    override suspend fun execute(timeline: Timeline, pollStartId: EventId): Result<Unit> {
        return timeline.endPoll(
            pollStartId = pollStartId,
            text = stringProvider.pollEndText(timeline.pollWithAllVotes(pollStartId)),
        )
    }

    /**
     * Only the live timeline has everything after the poll, and only while the app syncs: offline it lacks the votes since the last
     * sync, and the text is sent later as it was written. A part of the chat opened from a link, a pin or a quote has the votes
     * around it at most, and more of it comes without a sign of when the votes are counted.
     */
    private suspend fun Timeline.pollWithAllVotes(pollStartId: EventId): PollContent? {
        if (mode != Timeline.Mode.Live || syncService.syncState.value != SyncState.Running) return null
        return timelineItems.first()
            .filterIsInstance<MatrixTimelineItem.Event>()
            .firstOrNull { it.eventId == pollStartId }
            ?.event
            ?.content as? PollContent
    }
}
