/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telement.timeline

import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemLocationContent
import io.element.android.features.messages.impl.timeline.model.event.aLocation
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemLocationContent
import io.element.android.libraries.designsystem.components.PinVariant
import io.element.android.libraries.matrix.api.room.location.AssetType
import org.junit.Test

class TimelineItemLocationContentTest {
    @Test
    fun `a pin and a place of an unknown kind are drawn as a plain pin`() {
        assertThat(aStaticLocation(AssetType.PIN).pinVariant).isEqualTo(PinVariant.PinnedLocation)
        assertThat(aStaticLocation(AssetType.UNKNOWN).pinVariant).isEqualTo(PinVariant.PinnedLocation)
    }

    @Test
    fun `the sender's own position, also without a kind, has their avatar`() {
        assertThat(aStaticLocation(AssetType.SENDER).pinVariant).isInstanceOf(PinVariant.UserLocation::class.java)
        assertThat(aStaticLocation(null).pinVariant).isInstanceOf(PinVariant.UserLocation::class.java)
    }

    private fun aStaticLocation(assetType: AssetType?) = aTimelineItemLocationContent(
        mode = TimelineItemLocationContent.Mode.Static(aLocation()),
    ).copy(assetType = assetType)
}
