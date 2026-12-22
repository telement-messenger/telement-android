/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.room

import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.roomlist.RoomSummary

/**
 * The unread notifications of the user's chats: the SDK's total without what it counts for [imagePackRooms], which aren't
 * chats (TL-NTF-002). The two come at different times, so the result is never negative.
 */
internal fun chatsUnreadCount(total: Long, imagePackRooms: List<RoomSummary>): Long {
    return (total - imagePackRooms.sumOf { it.info.countInTotal() }).coerceAtLeast(0)
}

/** What the SDK's `total_unread_notifications` counts for a room: a joined one marked as unread counts as one at least. */
private fun RoomInfo.countInTotal(): Long = when {
    currentUserMembership != CurrentUserMembership.JOINED -> 0
    isMarkedUnread -> numUnreadNotifications.coerceAtLeast(1)
    else -> numUnreadNotifications
}
