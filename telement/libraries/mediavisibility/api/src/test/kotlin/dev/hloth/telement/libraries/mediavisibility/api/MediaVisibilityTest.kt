/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.mediavisibility.api

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import kotlinx.collections.immutable.persistentMapOf
import org.junit.Test

class MediaVisibilityTest {
    @Test
    fun `a choice for the message counts before everything else`() {
        for (showsByDefault in listOf(true, false)) {
            val visibility = MediaVisibility(showsByDefault, persistentMapOf(AN_EVENT_ID to true, AN_EVENT_ID_2 to false))
            for (isMine in listOf(true, false)) {
                assertThat(visibility.isShown(AN_EVENT_ID, isMine)).isTrue()
                assertThat(visibility.isShown(AN_EVENT_ID_2, isMine)).isFalse()
            }
        }
    }

    @Test
    fun `without one, the user's own media show and others' by the room`() {
        for (eventId in listOf(AN_EVENT_ID, null)) {
            assertThat(MediaVisibility(showsByDefault = true).isShown(eventId, isMine = false)).isTrue()
            assertThat(MediaVisibility(showsByDefault = true).isShown(eventId, isMine = true)).isTrue()
            assertThat(MediaVisibility(showsByDefault = false).isShown(eventId, isMine = false)).isFalse()
            assertThat(MediaVisibility(showsByDefault = false).isShown(eventId, isMine = true)).isTrue()
        }
    }

    @Test
    fun `until the choices are read, only media that are being sent show, as any other could have been hidden`() {
        val visibility = MediaVisibility(showsByDefault = true, messageChoices = null)
        assertThat(visibility.isShown(AN_EVENT_ID, isMine = false)).isFalse()
        assertThat(visibility.isShown(AN_EVENT_ID, isMine = true)).isFalse()
        assertThat(visibility.isShown(null, isMine = true)).isTrue()
    }
}
