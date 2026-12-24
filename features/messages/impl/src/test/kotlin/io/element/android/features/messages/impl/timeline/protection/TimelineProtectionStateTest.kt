/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.protection

import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.mediavisibility.api.MediaVisibility
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import kotlinx.collections.immutable.persistentMapOf
import org.junit.Test

// Telement: MediaVisibility has the rule and its own tests (TL-MED-009)
class TimelineProtectionStateTest {
    @Test
    fun `hideMediaContent hides what doesn't show`() {
        val sut = aTimelineProtectionState(MediaVisibility(showsByDefault = false, messageChoices = persistentMapOf(AN_EVENT_ID to true)))
        assertThat(sut.hideMediaContent(AN_EVENT_ID, isMine = false)).isFalse()
        assertThat(sut.hideMediaContent(AN_EVENT_ID_2, isMine = false)).isTrue()
        assertThat(sut.hideMediaContent(AN_EVENT_ID_2, isMine = true)).isFalse()
        assertThat(sut.hideMediaContent(null, isMine = false)).isTrue()
    }
}
