/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.room

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.aRoomSummary
import org.junit.Test

class ChatsUnreadCountTest {
    @Test
    fun `the total stays as it is without image pack rooms`() {
        assertThat(chatsUnreadCount(total = 5, imagePackRooms = emptyList())).isEqualTo(5)
    }

    @Test
    fun `the notifications of image pack rooms are left out`() {
        val imagePackRooms = listOf(anImagePackRoom(numUnreadNotifications = 2), anImagePackRoom(numUnreadNotifications = 1), anImagePackRoom())
        assertThat(chatsUnreadCount(total = 5, imagePackRooms = imagePackRooms)).isEqualTo(2)
    }

    @Test
    fun `an image pack room marked as unread counts as one in the total`() {
        assertThat(chatsUnreadCount(total = 5, imagePackRooms = listOf(anImagePackRoom(isMarkedUnread = true)))).isEqualTo(4)
        val markedRoom = anImagePackRoom(numUnreadNotifications = 2, isMarkedUnread = true)
        assertThat(chatsUnreadCount(total = 5, imagePackRooms = listOf(markedRoom))).isEqualTo(3)
    }

    @Test
    fun `the total has nothing of rooms that aren't joined`() {
        val invite = anImagePackRoom(numUnreadNotifications = 2, membership = CurrentUserMembership.INVITED)
        assertThat(chatsUnreadCount(total = 5, imagePackRooms = listOf(invite))).isEqualTo(5)
    }

    @Test
    fun `the result is never negative`() {
        assertThat(chatsUnreadCount(total = 1, imagePackRooms = listOf(anImagePackRoom(numUnreadNotifications = 2)))).isEqualTo(0)
    }

    private fun anImagePackRoom(
        numUnreadNotifications: Long = 0,
        isMarkedUnread: Boolean = false,
        membership: CurrentUserMembership = CurrentUserMembership.JOINED,
    ) = aRoomSummary(
        info = aRoomInfo(
            isImagePackRoom = true,
            numUnreadNotifications = numUnreadNotifications,
            isMarkedUnread = isMarkedUnread,
            currentUserMembership = membership,
        )
    )
}
