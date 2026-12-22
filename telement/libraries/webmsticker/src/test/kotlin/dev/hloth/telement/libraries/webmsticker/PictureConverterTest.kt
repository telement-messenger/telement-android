/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

import android.graphics.Bitmap
import android.graphics.Color
import com.google.common.truth.Truth.assertThat
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Assert.assertThrows
import org.junit.Test
import java.nio.ByteBuffer
import kotlin.math.abs

private val bt601 = YuvColors(YuvMatrix.Bt601, isFullRange = false)
private val fullBt601 = YuvColors(YuvMatrix.Bt601, isFullRange = true)
private val bt709 = YuvColors(YuvMatrix.Bt709, isFullRange = false)
private val fullBt709 = YuvColors(YuvMatrix.Bt709, isFullRange = true)

class PictureConverterTest : RobolectricTest() {
    @Test
    fun `black, white and the primaries keep their color in every matrix and range`() {
        listOf(
            Triple(bt601, Triple(16, 128, 128), Color.BLACK),
            Triple(bt601, Triple(235, 128, 128), Color.WHITE),
            Triple(bt601, Triple(81, 90, 240), Color.RED),
            Triple(bt601, Triple(145, 54, 34), Color.GREEN),
            Triple(bt601, Triple(41, 240, 110), Color.BLUE),
            Triple(fullBt601, Triple(0, 128, 128), Color.BLACK),
            Triple(fullBt601, Triple(255, 128, 128), Color.WHITE),
            Triple(fullBt601, Triple(76, 85, 255), Color.RED),
            Triple(fullBt601, Triple(150, 44, 21), Color.GREEN),
            Triple(fullBt601, Triple(29, 255, 107), Color.BLUE),
            Triple(bt709, Triple(16, 128, 128), Color.BLACK),
            Triple(bt709, Triple(235, 128, 128), Color.WHITE),
            Triple(bt709, Triple(63, 102, 240), Color.RED),
            Triple(bt709, Triple(173, 42, 26), Color.GREEN),
            Triple(bt709, Triple(32, 240, 118), Color.BLUE),
            Triple(fullBt709, Triple(54, 99, 255), Color.RED),
            Triple(fullBt709, Triple(182, 30, 12), Color.GREEN),
            Triple(fullBt709, Triple(18, 255, 116), Color.BLUE),
        ).forEach { (colors, yuv, expected) ->
            val picture = aPicture(4, 4, y = { _, _ -> yuv.first }, u = { _, _ -> yuv.second }, v = { _, _ -> yuv.third })
            for (sampleSize in 1..2) convert(picture, aClip(4, 4, colors), sampleSize = sampleSize).forEach { it.assertIsAbout(expected) }
        }
    }

    @Test
    fun `the mask is the alpha as it is, over colors that keep their strength`() {
        val mask = ByteArray(16) { (it * 17).toByte() }
        val pixels = convert(aPicture(4, 4, y = { _, _ -> 235 }), aClip(4, 4), mask)
        assertThat(pixels.map { Color.alpha(it) }).isEqualTo(List(16) { it * 17 })
        assertThat(pixels.map { it or (0xFF shl 24) }.toSet()).containsExactly(Color.WHITE)
    }

    @Test
    fun `strides, gaps between samples and a crop don't change the picture`() {
        val size = 8
        val expected = convert(aGradient(size, size), aClip(size, size)).toList()
        listOf(
            aGradient(size, size, chromaPixelStride = 2),
            aGradient(size, size, padding = 24),
            aGradient(size, size, chromaPixelStride = 2, padding = 5, left = 2, top = 4),
        ).forEach { picture ->
            assertThat(convert(picture, aClip(size, size)).toList()).isEqualTo(expected)
        }
    }

    @Test
    fun `an odd size repeats the last whole chroma column and row`() {
        // The decoders of Android 7 don't write the last chroma sample of an odd size, so reading it would show here.
        val chroma = { column: Int, row: Int -> if (column == 2 || row == 2) 255 else 60 + column * 20 + row * 10 }
        val pixels = convert(aPicture(5, 5, u = chroma, v = chroma), aClip(5, 5))
        for (row in 0 until 5) assertThat(pixels[row * 5 + 4]).isEqualTo(pixels[row * 5 + 3])
        for (column in 0 until 5) assertThat(pixels[4 * 5 + column]).isEqualTo(pixels[3 * 5 + column])
        assertThat(convert(aPicture(5, 5, u = chroma, v = chroma), aClip(5, 5), sampleSize = 2)).hasLength(4)
    }

    @Test
    fun `half the size averages the alpha, and transparent pixels don't darken the edges`() {
        // White where it is opaque, black where it is transparent.
        val picture = aPicture(4, 2, y = { column, _ -> if (column == 0) 235 else 16 })
        val mask = byteArrayOf(-1, 0, 0, 0, -1, 0, 0, 0)
        assertThat(convert(picture, aClip(4, 2), mask, sampleSize = 2).toList()).containsExactly(Color.argb(128, 255, 255, 255), 0).inOrder()
    }

    @Test
    fun `a plane that is too small is an error, not a crash`() {
        val clip = aClip(4, 4)
        fun plane(size: Int, rowStride: Int = 4, pixelStride: Int = 1, left: Int = 0, top: Int = 0) =
            PicturePlane(ByteBuffer.allocateDirect(size), rowStride, pixelStride, left, top)
        val luma = plane(16)
        val chroma = plane(16)
        listOf(
            YuvPicture(plane(15), chroma, chroma),
            YuvPicture(plane(32, rowStride = 8, pixelStride = 2), chroma, chroma),
            YuvPicture(plane(16, top = 1), chroma, chroma),
            YuvPicture(plane(16, left = -1), chroma, chroma),
            YuvPicture(plane(16, rowStride = Int.MAX_VALUE), chroma, chroma),
            YuvPicture(plane(16, rowStride = -4), chroma, chroma),
            YuvPicture(luma, plane(5), chroma),
            YuvPicture(luma, chroma, plane(16, pixelStride = 0)),
            YuvPicture(luma, chroma, plane(16, pixelStride = Int.MAX_VALUE)),
        ).forEach { picture ->
            assertThrows(StickerDecodingException::class.java) { convert(picture, clip) }
        }
        assertThrows(StickerDecodingException::class.java) { YuvPicture(plane(15), chroma, chroma).copyMask(4, 4, ByteArray(16)) }
    }

    @Test
    fun `the luma of the alpha stream is copied without its padding`() {
        val picture = aPicture(3, 2, y = { column, row -> row * 3 + column + 200 }, padding = 13, left = 2, top = 2)
        val mask = ByteArray(3 * 2)
        picture.copyMask(3, 2, mask)
        assertThat(mask.map { it.toInt() and 0xFF }).containsExactly(200, 201, 202, 203, 204, 205).inOrder()
    }

    @Test
    fun `a bitmap gets every row`() {
        val width = 6
        val height = 35
        val picture = aPicture(width, height, y = { _, row -> 16 + row * 4 })
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        PictureConverter(aClip(width, height), sampleSize = 1).draw(picture, mask = null, bitmap)
        val expected = convert(picture, aClip(width, height))
        for (row in 0 until height) assertThat(bitmap.getPixel(width - 1, row)).isEqualTo(expected[row * width])
    }

    private fun aClip(width: Int, height: Int, colors: YuvColors = bt601) =
        WebmClip(ByteArray(0), width, height, colors, frames = emptyList(), durationMs = 0, frameCount = 0)

    private fun aGradient(width: Int, height: Int, chromaPixelStride: Int = 1, padding: Int = 0, left: Int = 0, top: Int = 0) = aPicture(
        width = width,
        height = height,
        y = { column, row -> 20 + row * 20 + column * 3 },
        u = { column, row -> 30 + column * 40 + row * 5 },
        v = { column, row -> 220 - column * 30 - row * 7 },
        chromaPixelStride = chromaPixelStride,
        padding = padding,
        left = left,
        top = top,
    )

    /** A picture whose samples outside of it are 255, and whose last rows end with their last sample. */
    private fun aPicture(
        width: Int,
        height: Int,
        y: (column: Int, row: Int) -> Int = { _, _ -> 128 },
        u: (column: Int, row: Int) -> Int = { _, _ -> 128 },
        v: (column: Int, row: Int) -> Int = { _, _ -> 128 },
        chromaPixelStride: Int = 1,
        padding: Int = 0,
        left: Int = 0,
        top: Int = 0,
    ): YuvPicture {
        fun plane(columns: Int, rows: Int, pixelStride: Int, firstColumn: Int, firstRow: Int, sample: (Int, Int) -> Int): PicturePlane {
            val rowStride = (firstColumn + columns) * pixelStride + padding
            val buffer = ByteBuffer.allocateDirect((firstRow + rows - 1) * rowStride + (firstColumn + columns - 1) * pixelStride + 1)
            for (index in 0 until buffer.capacity()) buffer.put(index, -1)
            for (row in 0 until rows) {
                for (column in 0 until columns) {
                    buffer.put((firstRow + row) * rowStride + (firstColumn + column) * pixelStride, sample(column, row).toByte())
                }
            }
            return PicturePlane(buffer, rowStride, pixelStride, firstColumn, firstRow)
        }
        val chromaWidth = (width + 1) / 2
        val chromaHeight = (height + 1) / 2
        return YuvPicture(
            y = plane(width, height, pixelStride = 1, left, top, y),
            u = plane(chromaWidth, chromaHeight, chromaPixelStride, left / 2, top / 2, u),
            v = plane(chromaWidth, chromaHeight, chromaPixelStride, left / 2, top / 2, v),
        )
    }

    private fun convert(picture: YuvPicture, clip: WebmClip, mask: ByteArray? = null, sampleSize: Int = 1): IntArray {
        val converter = PictureConverter(clip, sampleSize)
        val pixels = IntArray(converter.outputWidth * converter.outputHeight)
        converter.convertRows(picture, mask, firstRow = 0, rowCount = converter.outputHeight, into = pixels)
        return pixels
    }

    private fun Int.assertIsAbout(expected: Int) {
        val channels = listOf(Color::alpha, Color::red, Color::green, Color::blue)
        val differences = channels.map { abs(it(this) - it(expected)) }
        assertThat(differences.max()).isAtMost(1)
    }
}
