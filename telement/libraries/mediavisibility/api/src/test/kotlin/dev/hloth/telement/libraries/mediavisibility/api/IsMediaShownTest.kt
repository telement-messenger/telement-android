/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.mediavisibility.api

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.element.android.libraries.matrix.api.media.MediaPreviewValue
import io.element.android.libraries.matrix.api.room.join.JoinRule
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test

class IsMediaShownTest {
    private val roomChoices = listOf(RoomMediaChoice.Unknown, RoomMediaChoice.SameAsAccount) + MediaPreviewValue.entries.map { RoomMediaChoice.Own(it) }
    private val accountValues = listOf(null) + MediaPreviewValue.entries
    private val privateJoinRules = listOf(
        JoinRule.Invite,
        JoinRule.Knock,
        JoinRule.Restricted(persistentListOf()),
        JoinRule.KnockRestricted(persistentListOf()),
    )
    private val otherJoinRules = listOf(null, JoinRule.Public, JoinRule.Custom("org.example"))

    @Test
    fun `a choice for the message counts before everything else`() {
        forAll { roomChoice, accountValue, joinRule ->
            for (isMine in listOf(true, false)) {
                assertThat(isMediaShown(true, isMine, roomChoice, accountValue, joinRule)).isTrue()
                assertThat(isMediaShown(false, isMine, roomChoice, accountValue, joinRule)).isFalse()
            }
        }
    }

    @Test
    fun `the user's own media show whatever the room and the account say`() {
        forAll { roomChoice, accountValue, joinRule ->
            assertThat(isMediaShown(null, true, roomChoice, accountValue, joinRule)).isTrue()
        }
    }

    @Test
    fun `nothing of others shows while the room's choice is unknown`() {
        forAll { _, accountValue, joinRule ->
            assertThat(isMediaShown(null, false, RoomMediaChoice.Unknown, accountValue, joinRule)).isFalse()
        }
    }

    @Test
    fun `the room's own choice counts, whatever the account's is`() {
        for (accountValue in accountValues) {
            assertThat(othersMediaShow(RoomMediaChoice.Own(MediaPreviewValue.On), accountValue, JoinRule.Public)).isTrue()
            assertThat(othersMediaShow(RoomMediaChoice.Own(MediaPreviewValue.Off), accountValue, JoinRule.Invite)).isFalse()
            assertPrivateRoomsOnly(RoomMediaChoice.Own(MediaPreviewValue.Private), accountValue)
        }
    }

    @Test
    fun `without a choice of the room the account's counts`() {
        assertThat(othersMediaShow(RoomMediaChoice.SameAsAccount, MediaPreviewValue.On, JoinRule.Public)).isTrue()
        assertThat(othersMediaShow(RoomMediaChoice.SameAsAccount, MediaPreviewValue.Off, JoinRule.Invite)).isFalse()
        assertThat(othersMediaShow(RoomMediaChoice.SameAsAccount, null, JoinRule.Invite)).isFalse()
        assertPrivateRoomsOnly(RoomMediaChoice.SameAsAccount, MediaPreviewValue.Private)
    }

    private fun assertPrivateRoomsOnly(roomChoice: RoomMediaChoice, accountValue: MediaPreviewValue?) {
        for (joinRule in privateJoinRules) {
            assertWithMessage("$joinRule").that(othersMediaShow(roomChoice, accountValue, joinRule)).isTrue()
        }
        for (joinRule in otherJoinRules) {
            assertWithMessage("$joinRule").that(othersMediaShow(roomChoice, accountValue, joinRule)).isFalse()
        }
    }

    private fun othersMediaShow(roomChoice: RoomMediaChoice, accountValue: MediaPreviewValue?, joinRule: JoinRule?): Boolean {
        return isMediaShown(null, false, roomChoice, accountValue, joinRule)
    }

    private fun forAll(check: (RoomMediaChoice, MediaPreviewValue?, JoinRule?) -> Unit) {
        for (roomChoice in roomChoices) {
            for (accountValue in accountValues) {
                for (joinRule in privateJoinRules + otherJoinRules) {
                    check(roomChoice, accountValue, joinRule)
                }
            }
        }
    }
}
