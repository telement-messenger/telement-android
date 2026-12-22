/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Assert.assertThrows
import org.junit.Test
import kotlin.random.Random

class WebmDemuxerTest {
    @Test
    fun `Desktop's sticker is read with its alpha, colors and times`() {
        val clip = readWebm(ballWebm())
        assertThat(clip.width).isEqualTo(512)
        assertThat(clip.height).isEqualTo(300)
        assertThat(clip.colors).isEqualTo(YuvColors(YuvMatrix.Bt709, isFullRange = true))
        assertThat(clip.frames).hasSize(30)
        assertThat(clip.frameCount).isEqualTo(60)
        assertThat(clip.alphaPackets()).doesNotContain(null)
        assertThat(clip.frames.first().color.size).isEqualTo(1972)
        assertThat(clip.frames.first().alpha?.size).isEqualTo(1570)
        assertThat(clip.gaps().toSet()).containsExactly(33L, 34L)
        // One millisecond more than the file says, as the last gap is the one before it again.
        assertThat(clip.durationMs).isEqualTo(1001)
    }

    @Test
    fun `FFmpeg's stickers are read with the size of their key frame`() {
        val clip = readWebm(ffmpegWebm())
        assertThat(clip.width to clip.height).isEqualTo(160 to 120)
        assertThat(clip.colors).isEqualTo(YuvColors(YuvMatrix.Bt601, isFullRange = false))
        assertThat(clip.frames).hasSize(30)
        assertThat(clip.alphaPackets()).doesNotContain(null)
        val oddClip = readWebm(oddFfmpegWebm())
        assertThat(oddClip.width to oddClip.height).isEqualTo(161 to 121)
    }

    @Test
    fun `packets are the bytes they were written as`() {
        val color = joined(aKeyFrame(), byteArrayOf(1, 2, 3))
        val alpha = joined(aKeyFrame(), byteArrayOf(4, 5))
        val clip = readWebm(aWebm(aCluster(blockWithAlpha(packet = color, alpha = alpha))))
        assertThat(clip.bytesOf(clip.frames.single().color)).isEqualTo(color)
        assertThat(clip.bytesOf(clip.frames.single().alpha)).isEqualTo(alpha)
    }

    @Test
    fun `a segment and clusters of unknown size are read`() {
        val file = aHeader() + elementOfUnknownSize(
            Ebml.SEGMENT,
            element(Ebml.TRACKS, aVideoTrack()),
            elementOfUnknownSize(Ebml.CLUSTER, element(Ebml.TIMESTAMP, 0), simpleBlock(0), simpleBlock(40)),
            elementOfUnknownSize(Ebml.CLUSTER, element(Ebml.TIMESTAMP, 80), simpleBlock(0)),
            element(Ebml.CUES, byteArrayOf(1, 2, 3)),
            aCluster(simpleBlock(0), timestamp = 120),
        )
        assertThat(readWebm(file).frames.map { it.startMs }).containsExactly(0L, 40L, 80L, 120L).inOrder()
    }

    @Test
    fun `only a segment and a cluster may have an unknown size`() {
        assertRefused(aHeader() + element(Ebml.SEGMENT, elementOfUnknownSize(Ebml.TRACKS, aVideoTrack()), aCluster(simpleBlock())))
    }

    @Test
    fun `sizes of eight bytes are read`() {
        val tracks = sizedElement(Ebml.TRACKS, aVideoTrack(), sizeBytes = 8)
        val cluster = sizedElement(Ebml.CLUSTER, joined(element(Ebml.TIMESTAMP, 0), simpleBlock()), sizeBytes = 8)
        assertThat(readWebm(aHeader() + element(Ebml.SEGMENT, tracks, cluster)).frames).hasSize(1)
    }

    @Test
    fun `elements Telement doesn't know are skipped`() {
        val void = element(Ebml.VOID, ByteArray(20))
        val file = joined(
            aHeader(),
            void,
            element(
                Ebml.SEGMENT,
                void,
                element(Ebml.INFO, void, element(Ebml.TIMESTAMP_SCALE, 1_000_000)),
                element(Ebml.TRACKS, void, aVideoTrack(void)),
                element(Ebml.CLUSTER, void, element(Ebml.TIMESTAMP, 0), void, simpleBlock()),
            ),
        )
        assertThat(readWebm(file).frames).hasSize(1)
    }

    @Test
    fun `alpha is found wherever it is in its group, with and without its ID`() {
        val block = element(Ebml.BLOCK, blockData(aKeyFrame()))
        val reference = element(Ebml.REFERENCE_BLOCK, 1)
        val alpha = joined(aKeyFrame(), byteArrayOf(9))
        val withoutId = element(Ebml.BLOCK_ADDITIONS, element(Ebml.BLOCK_MORE, element(Ebml.BLOCK_ADDITIONAL, alpha)))
        val dataFirst = element(Ebml.BLOCK_ADDITIONS, element(Ebml.BLOCK_MORE, element(Ebml.BLOCK_ADDITIONAL, alpha), element(Ebml.BLOCK_ADD_ID, 1)))
        listOf(
            joined(block, additions(alpha), reference),
            joined(block, reference, additions(alpha)),
            joined(additions(alpha), block),
            joined(block, withoutId),
            joined(block, dataFirst),
        ).forEach { group ->
            val clip = readWebm(aWebm(aCluster(element(Ebml.BLOCK_GROUP, group))))
            assertThat(clip.bytesOf(clip.frames.single().alpha)).isEqualTo(alpha)
        }
    }

    @Test
    fun `additions that aren't alpha are ignored`() {
        val other = element(Ebml.BLOCK_ADDITIONS, element(Ebml.BLOCK_MORE, element(Ebml.BLOCK_ADD_ID, 4), element(Ebml.BLOCK_ADDITIONAL, aKeyFrame())))
        val group = element(Ebml.BLOCK_GROUP, element(Ebml.BLOCK, blockData(aKeyFrame())), other)
        assertThat(readWebm(aWebm(aCluster(group))).frames.single().alpha).isNull()

        val opaqueTrack = element(Ebml.TRACKS, aVideoTrack(alphaMode(0)))
        assertThat(readWebm(aWebm(aCluster(blockWithAlpha()), tracks = opaqueTrack)).frames.single().alpha).isNull()
    }

    @Test
    fun `a block without alpha is opaque among blocks with alpha`() {
        val clip = readWebm(aWebm(aCluster(simpleBlock(0), blockWithAlpha(40), simpleBlock(80))))
        assertThat(clip.alphaPackets().map { it != null }).containsExactly(false, true, false).inOrder()
    }

    @Test
    fun `other tracks are left out, even with lacing`() {
        val sound = element(Ebml.TRACK_ENTRY, element(Ebml.TRACK_NUMBER, 1), element(Ebml.TRACK_TYPE, 2), element(Ebml.CODEC_ID, "A_OPUS"))
        val tracks = element(Ebml.TRACKS, sound, aVideoTrack(number = 2))
        val file = aWebm(aCluster(simpleBlock(track = 1, flags = 0x06), simpleBlock(track = 2)), tracks = tracks)
        assertThat(readWebm(file).frames).hasSize(1)
    }

    @Test
    fun `the first video track is played`() {
        val tracks = element(Ebml.TRACKS, aVideoTrack(number = 3), aVideoTrack(number = 4))
        val file = aWebm(aCluster(simpleBlock(track = 4), simpleBlock(track = 3), simpleBlock(track = 4)), tracks = tracks)
        assertThat(readWebm(file).frames).hasSize(1)
    }

    @Test
    fun `the container's colors count when all four parts are there`() {
        val matrix = element(Ebml.MATRIX, 9)
        val range = element(Ebml.RANGE, 2)
        val transfer = element(Ebml.TRANSFER, 1)
        val primaries = element(Ebml.PRIMARIES, 1)
        assertThat(colorsOf(element(Ebml.COLOUR, matrix, range, transfer, primaries))).isEqualTo(YuvColors(YuvMatrix.Bt2020, isFullRange = true))
        val fromKeyFrame = YuvColors(YuvMatrix.Bt709, isFullRange = false)
        assertThat(colorsOf(element(Ebml.COLOUR, matrix, range, transfer))).isEqualTo(fromKeyFrame)
        assertThat(colorsOf(element(Ebml.COLOUR, matrix, transfer, primaries))).isEqualTo(fromKeyFrame)
        assertThat(colorsOf(element(Ebml.COLOUR, element(Ebml.MATRIX, 2), range, transfer, primaries))).isEqualTo(fromKeyFrame)
    }

    @Test
    fun `the last picture lasts as long as its block says, else as the one before it`() {
        val lastBlock = element(Ebml.BLOCK_GROUP, element(Ebml.BLOCK, blockData(anInterFrame(), timestamp = 50)), element(Ebml.BLOCK_DURATION, 70))
        assertThat(readWebm(aWebm(aCluster(simpleBlock(0), lastBlock))).durationMs).isEqualTo(120)
        assertThat(readWebm(aWebm(aCluster(simpleBlock(0), simpleBlock(50, anInterFrame())))).durationMs).isEqualTo(100)
        assertThat(readWebm(aWebm(aCluster(simpleBlock(0)))).durationMs).isEqualTo(33)
    }

    @Test
    fun `late, equal and far timestamps don't stop the clip`() {
        val blocks = aCluster(simpleBlock(0), simpleBlock(0), simpleBlock(-500), simpleBlock(30_000))
        val farCluster = aCluster(simpleBlock(0), timestamp = 1L shl 60)
        val clip = readWebm(aWebm(blocks, farCluster))
        assertThat(clip.frames.map { it.startMs }).containsExactly(0L, 17L, 34L, 10_034L, 20_034L).inOrder()
        assertThat(clip.durationMs).isEqualTo(30_034)
    }

    @Test
    fun `timestamps are scaled, and a duration that lies is ignored`() {
        fun fileWithScale(scale: Long) = aHeader() + element(
            Ebml.SEGMENT,
            element(Ebml.INFO, element(Ebml.TIMESTAMP_SCALE, scale), element(Ebml.DURATION, 1)),
            element(Ebml.TRACKS, aVideoTrack()),
            aCluster(simpleBlock(0), simpleBlock(500), simpleBlock(1000)),
        )
        assertThat(readWebm(fileWithScale(100_000)).frames.map { it.startMs }).containsExactly(0L, 50L, 100L).inOrder()
        assertThat(readWebm(fileWithScale(1)).durationMs).isEqualTo(51)
        assertThat(readWebm(fileWithScale(1_000_000_000)).durationMs).isEqualTo(30_000)
        listOf(0L, 1_000_000_001L, Long.MAX_VALUE, -1L).forEach { assertRefused(fileWithScale(it)) }
    }

    @Test
    fun `files that aren't WebM with VP9 are refused`() {
        val segment = element(Ebml.SEGMENT, element(Ebml.TRACKS, aVideoTrack()), aCluster(simpleBlock()))
        assertThat(readWebm(aHeader() + segment).frames).hasSize(1)
        assertRefused(aHeader("matroska") + segment)
        assertRefused(element(Ebml.HEADER) + segment)
        assertRefused(segment)
        assertRefused(aHeader())
        assertRefused(ByteArray(0))
        assertRefused("GIF89a".toByteArray())
        listOf("V_VP8", "V_AV1", "").forEach { codec ->
            assertRefused(aWebm(aCluster(simpleBlock()), tracks = element(Ebml.TRACKS, aVideoTrack(codec = codec))))
        }
        assertRefused(aWebm(aCluster(simpleBlock()), tracks = element(Ebml.TRACKS)))
        assertRefused(aHeader() + element(Ebml.SEGMENT, aCluster(simpleBlock()), element(Ebml.TRACKS, aVideoTrack())))
        assertRefused(aWebm())
        assertRefused(aWebm(aCluster()))
    }

    @Test
    fun `broken blocks are refused`() {
        listOf(0x02, 0x04, 0x06).forEach { lacing -> assertRefused(aWebm(aCluster(simpleBlock(flags = lacing)))) }
        assertRefused(aWebm(aCluster(simpleBlock(packet = ByteArray(0)))))
        assertRefused(aWebm(aCluster(element(Ebml.SIMPLE_BLOCK, byteArrayOf(0x81.toByte(), 0)))))
        assertRefused(aWebm(aCluster(element(Ebml.SIMPLE_BLOCK))))
        assertRefused(aWebm(element(Ebml.CLUSTER, simpleBlock(), element(Ebml.TIMESTAMP, 0))))
        assertRefused(aWebm(aCluster(simpleBlock(), timestamp = Long.MAX_VALUE)))
        assertRefused(aWebm(aCluster(simpleBlock(), timestamp = -1)))
        assertRefused(aWebm(aCluster(blockWithAlpha(alpha = ByteArray(0)))))
        assertRefused(aWebm(aCluster(blockWithAlpha(alpha = anInterFrame()))))
        assertRefused(aWebm(aCluster(blockWithAlpha(alpha = aKeyFrame(width = 6)))))
    }

    @Test
    fun `a stream that doesn't start with a key frame is refused`() {
        listOf(anInterFrame(), anInterFrame(PictureSize(4, 4)), anIntraOnlyFrame(), aRepeatedFrame()).forEach { frame ->
            assertRefused(aWebm(aCluster(simpleBlock(packet = frame))))
            assertRefused(aWebm(aCluster(simpleBlock(packet = aSuperframe(frame, aKeyFrame())))))
            assertRefused(aWebm(aCluster(blockWithAlpha(alpha = frame))))
            assertThat(readWebm(aWebm(aCluster(simpleBlock(), simpleBlock(40, frame)))).frames).hasSize(2)
        }
    }

    @Test
    fun `later and hidden frames of another size are refused`() {
        val large = PictureSize(4096, 3072)
        listOf(
            aKeyFrame(large.width, large.height),
            aKeyFrame(width = 4, height = 6),
            anIntraOnlyFrame(large.width, large.height),
            anInterFrame(large),
        ).forEach { frame ->
            assertRefused(aWebm(aCluster(simpleBlock(), simpleBlock(40, frame))))
            assertRefused(aWebm(aCluster(simpleBlock(), simpleBlock(40, aSuperframe(frame, anInterFrame())))))
            assertRefused(aWebm(aCluster(simpleBlock(packet = aSuperframe(aKeyFrame(), frame, aKeyFrame())))))
            assertRefused(aWebm(aCluster(blockWithAlpha(), blockWithAlpha(40, anInterFrame(), aSuperframe(frame, anInterFrame())))))
        }
    }

    @Test
    fun `a superframe with a hidden frame of the same size is read`() {
        val clip = readWebm(aWebm(aCluster(simpleBlock(packet = aSuperframe(aKeyFrame(), anIntraOnlyFrame())), simpleBlock(40, aRepeatedFrame()))))
        assertThat(clip.frames).hasSize(2)
    }

    @Test
    fun `hidden frames count toward the pixels to decode`() {
        val keyFrame = aKeyFrame(1024, 1024)
        fun clipOf(count: Int) = aWebm(aCluster(*Array(count) { simpleBlock(it * 40, aSuperframe(keyFrame, keyFrame)) }))
        assertThat(readWebm(clipOf(300)).frameCount).isEqualTo(600)
        assertTooLong(clipOf(301))
        fun clipWithAlphaOf(count: Int) = aWebm(aCluster(*Array(count) { blockWithAlpha(it * 40, keyFrame, aSuperframe(keyFrame, keyFrame)) }))
        assertThat(readWebm(clipWithAlphaOf(300)).frameCount).isEqualTo(900)
        assertTooLong(clipWithAlphaOf(301))
    }

    @Test
    fun `the first picture of a clip that is too long can be read alone`() {
        val long = aWebm(aCluster(*Array(601) { blockWithAlpha(it) }))
        assertTooLong(long)
        val clip = readWebm(long, isFirstPictureOnly = true)
        assertThat(clip.frames).hasSize(1)
        assertThat(clip.alphaPackets()).doesNotContain(null)
        assertThat(readWebm(ballWebm(), isFirstPictureOnly = true).frames.single()).isEqualTo(readWebm(ballWebm()).frames.first())
        assertThrows(UnreadableStickerException::class.java) { readWebm(aWebm(aCluster(simpleBlock(packet = aKeyFrame(1025, 4)))), isFirstPictureOnly = true) }
    }

    @Test
    fun `sizes that lie are refused`() {
        val content = joined(element(Ebml.TRACKS, aVideoTrack()), aCluster(simpleBlock()))
        val block = blockData(aKeyFrame())
        listOf(1L, 100L, Int.MAX_VALUE.toLong(), 1L shl 32, 1L shl 55).forEach { extra ->
            assertRefused(aWebm(aCluster(sizedElement(Ebml.SIMPLE_BLOCK, block, sizeBytes = 8, claimedSize = block.size + extra))))
            assertRefused(aHeader() + sizedElement(Ebml.SEGMENT, content, sizeBytes = 8, claimedSize = content.size + extra))
        }
        val longId = byteArrayOf(0x08, 1, 1, 1, 1, 0x80.toByte())
        val longSize = byteArrayOf(0xEC.toByte(), 0, 0, 0, 0, 0, 0, 0, 0, 0)
        val longInteger = element(Ebml.INFO, element(Ebml.TIMESTAMP_SCALE, ByteArray(9)))
        listOf(longId, longSize, longInteger).forEach { assertRefused(aHeader() + element(Ebml.SEGMENT, it, content)) }
    }

    @Test
    fun `files over a limit are refused`() {
        fun clipOf(count: Int, width: Int, height: Int) = aWebm(aCluster(*Array(count) { simpleBlock(it, aKeyFrame(width, height)) }))
        assertThat(readWebm(clipOf(count = 600, width = 2, height = 2)).frames).hasSize(600)
        assertTooLong(clipOf(count = 601, width = 2, height = 2))
        assertThat(readWebm(clipOf(count = 600, width = 1024, height = 1024)).decodedPixels()).isEqualTo(1024L * 1024 * 600)
        assertTooLong(clipOf(count = 601, width = 1024, height = 1024))
        assertRefused(clipOf(count = 1, width = 1025, height = 16))
        assertRefused(clipOf(count = 1, width = 16, height = 65_536))
        assertRefused(clipOf(count = 1, width = 1, height = 16))

        val manyElements = joined(*Array(20_000) { element(Ebml.VOID) })
        assertRefused(aHeader() + element(Ebml.SEGMENT, manyElements, element(Ebml.TRACKS, aVideoTrack()), aCluster(simpleBlock())))

        val file = aWebm(aCluster(simpleBlock()))
        val space = 1024 * 1024 - file.size
        assertThat(readWebm(file + ByteArray(space)).frames).hasSize(1)
        assertRefused(file + ByteArray(space + 1))
    }

    @Test(timeout = 60_000)
    fun `a file cut anywhere is a clip or refused`() {
        listOf(ballWebm(), ffmpegWebm()).forEach { file ->
            for (length in file.indices) assertReadOrRefused(file.copyOf(length))
        }
    }

    @Test(timeout = 60_000)
    fun `a damaged file is a clip or refused`() {
        val random = Random(1)
        listOf(ballWebm(), ffmpegWebm(), aWebm(aCluster(blockWithAlpha(), simpleBlock(40)))).forEach { file ->
            repeat(3000) {
                val damaged = file.copyOf()
                repeat(random.nextInt(1, 8)) {
                    // Most of the structure is at the start of the file.
                    val reach = if (random.nextBoolean()) damaged.size else minOf(600, damaged.size)
                    damaged[random.nextInt(reach)] = random.nextInt().toByte()
                }
                assertReadOrRefused(damaged)
            }
        }
    }

    @Test(timeout = 60_000)
    fun `random bytes are a clip or refused, wherever they start`() {
        val random = Random(2)
        val tracks = element(Ebml.TRACKS, aVideoTrack(alphaMode()))
        repeat(3000) {
            val noise = random.nextBytes(random.nextInt(2000))
            assertReadOrRefused(noise)
            assertReadOrRefused(aHeader() + noise)
            assertReadOrRefused(aHeader() + elementOfUnknownSize(Ebml.SEGMENT, noise))
            assertReadOrRefused(aHeader() + elementOfUnknownSize(Ebml.SEGMENT, tracks, elementOfUnknownSize(Ebml.CLUSTER, noise)))
            assertReadOrRefused(aWebm(aCluster(element(Ebml.BLOCK_GROUP, noise))))
        }
    }

    private fun WebmClip.gaps() = frames.zipWithNext { frame, next -> next.startMs - frame.startMs }

    private fun WebmClip.bytesOf(range: ByteRange?) = range?.let { bytes.copyOfRange(it.offset, it.offset + it.size) }

    private fun colorsOf(colour: ByteArray): YuvColors {
        val tracks = element(Ebml.TRACKS, aVideoTrack(colour))
        return readWebm(aWebm(aCluster(simpleBlock(packet = aKeyFrame(colorSpace = 2))), tracks = tracks)).colors
    }

    private fun assertRefused(file: ByteArray) {
        assertThrows(UnreadableStickerException::class.java) { readWebm(file) }
    }

    private fun assertTooLong(file: ByteArray) {
        assertThrows(TooLongStickerException::class.java) { readWebm(file) }
    }

    /** Any other exception fails the test. */
    private fun assertReadOrRefused(file: ByteArray) {
        val clip = try {
            readWebm(file)
        } catch (ignored: TooLongStickerException) {
            readFirstPictureOrNull(file) ?: return
        } catch (ignored: UnreadableStickerException) {
            return
        }
        assertThat(minOf(clip.width, clip.height)).isAtLeast(2)
        assertThat(maxOf(clip.width, clip.height)).isAtMost(1024)
        assertThat(clip.frames.size).isAtMost(600)
        assertThat(clip.durationMs).isAtLeast(17L * clip.frames.size)
        assertThat(clip.durationMs).isAtMost(10_000L * clip.frames.size)
        (clip.colorPackets() + clip.alphaPackets().filterNotNull()).forEach {
            assertWithMessage("$it of ${file.size} bytes").that(it.size > 0 && it.offset >= 0 && it.size <= file.size - it.offset).isTrue()
        }
    }

    private fun readFirstPictureOrNull(file: ByteArray): WebmClip? = try {
        readWebm(file, isFirstPictureOnly = true)
    } catch (ignored: UnreadableStickerException) {
        null
    }
}
