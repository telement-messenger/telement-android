/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.mediavisibility.impl

import dev.hloth.telement.libraries.mediavisibility.api.MediaVisibility
import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaChoiceStore
import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaVisibility
import dev.hloth.telement.libraries.mediavisibility.api.isMediaShown
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.matrix.api.media.MediaPreviewService
import io.element.android.libraries.matrix.api.room.BaseRoom
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

@SingleIn(RoomScope::class)
@ContributesBinding(RoomScope::class)
class DefaultRoomMediaVisibility(
    room: BaseRoom,
    roomMediaChoiceStore: RoomMediaChoiceStore,
    mediaPreviewService: MediaPreviewService,
) : RoomMediaVisibility {
    override val visibility: StateFlow<MediaVisibility> = combine(
        roomMediaChoiceStore.observe(room.roomId),
        mediaPreviewService.mediaPreviewConfigFlow,
        room.roomInfoFlow,
    ) { roomChoice, accountConfig, roomInfo ->
        MediaVisibility(
            showsByDefault = isMediaShown(
                messageChoice = null,
                isMine = false,
                roomChoice = roomChoice,
                accountValue = accountConfig.mediaPreviewValue,
                joinRule = roomInfo.joinRule,
            ),
        )
    }
        // For as long as the room is open, so that a chat that was covered by another screen doesn't come back with an old choice
        .stateIn(room.roomCoroutineScope, SharingStarted.Lazily, MediaVisibility(showsByDefault = false))
}
