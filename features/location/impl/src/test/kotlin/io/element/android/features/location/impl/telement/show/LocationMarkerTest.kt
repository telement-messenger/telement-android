/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.location.impl.telement.show

import com.google.common.truth.Truth.assertThat
import io.element.android.features.location.impl.show.aLocationShareItem
import io.element.android.features.location.impl.show.toMarkerData
import io.element.android.libraries.designsystem.components.PinVariant
import io.element.android.libraries.matrix.api.room.location.AssetType
import org.junit.Test

class LocationMarkerTest {
    @Test
    fun `a pin and a place of an unknown kind are marked with a plain pin`() {
        assertThat(marker(AssetType.PIN)).isEqualTo(PinVariant.PinnedLocation)
        assertThat(marker(AssetType.UNKNOWN)).isEqualTo(PinVariant.PinnedLocation)
    }

    @Test
    fun `the sender's own position, also without a kind, is marked with their avatar`() {
        assertThat(marker(AssetType.SENDER)).isInstanceOf(PinVariant.UserLocation::class.java)
        assertThat(marker(null)).isInstanceOf(PinVariant.UserLocation::class.java)
    }

    @Test
    fun `a live share keeps the avatar whatever its kind is`() {
        assertThat(marker(AssetType.UNKNOWN, isLive = true)).isInstanceOf(PinVariant.UserLocation::class.java)
        assertThat(marker(AssetType.PIN, isLive = true)).isInstanceOf(PinVariant.UserLocation::class.java)
    }

    private fun marker(assetType: AssetType?, isLive: Boolean = false): PinVariant {
        return aLocationShareItem(assetType = assetType, isLive = isLive).toMarkerData().variant
    }
}
