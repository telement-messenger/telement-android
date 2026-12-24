/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.mediavisibility.api

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.media.MediaPreviewValue
import io.element.android.libraries.matrix.api.room.join.JoinRule
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/**
 * Whether the picture of someone's new message shows in its notification (TL-MED-009). What is known can be old, as nothing follows the room's
 * choice while its chat is closed, so the homeserver is asked before a picture shows, but not for longer than a notification can wait. With a null
 * [accountValue], one that can't be read, nothing shows.
 */
suspend fun RoomMediaChoiceStore.showsNewMedia(roomId: RoomId, accountValue: MediaPreviewValue?, joinRule: JoinRule?): Boolean {
    if (accountValue == null) return false
    val knownChoice = lastKnown(roomId)
    val isHidden = !isMediaShown(messageChoice = null, isMine = false, roomChoice = knownChoice, accountValue = accountValue, joinRule = joinRule)
    if (isHidden && knownChoice != RoomMediaChoice.Unknown) return false
    withTimeoutOrNull(5.seconds) { refresh(roomId) }
    return isMediaShown(messageChoice = null, isMine = false, roomChoice = lastKnown(roomId), accountValue = accountValue, joinRule = joinRule)
}
