/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

import android.graphics.Bitmap
import android.util.LruCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.security.MessageDigest
import kotlin.time.measureTimedValue

private const val LOAD_TIMEOUT_MS = 10_000L
private const val LONG_LOAD_TIMEOUT_MS = 30_000L

// Both streams of a sticker as Telegram makes them: 512px and 3 seconds of up to 60 pictures.
private const val MAX_USUAL_PIXELS = 2L * 512 * 512 * 180
private const val MAX_MASK_BYTES = 3 * 1024 * 1024

/**
 * A sticker that is ready to play. The rows that show it share it.
 * @property id the SHA-256 of its file.
 * @property clip its file.
 * @property masks the alpha of its pictures; null when it is opaque.
 * @property codecName the decoder that could play it.
 * @property sampleSize 1 when its pictures keep the clip's size, 2 when they are half of it.
 * @property firstPicture shown until it plays; never written again.
 */
internal class LoadedSticker(
    val id: String,
    val clip: WebmClip,
    val masks: AlphaMasks?,
    val codecName: String,
    val sampleSize: Int,
    val firstPicture: Bitmap,
) {
    /** What it takes of the app's heap, where its picture isn't, except on Android 7. */
    fun heapByteCount() = clip.bytes.size + (masks?.byteCount ?: 0)

    fun byteCount() = heapByteCount() + firstPicture.allocationByteCount
}

/** Decodes stickers and keeps the last ones. It loads one usual and one long clip at a time. */
internal class StickerLoader(
    private val codecNames: List<String>,
    private val open: (codecName: String, clip: WebmClip) -> Vp9Decoder,
    private val strikes: StickerStrikes,
    private val worker: CoroutineDispatcher,
    private val conversions: Semaphore,
    cacheBytes: Int,
) {
    /** A clip that is too long may be loaded as its first picture only, so its count of blocks tells the two apart. */
    private data class Key(val id: String, val blockCount: Int, val sampleSize: Int)

    private val cache = object : LruCache<Key, LoadedSticker>(cacheBytes) {
        override fun sizeOf(key: Key, value: LoadedSticker) = value.byteCount()
    }
    private val loadingUsual = Mutex()

    // The alpha of a long clip may take many seconds, which only other long clips have to wait for.
    private val loadingLong = Mutex()

    /** Loads the sticker of a clip, or throws a [WebmStickerException]. */
    suspend fun load(clip: WebmClip, sampleSize: Int): LoadedSticker {
        val key = Key(MessageDigest.getInstance("SHA-256").digest(clip.bytes).toHexString(), clip.frames.size, sampleSize)
        return findLoaded(key) ?: (if (clip.isLong()) loadingLong else loadingUsual).withLock {
            // Another row may have loaded it in the meantime.
            findLoaded(key) ?: decodeNew(key, clip).also { cache.put(key, it) }
        }
    }

    private fun WebmClip.isLong() = decodedPixels() > MAX_USUAL_PIXELS

    private fun findLoaded(key: Key): LoadedSticker? {
        if (strikes.isRefused(key.id)) throw StickerDecodingException("The file failed too often")
        return cache[key]
    }

    private suspend fun decodeNew(key: Key, clip: WebmClip): LoadedSticker {
        val strikesBefore = strikes.count(key.id)
        val timeoutMs = if (clip.isLong()) LONG_LOAD_TIMEOUT_MS else LOAD_TIMEOUT_MS
        try {
            val (sticker, duration) = measureTimedValue {
                // Coil takes the exception of withTimeout for a cancellation and would show the image as loading forever.
                withTimeoutOrNull(timeoutMs) { decodeWithAnyCodec(key, clip) } ?: throw StickerDecodingException("Not loaded in $timeoutMs ms")
            }
            Timber.d("Sticker of ${clip.width}x${clip.height} with ${clip.frames.size} blocks loaded by ${sticker.codecName} in $duration")
            return sticker
        } catch (e: StickerDecodingException) {
            strikes.add(key.id, strikesBefore)
            throw e
        }
    }

    /** Tries each codec. A codec that decoded wrongly says more about the file than one that wasn't free. */
    private suspend fun decodeWithAnyCodec(key: Key, clip: WebmClip): LoadedSticker {
        var failure: WebmStickerException? = null
        for (codecName in codecNames) {
            try {
                return withContext(worker) { decode(key, clip, codecName) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Couldn't load a sticker of ${clip.width}x${clip.height} with $codecName")
                if (failure !is StickerDecodingException) failure = e.toStickerException()
            } catch (e: OutOfMemoryError) {
                // Another codec would need as much.
                throw StickerDecodingException("Out of memory", e)
            }
        }
        throw failure ?: NoDecoderException(cause = null)
    }

    private suspend fun decode(key: Key, clip: WebmClip, codecName: String): LoadedSticker = open(codecName, clip).use { decoder ->
        val masks = decodeMasks(decoder, clip)
        val pictures = StickerPictures(decoder, clip, masks, key.sampleSize, conversions)
        val firstPicture = pictures.newBitmap()
        pictures.startOver()
        if (pictures.next(firstPicture) == null) throw StickerDecodingException("A clip without pictures")
        LoadedSticker(key.id, clip, masks, codecName, key.sampleSize, firstPicture)
    }

    /** Decodes all of the alpha at once, so that a playing sticker needs one decoder and not two. */
    private suspend fun decodeMasks(decoder: Vp9Decoder, clip: WebmClip): AlphaMasks? {
        val packets = clip.alphaPackets()
        if (packets.all { it == null }) return null
        val masks = AlphaMasks()
        val mask = ByteArray(clip.width * clip.height)
        decoder.start(packets)
        do {
            val decoded = decoder.next { number, picture ->
                picture.copyMask(clip.width, clip.height, mask)
                masks.put(number, mask)
                if (masks.byteCount > MAX_MASK_BYTES) throw StickerDecodingException("More than $MAX_MASK_BYTES bytes of alpha")
            }
        } while (decoded != null)
        return masks
    }
}
