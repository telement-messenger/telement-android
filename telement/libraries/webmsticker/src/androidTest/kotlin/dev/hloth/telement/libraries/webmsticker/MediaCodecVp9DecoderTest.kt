/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.util.zip.CRC32

/** The checksums of a picture's planes in FFmpeg. VP9 is exact, so a decoder that gives others changed the picture. */
private class Checksums(val y: String, val u: String, val v: String, val alpha: String)

private val ballPictures = mapOf(
    0 to Checksums("ac9d8bd5", "272c5c5c", "f5ea462f", "948fdf05"),
    15 to Checksums("6611ae1a", "8ed4f013", "51b3df86", "276cedf1"),
    29 to Checksums("6758fcca", "d13de434", "9dda9cd0", "2bb42914"),
)
private val ffmpegPictures = mapOf(
    0 to Checksums("e32b6647", "5c047263", "ebe6bb51", "e523137f"),
    15 to Checksums("65c467ff", "94dd7ebd", "cb943d1d", "e523137f"),
    29 to Checksums("e5d4412a", "94a9f3d1", "0b91e98e", "e523137f"),
)
private val oddLumas = mapOf(0 to "c6ea6254", 15 to "b90054ad", 29 to "9c1756b4")
private const val ODD_ALPHA = "e5cd2a4b"
private const val BALL = "ball.webm"

/** Run by hand on a phone or an emulator, with no other app playing video. */
@RunWith(AndroidJUnit4::class)
class MediaCodecVp9DecoderTest {
    @Test
    fun everyDecoderGivesThePicturesAsTheyAre() = forEachDecoder { codecName ->
        for ((name, expected) in listOf(BALL to ballPictures, "ffmpeg-160x120.webm" to ffmpegPictures)) {
            val clip = readWebm(resource(name))
            MediaCodecVp9Decoder.open(codecName, clip).use { decoder ->
                // Twice, as a playing sticker starts over with the same decoder.
                repeat(2) { round ->
                    val alphas = decoder.decode(clip.alphaPackets()) { it.y.checksum(clip.width, clip.height) }
                    val colors = decoder.decode(clip.colorPackets()) {
                        listOf(
                            it.y.checksum(clip.width, clip.height),
                            it.u.checksum(clip.width / 2, clip.height / 2),
                            it.v.checksum(clip.width / 2, clip.height / 2),
                        )
                    }
                    assertWithMessage("$codecName, round $round").that(alphas.keys).isEqualTo(clip.frames.indices.toSet())
                    assertWithMessage("$codecName, round $round").that(colors.keys).isEqualTo(clip.frames.indices.toSet())
                    for ((number, picture) in expected) {
                        assertWithMessage("$codecName, picture $number, round $round").that(colors[number]).isEqualTo(listOf(picture.y, picture.u, picture.v))
                        assertWithMessage("$codecName, alpha $number, round $round").that(alphas[number]).isEqualTo(picture.alpha)
                    }
                }
            }
        }
    }

    @Test
    fun anOddSizeIsDecodedOrRefusedAtTheStart() = forEachDecoder { codecName ->
        val clip = readWebm(resource("ffmpeg-161x121.webm"))
        val decoder = try {
            MediaCodecVp9Decoder.open(codecName, clip)
        } catch (e: NoDecoderException) {
            println("$codecName refuses 161x121 on API ${Build.VERSION.SDK_INT}: ${e.cause}")
            return@forEachDecoder
        }
        decoder.use {
            val alphas = it.decode(clip.alphaPackets()) { picture -> picture.y.checksum(clip.width, clip.height) }
            val lumas = it.decode(clip.colorPackets()) { picture -> picture.y.checksum(clip.width, clip.height) }
            for ((number, luma) in oddLumas) {
                assertWithMessage("$codecName, picture $number").that(lumas[number]).isEqualTo(luma)
                assertWithMessage("$codecName, alpha $number").that(alphas[number]).isEqualTo(ODD_ALPHA)
            }
        }
    }

    @Test
    fun aDamagedPacketIsAnErrorOfTheFile() = forEachDecoder { codecName ->
        val bytes = resource(BALL)
        val packets = readWebm(bytes).colorPackets()
        for (index in 1 until packets.size) bytes.fill(-1, packets[index].offset, packets[index].offset + packets[index].size)
        val clip = readWebm(bytes)
        MediaCodecVp9Decoder.open(codecName, clip).use { decoder ->
            val failure = try {
                decoder.decode(clip.colorPackets()) { it.y.checksum(clip.width, clip.height) }
                null
            } catch (e: WebmStickerException) {
                e
            }
            println("$codecName on damaged packets: $failure, ${failure?.cause}")
            // Some decoders leave the damaged pictures out instead.
            if (failure != null) assertThat(failure).isInstanceOf(StickerDecodingException::class.java)
        }
    }

    /** The unit tests' file. */
    private fun resource(name: String): ByteArray {
        val classLoader = checkNotNull(javaClass.classLoader)
        val stream = checkNotNull(classLoader.getResourceAsStream(name)) { "No $name" }
        return stream.use { it.readBytes() }
    }

    private fun forEachDecoder(test: suspend (codecName: String) -> Unit) {
        val names = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .filter { info -> !info.isEncoder && info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_VP9, ignoreCase = true) } }
            .map { it.name }
        assertThat(names).isNotEmpty()
        assertThat(names).containsAtLeastElementsIn(vp9DecoderNames())
        runBlocking { names.forEach { test(it) } }
    }

    private suspend fun <T> Vp9Decoder.decode(packets: List<ByteRange?>, read: (YuvPicture) -> T): Map<Int, T> {
        val results = mutableMapOf<Int, T>()
        start(packets)
        do {
            val number = next { number, picture -> results[number] = read(picture) }
        } while (number != null)
        return results
    }

    private fun PicturePlane.checksum(columns: Int, rows: Int): String {
        requireSize(columns, rows)
        val row = ByteArray(columns * pixelStride)
        val crc = CRC32()
        for (index in 0 until rows) {
            copyRow(index, columns, row)
            for (column in 0 until columns) crc.update(row[column * pixelStride].toInt())
        }
        return "%08x".format(null, crc.value)
    }
}
