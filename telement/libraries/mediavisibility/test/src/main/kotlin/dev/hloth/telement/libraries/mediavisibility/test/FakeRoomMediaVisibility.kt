/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.mediavisibility.test

import dev.hloth.telement.libraries.mediavisibility.api.MediaVisibility
import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaVisibility
import kotlinx.coroutines.flow.MutableStateFlow

/** A room whose media show, unless told otherwise. */
class FakeRoomMediaVisibility(
    initialVisibility: MediaVisibility = MediaVisibility(showsByDefault = true),
) : RoomMediaVisibility {
    override val visibility = MutableStateFlow(initialVisibility)
}
