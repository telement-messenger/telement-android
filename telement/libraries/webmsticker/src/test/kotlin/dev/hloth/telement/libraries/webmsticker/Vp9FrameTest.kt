/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import kotlin.random.Random

class Vp9FrameTest {
    @Test
    fun `both streams of Desktop's sticker start with a key frame of its size`() {
        val clip = readWebm(ballWebm())
        val color = readVp9Frame(clip.bytes, clip.frames.first().color)
        assertThat(color).isEqualTo(Vp9Frame(isKeyFrame = true, PictureSize(512, 300), YuvColors(YuvMatrix.Bt709, isFullRange = true)))
        val alpha = readVp9Frame(clip.bytes, checkNotNull(clip.frames.first().alpha))
        assertThat(alpha.isKeyFrame).isTrue()
        assertThat(alpha.size).isEqualTo(PictureSize(512, 300))
        assertThat(readVp9Frame(clip.bytes, clip.frames[1].color)).isEqualTo(Vp9Frame(isKeyFrame = false, size = null, colors = null))
    }

    @Test
    fun `sizes of up to 65536 are read, wherever the frame sets one`() {
        listOf(1 to 1, 161 to 121, 4097 to 4096, 65_536 to 65_536).forEach { (width, height) ->
            val size = PictureSize(width, height)
            assertThat(read(aKeyFrame(width, height)).size).isEqualTo(size)
            assertThat(read(anIntraOnlyFrame(width, height)).size).isEqualTo(size)
            assertThat(read(anInterFrame(size)).size).isEqualTo(size)
        }
        assertThat(read(anInterFrame()).size).isNull()
        assertThat(read(aRepeatedFrame()).size).isNull()
    }

    @Test
    fun `only a key frame says it is one`() {
        assertThat(read(aKeyFrame()).isKeyFrame).isTrue()
        listOf(anInterFrame(), anIntraOnlyFrame(), aRepeatedFrame()).forEach { assertThat(read(it).isKeyFrame).isFalse() }
    }

    @Test
    fun `the color space gives the matrix`() {
        assertThat(read(aKeyFrame(colorSpace = 0, isFullRange = true)).colors).isNull()
        assertThat(read(aKeyFrame(colorSpace = 1)).colors).isEqualTo(YuvColors(YuvMatrix.Bt601, isFullRange = false))
        assertThat(read(aKeyFrame(colorSpace = 2, isFullRange = true)).colors).isEqualTo(YuvColors(YuvMatrix.Bt709, isFullRange = true))
        assertThat(read(aKeyFrame(colorSpace = 5)).colors).isEqualTo(YuvColors(YuvMatrix.Bt2020, isFullRange = false))
    }

    @Test
    fun `other codecs, other profiles, RGB and cut headers are refused`() {
        for (profile in 1..3) assertRefused(aKeyFrame(profile = profile))
        assertRefused(aKeyFrame(syncCode = 0x498340))
        assertRefused(aKeyFrame(colorSpace = 7))
        listOf(0x00, 0x42, 0xC2).forEach { assertRefused(aKeyFrame().also { frame -> frame[0] = it.toByte() }) }
        for (length in 0..8) assertRefused(aKeyFrame().copyOf(length))
        for (length in 0..3) assertRefused(anInterFrame().copyOf(length))
    }

    @Test
    fun `a packet is split by its index`() {
        val frames = listOf(aKeyFrame(), anIntraOnlyFrame(), anInterFrame())
        val packet = aSuperframe(*frames.toTypedArray())
        // Not at the start of the file.
        val file = byteArrayOf(1, 2) + packet
        val parts = splitVp9Packet(file, ByteRange(2, packet.size))
        assertThat(parts.map { file.copyOfRange(it.offset, it.offset + it.size).toList() }).isEqualTo(frames.map { it.toList() })
        assertThat(split(aKeyFrame())).containsExactly(ByteRange(0, aKeyFrame().size))
    }

    @Test
    fun `an index that lies is refused`() {
        val size = aKeyFrame().size
        listOf(listOf(size + 1), listOf(size, 1), listOf(0, size), listOf(size, 0), listOf(0xFFFF)).forEach { sizes ->
            assertThrows(UnreadableStickerException::class.java) { split(aSuperframe(aKeyFrame(), claimedSizes = sizes)) }
        }
        val withoutFrames = aSuperframe(claimedSizes = listOf(1))
        val withoutStart = aKeyFrame() + 0xC8.toByte()
        val tooShort = byteArrayOf(0xDF.toByte())
        listOf(withoutFrames, withoutStart, tooShort).forEach { packet ->
            assertThrows(UnreadableStickerException::class.java) { split(packet) }
        }
        val random = Random(1)
        repeat(10_000) {
            val packet = random.nextBytes(random.nextInt(1, 60)).also { bytes -> bytes[bytes.lastIndex] = random.nextInt(0xC0, 0xE0).toByte() }
            val parts = try {
                split(packet)
            } catch (ignored: UnreadableStickerException) {
                return@repeat
            }
            assertThat(parts.sumOf { part -> part.size }).isLessThan(packet.size)
        }
    }

    @Test
    fun `a packet without an index gets one of a single frame`() {
        listOf(1, 255, 256, 65_535, 65_536, 1024 * 1024).forEach { size ->
            val packet = ByteArray(size)
            val index = checkNotNull(createSuperframeIndex(packet, ByteRange(0, size)))
            assertThat(split(packet + index)).containsExactly(ByteRange(0, size))
            assertThat(index.size).isAtMost(MAX_SUPERFRAME_INDEX_BYTES)
        }
        val superframe = aSuperframe(aKeyFrame(), anInterFrame())
        assertThat(createSuperframeIndex(superframe, ByteRange(0, superframe.size))).isNull()
    }

    private fun read(frame: ByteArray) = readVp9Frame(frame, ByteRange(0, frame.size))

    private fun split(packet: ByteArray) = splitVp9Packet(packet, ByteRange(0, packet.size))

    private fun assertRefused(frame: ByteArray) {
        assertThrows(UnreadableStickerException::class.java) { read(frame) }
    }
}
