/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SharedLocationTest {
    @Test
    fun `the asset type is read from the unstable name`() {
        assertThat(SharedLocation.readAssetType(jsonObject("""{"org.matrix.msc3488.asset": {"type": "m.pin"}}"""))).isEqualTo("m.pin")
    }

    @Test
    fun `the asset type is read from the stable name when the unstable one is missing`() {
        assertThat(SharedLocation.readAssetType(jsonObject("""{"m.asset": {"type": "m.pin"}}"""))).isEqualTo("m.pin")
    }

    @Test
    fun `the unstable asset wins over the stable one`() {
        val content = jsonObject("""{"org.matrix.msc3488.asset": {"type": "m.self"}, "m.asset": {"type": "m.pin"}}""")
        assertThat(SharedLocation.readAssetType(content)).isEqualTo("m.self")
    }

    @Test
    fun `a location without an asset or an asset type shows the sender`() {
        assertThat(SharedLocation.readAssetType(jsonObject("""{"geo_uri": "geo:51.5,-0.12"}"""))).isEqualTo("m.self")
        assertThat(SharedLocation.readAssetType(jsonObject("""{"m.asset": {}}"""))).isEqualTo("m.self")
        assertThat(SharedLocation.readAssetType(jsonObject("""{"m.asset": {"type": null}}"""))).isEqualTo("m.self")
    }

    @Test
    fun `an unknown asset type is kept`() {
        assertThat(SharedLocation.readAssetType(jsonObject("""{"m.asset": {"type": "org.example.unknown"}}"""))).isEqualTo("org.example.unknown")
    }

    @Test
    fun `the location is read from the unstable name, else from the stable one`() {
        val unstable = jsonObject(
            """{"org.matrix.msc3488.location": {"uri": "geo:1,2", "description": "Home"}, "m.location": {"uri": "geo:3,4", "description": "Work"}}"""
        )
        assertThat(SharedLocation.readLocation(unstable)).isEqualTo(LocationPart(uri = "geo:1,2", description = "Home"))
        val stable = jsonObject("""{"m.location": {"uri": "geo:3,4", "description": "Work"}}""")
        assertThat(SharedLocation.readLocation(stable)).isEqualTo(LocationPart(uri = "geo:3,4", description = "Work"))
    }

    @Test
    fun `a location part without strings has no uri or description`() {
        assertThat(SharedLocation.readLocation(jsonObject("""{"m.location": {"uri": 1}}"""))).isEqualTo(LocationPart(uri = null, description = null))
    }

    @Test
    fun `a location without a location part has none`() {
        assertThat(SharedLocation.readLocation(jsonObject("""{"geo_uri": "geo:51.5,-0.12"}"""))).isNull()
    }

    @Test
    fun `the time of a sent location is a number of milliseconds`() {
        assertThat(SharedLocation.timestampJson(1_766_500_000_000)).isEqualTo("""{"org.matrix.msc3488.ts":1766500000000}""")
    }
}
