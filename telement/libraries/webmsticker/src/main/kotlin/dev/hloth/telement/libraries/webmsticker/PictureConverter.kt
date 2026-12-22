/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

import android.graphics.Bitmap
import java.nio.ByteBuffer
import kotlin.math.min
import kotlin.math.roundToInt

private const val ROWS_AT_ONCE = 16
private const val OPAQUE = 0xFF
private const val FIXED_POINT_BITS = 16

/**
 * One plane of a decoded picture, for one thread at a time.
 * @param buffer its samples; the last row may end before its stride does.
 * @property rowStride the bytes from one row to the next.
 * @property pixelStride the bytes from one sample to the next.
 * @property left the column where the picture starts.
 * @property top the row where the picture starts.
 */
internal class PicturePlane(buffer: ByteBuffer, val rowStride: Int, val pixelStride: Int, val left: Int, val top: Int) {
    private val source = buffer.duplicate()

    /** Checks that the picture's samples are all in the buffer, as a decoder's numbers may be wrong. */
    fun requireSize(columns: Int, rows: Int) {
        val lastSample = (top + rows - 1L) * rowStride + (left + columns - 1L) * pixelStride
        if (pixelStride < 1 || minOf(left, top, rowStride) < 0 || lastSample >= source.limit()) {
            throw StickerDecodingException("The decoder gave a plane smaller than the picture")
        }
    }

    /** Copies a row with its pixel stride, so sample `x` is at `x * pixelStride`. */
    fun copyRow(row: Int, columns: Int, into: ByteArray, at: Int = 0) {
        source.position((top + row) * rowStride + left * pixelStride)
        source.get(into, at, (columns - 1) * pixelStride + 1)
    }
}

/** A decoded 4:2:0 picture, which its decoder lends for a moment. */
internal class YuvPicture(val y: PicturePlane, val u: PicturePlane, val v: PicturePlane) {
    /** Checks the luma, which Android promises to keep without gaps between its samples. */
    fun requireLumaSize(width: Int, height: Int) {
        if (y.pixelStride != 1) throw StickerDecodingException("The decoder gave a luma plane with gaps")
        y.requireSize(width, height)
    }

    /** Copies the luma of a picture of the alpha stream: each sample is a pixel's alpha as it is. */
    fun copyMask(width: Int, height: Int, into: ByteArray) {
        requireLumaSize(width, height)
        for (row in 0 until height) y.copyRow(row, width, into, at = row * width)
    }
}

/**
 * Turns a clip's decoded pictures into ARGB ones. Keeps its work arrays, so it serves one thread at a time.
 * @param clip the clip.
 * @param sampleSize 1 for the clip's own size, 2 for half of it.
 */
internal class PictureConverter(private val clip: WebmClip, private val sampleSize: Int) {
    val outputWidth = clip.width / sampleSize
    val outputHeight = clip.height / sampleSize

    // Half the picture rounded down: Android 7 leaves out the last chroma column and row of an odd size.
    private val chromaWidth = clip.width / 2
    private val chromaHeight = clip.height / 2
    private val colors = ColorTables(clip.colors)
    private val opaqueRow = ByteArray(clip.width) { OPAQUE.toByte() }
    private val lumaRows = Array(sampleSize) { ByteArray(clip.width) }
    private var uRow = ByteArray(chromaWidth)
    private var vRow = ByteArray(chromaWidth)
    private val pixels = IntArray(outputWidth * ROWS_AT_ONCE)

    fun draw(picture: YuvPicture, mask: ByteArray?, target: Bitmap) {
        for (row in 0 until outputHeight step ROWS_AT_ONCE) {
            val rowCount = min(ROWS_AT_ONCE, outputHeight - row)
            convertRows(picture, mask, row, rowCount, pixels)
            // Takes colors that aren't multiplied by their alpha yet.
            target.setPixels(pixels, 0, outputWidth, 0, row, outputWidth, rowCount)
        }
    }

    /** Converts [rowCount] rows of the output from [firstRow] on. [mask] has a byte for each pixel of the clip; null is opaque. */
    fun convertRows(picture: YuvPicture, mask: ByteArray?, firstRow: Int, rowCount: Int, into: IntArray) {
        prepareFor(picture)
        for (index in 0 until rowCount) {
            val row = firstRow + index
            val chromaRow = min(row * sampleSize / 2, chromaHeight - 1)
            picture.u.copyRow(chromaRow, chromaWidth, uRow)
            picture.v.copyRow(chromaRow, chromaWidth, vRow)
            for ((offset, lumaRow) in lumaRows.withIndex()) picture.y.copyRow(row * sampleSize + offset, clip.width, lumaRow)
            if (sampleSize == 1) {
                convertRow(picture, mask ?: opaqueRow, if (mask == null) 0 else row * clip.width, into, index * outputWidth)
            } else {
                convertHalfRow(picture, mask, row * 2 * clip.width, into, index * outputWidth)
            }
        }
    }

    private fun prepareFor(picture: YuvPicture) {
        picture.requireLumaSize(clip.width, clip.height)
        picture.u.requireSize(chromaWidth, chromaHeight)
        picture.v.requireSize(chromaWidth, chromaHeight)
        if (uRow.size != chromaWidth * picture.u.pixelStride) uRow = ByteArray(chromaWidth * picture.u.pixelStride)
        if (vRow.size != chromaWidth * picture.v.pixelStride) vRow = ByteArray(chromaWidth * picture.v.pixelStride)
    }

    private fun convertRow(picture: YuvPicture, alphas: ByteArray, alphaStart: Int, into: IntArray, at: Int) {
        val lumaRow = lumaRows[0]
        var red = 0
        var green = 0
        var blue = 0
        for (x in 0 until outputWidth) {
            val chromaColumn = x shr 1
            if (x and 1 == 0 && chromaColumn < chromaWidth) {
                val u = uRow.unsignedAt(chromaColumn * picture.u.pixelStride)
                val v = vRow.unsignedAt(chromaColumn * picture.v.pixelStride)
                red = colors.redOfV[v]
                green = colors.greenOfU[u] + colors.greenOfV[v]
                blue = colors.blueOfU[u]
            }
            val light = colors.light[lumaRow.unsignedAt(x)]
            into[at + x] = argb(alphas.unsignedAt(alphaStart + x), light + red, light + green, light + blue)
        }
    }

    /** Weighs the luma of the four pixels by their alpha, so what is transparent doesn't darken the edges. */
    private fun convertHalfRow(picture: YuvPicture, mask: ByteArray?, alphaStart: Int, into: IntArray, at: Int) {
        for (x in 0 until outputWidth) {
            var alphaSum = 0
            var weightedLuma = 0
            for (pixel in 0 until 4) {
                val column = x * 2 + (pixel and 1)
                val row = pixel shr 1
                val alpha = mask?.unsignedAt(alphaStart + row * clip.width + column) ?: OPAQUE
                alphaSum += alpha
                weightedLuma += alpha * lumaRows[row].unsignedAt(column)
            }
            into[at + x] = if (alphaSum == 0) {
                0
            } else {
                val u = uRow.unsignedAt(x * picture.u.pixelStride)
                val v = vRow.unsignedAt(x * picture.v.pixelStride)
                val light = colors.light[(weightedLuma + alphaSum / 2) / alphaSum]
                argb((alphaSum + 2) / 4, light + colors.redOfV[v], light + colors.greenOfU[u] + colors.greenOfV[v], light + colors.blueOfU[u])
            }
        }
    }
}

/** What each value of a sample adds to a channel, in fixed point. */
private class ColorTables(colors: YuvColors) {
    val light: IntArray
    val redOfV: IntArray
    val greenOfU: IntArray
    val greenOfV: IntArray
    val blueOfU: IntArray

    init {
        val kr = colors.matrix.kr
        val kb = colors.matrix.kb
        val kg = 1 - kr - kb
        val lumaScale = if (colors.isFullRange) 1.0 else 255.0 / 219
        val chromaScale = if (colors.isFullRange) 1.0 else 255.0 / 224
        val black = if (colors.isFullRange) 0 else 16
        // Half a step more, so that dropping the fraction rounds.
        light = IntArray(256) { fixed(lumaScale * (it - black) + 0.5) }
        redOfV = IntArray(256) { fixed(chromaScale * (it - 128) * 2 * (1 - kr)) }
        greenOfU = IntArray(256) { fixed(-chromaScale * (it - 128) * 2 * (1 - kb) * kb / kg) }
        greenOfV = IntArray(256) { fixed(-chromaScale * (it - 128) * 2 * (1 - kr) * kr / kg) }
        blueOfU = IntArray(256) { fixed(chromaScale * (it - 128) * 2 * (1 - kb)) }
    }

    private fun fixed(value: Double) = (value * (1 shl FIXED_POINT_BITS)).roundToInt()
}

private fun ByteArray.unsignedAt(index: Int) = this[index].toInt() and 0xFF

private fun argb(alpha: Int, red: Int, green: Int, blue: Int) = alpha shl 24 or (red.toChannel() shl 16) or (green.toChannel() shl 8) or blue.toChannel()

private fun Int.toChannel() = (this shr FIXED_POINT_BITS).coerceIn(0, 255)
