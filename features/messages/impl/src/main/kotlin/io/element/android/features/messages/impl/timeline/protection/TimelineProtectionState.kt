/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.protection

import androidx.compose.runtime.Immutable
import dev.hloth.telement.libraries.mediavisibility.api.MediaVisibility
import io.element.android.libraries.matrix.api.core.EventId

@Immutable
data class TimelineProtectionState(
    val mediaVisibility: MediaVisibility, // Telement: also has the choices for messages, which stay after a restart (TL-MED-009)
    val eventSink: (TimelineProtectionEvent) -> Unit,
) {
    fun hideMediaContent(eventId: EventId?, isMine: Boolean) = !mediaVisibility.isShown(eventId, isMine)
}
