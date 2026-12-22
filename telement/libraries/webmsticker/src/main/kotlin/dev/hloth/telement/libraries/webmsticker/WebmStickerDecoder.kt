/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.DecodeUtils
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.size.pxOrElse
import okio.ByteString.Companion.decodeHex
import timber.log.Timber

private const val MAX_SAMPLE_SIZE = 2
private val ebmlMagic = "1a45dfa3".decodeHex()

/**
 * Plays WebM stickers with their transparency in place of a picture. Set its [Factory] on the request of a sticker only,
 * not on the image loader: any other picture may be a WebM file too, and would take the phone's decoders. When a file
 * can't be shown, the request fails with a [WebmStickerException].
 */
class WebmStickerDecoder private constructor(
    private val source: ImageSource,
    private val options: Options,
    private val mayPlay: Boolean,
    private val hasStill: Boolean,
) : Decoder {
    override suspend fun decode(): DecodeResult {
        val playback = StickerPlayback.get(options.context)
        val clip = try {
            readClip()
        } catch (e: UnreadableStickerException) {
            Timber.w("A sticker that can't be shown: ${e.message}")
            throw e
        }
        val sticker = playback.loader.load(clip, sampleSizeFor(clip))
        return DecodeResult(
            image = WebmStickerDrawable(sticker, playback).asImage(shareable = false),
            isSampled = sticker.sampleSize > 1,
        )
    }

    private fun readClip(): WebmClip {
        val file = source.source()
        if (file.request(MAX_WEBM_STICKER_BYTES + 1L)) throw UnreadableStickerException("Larger than $MAX_WEBM_STICKER_BYTES bytes")
        val bytes = file.readByteArray()
        if (!mayPlay) return readWebm(bytes, isFirstPictureOnly = true)
        return try {
            readWebm(bytes)
        } catch (e: TooLongStickerException) {
            if (hasStill) throw e
            Timber.d("A sticker that is too long to play: ${e.message}")
            readWebm(bytes, isFirstPictureOnly = true)
        }
    }

    private fun sampleSizeFor(clip: WebmClip): Int {
        val sampleSize = DecodeUtils.calculateInSampleSize(
            srcWidth = clip.width,
            srcHeight = clip.height,
            dstWidth = options.size.width.pxOrElse { clip.width },
            dstHeight = options.size.height.pxOrElse { clip.height },
            scale = options.scale,
        )
        return sampleSize.coerceAtMost(MAX_SAMPLE_SIZE)
    }

    /**
     * Takes every EBML file, so that Matroska fails here in every Android version. The others get Coil's own decoders.
     * @param mayPlay whether the sticker may play, or shows its first picture only.
     * @param hasStill whether something else shows a sticker that can't play. Without it, a clip that is too long shows
     * its first picture.
     */
    class Factory(private val mayPlay: Boolean, private val hasStill: Boolean) : Decoder.Factory {
        override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder? {
            if (!result.source.source().rangeEquals(0, ebmlMagic)) return null
            return WebmStickerDecoder(result.source, options, mayPlay, hasStill)
        }
    }
}
