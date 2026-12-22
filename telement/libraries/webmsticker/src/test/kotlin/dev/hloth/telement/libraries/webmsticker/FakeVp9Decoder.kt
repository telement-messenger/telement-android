/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

import kotlinx.coroutines.yield
import java.nio.ByteBuffer

/** The luma of the pictures of a [FakeVp9Decoder]: 100 for the first packet, 101 for the second, and so on. */
private const val FIRST_LUMA = 100

/** Gives an even gray picture for each packet. */
internal class FakeVp9Decoder(
    private val clip: WebmClip,
    private val hiddenPictures: Set<Int> = emptySet(),
    private val hiddenAlpha: Set<Int> = emptySet(),
    private val beforePicture: suspend (isAlpha: Boolean, number: Int) -> Unit = { _, _ -> },
    private val onClose: () -> Unit = {},
) : Vp9Decoder {
    private var isAlpha = false
    private var numbers = ArrayDeque<Int>()
    private var isClosed = false

    override fun start(packets: List<ByteRange?>) {
        check(!isClosed)
        isAlpha = packets != clip.colorPackets()
        val hidden = if (isAlpha) hiddenAlpha else hiddenPictures
        numbers = ArrayDeque(packets.indices.filter { packets[it] != null && it !in hidden })
    }

    override suspend fun next(read: suspend (number: Int, picture: YuvPicture) -> Unit): Int? {
        check(!isClosed)
        yield()
        val number = numbers.removeFirstOrNull() ?: return null
        beforePicture(isAlpha, number)
        check(!isClosed)
        read(number, aGrayPicture(if (isAlpha) 255 else FIRST_LUMA + number))
        return number
    }

    override fun close() {
        check(!isClosed)
        isClosed = true
        onClose()
    }

    private fun aGrayPicture(luma: Int): YuvPicture {
        fun plane(width: Int, height: Int, value: Int) =
            PicturePlane(ByteBuffer.wrap(ByteArray(width * height) { value.toByte() }), rowStride = width, pixelStride = 1, left = 0, top = 0)
        return YuvPicture(
            y = plane(clip.width, clip.height, luma),
            u = plane(clip.width / 2, clip.height / 2, 128),
            v = plane(clip.width / 2, clip.height / 2, 128),
        )
    }
}

/** The block a picture of a [FakeVp9Decoder] is of, from its color; the clip has full range colors. */
internal fun numberOfColor(color: Int) = (color and 0xFF) - FIRST_LUMA

/** A clip of 4x4 pixels and full range colors whose blocks are [gapMs] apart. */
internal fun aClipFile(blockCount: Int = 3, gapMs: Int = 40, hasAlpha: Boolean = false): ByteArray {
    val keyFrame = aKeyFrame(colorSpace = 1, isFullRange = true)
    // A block's own timestamp reaches 32 s only.
    val clusters = Array(blockCount) {
        aCluster(if (hasAlpha) blockWithAlpha(packet = keyFrame) else simpleBlock(packet = keyFrame), timestamp = it.toLong() * gapMs)
    }
    return aWebm(*clusters)
}
