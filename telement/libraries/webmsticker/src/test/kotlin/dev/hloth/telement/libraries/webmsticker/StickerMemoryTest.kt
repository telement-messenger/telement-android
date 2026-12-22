/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

import android.graphics.Bitmap
import com.google.common.truth.Truth.assertThat
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test

class StickerMemoryTest : RobolectricTest() {
    private val memory = StickerMemory(maxBytes = 100)

    @Test
    fun `stickers fit until they take too much together`() {
        val small = aSticker(byteCount = 40)
        val large = aSticker(byteCount = 61)
        assertThat(memory.hold(small)).isTrue()
        assertThat(memory.hold(large)).isFalse()
        assertThat(memory.hold(aSticker(byteCount = 60))).isTrue()
        memory.release(small)
        assertThat(memory.hold(small)).isTrue()
    }

    @Test
    fun `rows that show one sticker count it once, until the last one lets it go`() {
        val sticker = aSticker(byteCount = 60)
        repeat(3) { assertThat(memory.hold(sticker)).isTrue() }
        repeat(2) { memory.release(sticker) }
        assertThat(memory.hold(aSticker(byteCount = 60))).isFalse()
        memory.release(sticker)
        assertThat(memory.hold(aSticker(byteCount = 60))).isTrue()
    }

    private fun aSticker(byteCount: Int) = LoadedSticker(
        id = "id",
        clip = WebmClip(
            bytes = ByteArray(byteCount),
            width = 4,
            height = 4,
            colors = YuvColors(YuvMatrix.Bt601, isFullRange = false),
            frames = emptyList(),
            durationMs = 0,
            frameCount = 0,
        ),
        masks = null,
        codecName = "fake",
        sampleSize = 1,
        firstPicture = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888),
    )
}
