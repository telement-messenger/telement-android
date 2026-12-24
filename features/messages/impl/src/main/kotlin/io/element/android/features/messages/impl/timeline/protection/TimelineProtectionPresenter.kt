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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaVisibility
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.features.contentscanner.api.ContentScannerService
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.matrix.api.core.EventId
import kotlinx.collections.immutable.toImmutableSet

@SingleIn(RoomScope::class)
@Inject
class TimelineProtectionPresenter(
    private val roomMediaVisibility: RoomMediaVisibility, // Telement: the room's own choice too, and nothing shows until it is known (TL-MED-009)
    private val contentScannerService: ContentScannerService,
) : Presenter<TimelineProtectionState> {
    private val allowedEvents = mutableStateSetOf<EventId>()

    @Composable
    override fun present(): TimelineProtectionState {
        val visibility = roomMediaVisibility.visibility.collectAsState()

        val protectionState by remember {
            derivedStateOf {
                if (visibility.value.showsByDefault) {
                    ProtectionState.RenderAll
                } else {
                    ProtectionState.RenderOnly(eventIds = allowedEvents.toImmutableSet())
                }
            }
        }

        fun handleEvent(event: TimelineProtectionEvent) {
            when (event) {
                is TimelineProtectionEvent.ShowContent -> {
                    allowedEvents += setOfNotNull(event.eventId)
                }
                is TimelineProtectionEvent.ValidateContent -> {
                    contentScannerService.scan(event.mediaSources, event.validationState)
                }
            }
        }

        return TimelineProtectionState(
            protectionState = protectionState,
            eventSink = ::handleEvent,
        )
    }
}
