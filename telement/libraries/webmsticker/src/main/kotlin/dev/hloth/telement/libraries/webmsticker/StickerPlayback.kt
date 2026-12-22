/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.sync.Semaphore
import kotlin.math.max

private const val MAX_PLAYING = 6
private const val MAX_PLAYING_LOW_RAM = 2
private const val CACHE_BYTES = 16 * 1024 * 1024
private const val CACHE_BYTES_LOW_RAM = 8 * 1024 * 1024
private const val SCREEN_BYTES = 16 * 1024 * 1024
private const val SCREEN_BYTES_LOW_RAM = 8 * 1024 * 1024

/**
 * What all playing stickers share.
 * @property loader loads stickers.
 * @property strikes counts the failures of their files.
 * @property slots says how many may play at once. For the main thread.
 * @property memory bounds what the stickers on the screen hold together. For the main thread.
 * @property conversions limits how many pictures are converted at once.
 * @param open opens a decoder by its name.
 * @property scope runs the stickers' playback on the main thread.
 * @property worker runs what blocks: the decoders and the conversion of their pictures.
 */
internal class StickerPlayback(
    val loader: StickerLoader,
    val strikes: StickerStrikes,
    val slots: PlayingSlots,
    val memory: StickerMemory,
    val conversions: Semaphore,
    private val open: (codecName: String, clip: WebmClip) -> Vp9Decoder,
    val scope: CoroutineScope,
    val worker: CoroutineDispatcher,
) {
    fun openDecoder(sticker: LoadedSticker): Vp9Decoder = open(sticker.codecName, sticker.clip)

    companion object {
        @Volatile private var instance: StickerPlayback? = null

        /** One for the app, as the phone's codecs are for all of it. The first call lists them, so it may block. */
        fun get(context: Context, io: CoroutineDispatcher = Dispatchers.IO): StickerPlayback {
            return instance ?: synchronized(this) { instance ?: create(context, io).also { instance = it } }
        }

        private fun create(context: Context, io: CoroutineDispatcher): StickerPlayback {
            val isLowRam = context.getSystemService(ActivityManager::class.java).isLowRamDevice
            val maxPlaying = if (isLowRam) MAX_PLAYING_LOW_RAM else MAX_PLAYING
            // Two more for the usual and the long clip that are loading.
            val worker = io.limitedParallelism(maxPlaying + 2)
            val strikes = StickerStrikes()
            val conversions = Semaphore(max(1, Runtime.getRuntime().availableProcessors() / 2))
            val open = { codecName: String, clip: WebmClip -> MediaCodecVp9Decoder.open(codecName, clip) }
            return StickerPlayback(
                loader = StickerLoader(vp9DecoderNames(), open, strikes, worker, conversions, if (isLowRam) CACHE_BYTES_LOW_RAM else CACHE_BYTES),
                strikes = strikes,
                slots = PlayingSlots(maxPlaying, SystemClock::uptimeMillis),
                memory = StickerMemory(if (isLowRam) SCREEN_BYTES_LOW_RAM else SCREEN_BYTES),
                conversions = conversions,
                open = open,
                scope = MainScope(),
                worker = worker,
            )
        }
    }
}
