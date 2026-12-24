/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl.notificationsettings.telement

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaChoice
import io.element.android.libraries.matrix.api.media.MediaPreviewValue

internal class RoomMediaPreviewStatePreviewParam : PreviewParameterProvider<RoomMediaPreviewState> {
    override val values: Sequence<RoomMediaPreviewState>
        get() = sequenceOf(
            aRoomMediaPreviewState(),
            aRoomMediaPreviewState(accountValue = MediaPreviewValue.Private),
            aRoomMediaPreviewState(choice = RoomMediaChoice.Own(MediaPreviewValue.Off)),
            // Element Web can set it, and Telement keeps it until something else is chosen
            aRoomMediaPreviewState(choice = RoomMediaChoice.Own(MediaPreviewValue.Private)),
            aRoomMediaPreviewState(choice = RoomMediaChoice.Unknown),
        )
}

internal fun aRoomMediaPreviewState(
    choice: RoomMediaChoice = RoomMediaChoice.SameAsAccount,
    accountValue: MediaPreviewValue = MediaPreviewValue.On,
    eventSink: (RoomMediaPreviewEvent) -> Unit = {},
) = RoomMediaPreviewState(
    choice = choice,
    accountValue = accountValue,
    eventSink = eventSink,
)
