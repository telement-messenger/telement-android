/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.protection

import dev.hloth.telement.libraries.mediavisibility.api.MediaVisibility
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentSetOf

fun aTimelineProtectionState(
    mediaVisibility: MediaVisibility = MediaVisibility(showsByDefault = true), // Telement: with the choices for messages (TL-MED-009)
    shownReactionPictures: ImmutableSet<String> = persistentSetOf(),
    eventSink: (TimelineProtectionEvent) -> Unit = {},
) = TimelineProtectionState(
    mediaVisibility = mediaVisibility,
    shownReactionPictures = shownReactionPictures,
    eventSink = eventSink,
)
