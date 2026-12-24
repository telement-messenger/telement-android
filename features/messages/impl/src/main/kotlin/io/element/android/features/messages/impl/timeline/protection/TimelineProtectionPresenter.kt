/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.protection

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaVisibility
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.features.contentscanner.api.ContentScannerService
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.di.RoomScope
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

@SingleIn(RoomScope::class)
@Inject
class TimelineProtectionPresenter(
    private val roomMediaVisibility: RoomMediaVisibility, // Telement: the room's own choice too, and nothing shows until it is known (TL-MED-009)
    private val contentScannerService: ContentScannerService,
) : Presenter<TimelineProtectionState> {
    // Here and not remembered, so that the chat, its threads and its pinned messages show the same ones, until the room is closed
    private val shownReactionPictures = MutableStateFlow(persistentSetOf<String>())

    @Composable
    override fun present(): TimelineProtectionState {
        val mediaVisibility by roomMediaVisibility.visibility.collectAsState()
        val shownPictures by shownReactionPictures.collectAsState()

        fun handleEvent(event: TimelineProtectionEvent) {
            when (event) {
                is TimelineProtectionEvent.ShowContent -> {
                    event.eventId?.let { roomMediaVisibility.setShown(it, true) }
                }
                is TimelineProtectionEvent.HideContent -> roomMediaVisibility.setShown(event.eventId, false)
                is TimelineProtectionEvent.ShowReactionPicture -> shownReactionPictures.update { it.adding(event.key) }
                is TimelineProtectionEvent.ValidateContent -> {
                    contentScannerService.scan(event.mediaSources, event.validationState)
                }
            }
        }

        return TimelineProtectionState(
            mediaVisibility = mediaVisibility,
            shownReactionPictures = shownPictures,
            eventSink = ::handleEvent,
        )
    }
}
