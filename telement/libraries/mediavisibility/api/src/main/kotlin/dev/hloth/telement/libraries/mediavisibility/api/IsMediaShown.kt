/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.mediavisibility.api

import io.element.android.libraries.matrix.api.media.MediaPreviewValue
import io.element.android.libraries.matrix.api.media.isPreviewEnabled
import io.element.android.libraries.matrix.api.room.join.JoinRule

/**
 * Whether the pictures, videos and stickers of a message show (TL-MED-009). The first that applies counts, and what isn't known yet hides.
 *
 * @param messageChoice what the user chose for this message on this device, if anything
 * @param isMine whether the user sent the message
 * @param roomChoice what is known of the room's choice
 * @param accountValue the account's choice. Null while it isn't known.
 * @param joinRule the room's join rule, by which it is private or not. Null while it isn't known.
 */
fun isMediaShown(
    messageChoice: Boolean?,
    isMine: Boolean,
    roomChoice: RoomMediaChoice,
    accountValue: MediaPreviewValue?,
    joinRule: JoinRule?,
): Boolean {
    if (messageChoice != null) return messageChoice
    if (isMine) return true
    val value = when (roomChoice) {
        RoomMediaChoice.Unknown -> null
        RoomMediaChoice.SameAsAccount -> accountValue
        is RoomMediaChoice.Own -> roomChoice.value
    }
    return value != null && value.isPreviewEnabled(joinRule)
}
