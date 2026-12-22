/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.random.Random

class AlphaMasksTest {
    @Test
    fun `masks come back as they were put`() {
        val masks = AlphaMasks()
        val random = Random(1)
        val noise = random.nextBytes(300 * 200)
        val opaque = ByteArray(300 * 200) { -1 }
        masks.put(0, noise)
        masks.put(7, opaque)
        val mask = ByteArray(300 * 200)
        assertThat(masks.read(7, mask)).isTrue()
        assertThat(mask).isEqualTo(opaque)
        assertThat(masks.read(0, mask)).isTrue()
        assertThat(mask).isEqualTo(noise)
    }

    @Test
    fun `a block without a mask has none`() {
        val masks = AlphaMasks()
        masks.put(0, ByteArray(10))
        assertThat(masks.read(1, ByteArray(10))).isFalse()
        assertThat(masks.read(0, ByteArray(11))).isFalse()
    }

    @Test
    fun `the size counts the compressed bytes once for each block`() {
        val masks = AlphaMasks()
        assertThat(masks.byteCount).isEqualTo(0)
        masks.put(0, ByteArray(100_000))
        val byteCount = masks.byteCount
        assertThat(byteCount).isLessThan(2000)
        masks.put(0, ByteArray(100_000))
        assertThat(masks.byteCount).isEqualTo(byteCount)
        masks.put(1, ByteArray(100_000))
        assertThat(masks.byteCount).isEqualTo(byteCount * 2)
    }
}
