/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.mediavisibility.api

import io.element.android.libraries.matrix.api.media.MediaPreviewValue

/** What this device knows of a room's own choice of which media show (TL-MED-009). */
sealed interface RoomMediaChoice {
    /** The homeserver hasn't answered yet, in this session on this device. */
    data object Unknown : RoomMediaChoice

    /** The room has no choice of its own, so the account's counts. */
    data object SameAsAccount : RoomMediaChoice

    data class Own(val value: MediaPreviewValue) : RoomMediaChoice
}
