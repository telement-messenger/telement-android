/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

import android.graphics.Bitmap
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Decodes a sticker's pictures, with their alpha, into bitmaps. For one coroutine at a time.
 * @param decoder where the pictures come from.
 * @param clip the sticker.
 * @param masks the alpha of its pictures; null for an opaque clip.
 * @param sampleSize 1 for the clip's own size, 2 for half of it.
 * @param conversions limits how many pictures are converted at once in the app.
 */
internal class StickerPictures(
    private val decoder: Vp9Decoder,
    clip: WebmClip,
    private val masks: AlphaMasks?,
    sampleSize: Int,
    private val conversions: Semaphore,
) {
    private val converter = PictureConverter(clip, sampleSize)
    private val colorPackets = clip.colorPackets()
    private val alphaPackets = clip.alphaPackets()
    private val mask = ByteArray(if (masks == null) 0 else clip.width * clip.height)

    fun newBitmap(): Bitmap = Bitmap.createBitmap(converter.outputWidth, converter.outputHeight, Bitmap.Config.ARGB_8888)

    fun startOver() = decoder.start(colorPackets)

    /**
     * Decodes the next picture into [target], leaving out pictures whose alpha gave none.
     * @return the number of its block, or null after the last one.
     */
    suspend fun next(target: Bitmap): Int? {
        while (true) {
            var isDrawn = false
            val decoded = decoder.next { number, picture -> isDrawn = draw(number, picture, target) }
            if (isDrawn || decoded == null) return decoded
        }
    }

    private suspend fun draw(number: Int, picture: YuvPicture, target: Bitmap): Boolean {
        val isOpaque = alphaPackets[number] == null
        if (!isOpaque && masks?.read(number, mask) != true) return false
        conversions.withPermit { converter.draw(picture, mask.takeUnless { isOpaque }, target) }
        return true
    }
}
