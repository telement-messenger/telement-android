/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl.notificationsettings.telement

import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaChoice
import io.element.android.libraries.matrix.api.media.MediaPreviewValue

/** Which media the room shows, as a group in its notification settings (TL-MED-009). */
data class RoomMediaPreviewState(
    /** The room's choice. Unknown until the homeserver answers, and then nothing can be chosen. */
    val choice: RoomMediaChoice,
    /** What counts for a room without a choice. */
    val accountValue: MediaPreviewValue,
    val eventSink: (RoomMediaPreviewEvent) -> Unit,
)

sealed interface RoomMediaPreviewEvent {
    /** With null the room follows the account. */
    data class SetChoice(val value: MediaPreviewValue?) : RoomMediaPreviewEvent
}
