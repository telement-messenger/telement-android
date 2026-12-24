/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.mediavisibility.api

import kotlinx.coroutines.flow.StateFlow

/** Which media of the open room's messages show, one answer for everything on its screens that draws or loads them (TL-MED-009). */
interface RoomMediaVisibility {
    /** Hides everything until the choices of the room and the account are known. */
    val visibility: StateFlow<MediaVisibility>
}

/**
 * Which media of a room's messages show at one moment.
 *
 * @property showsByDefault whether the media of others show
 */
data class MediaVisibility(
    val showsByDefault: Boolean,
)
