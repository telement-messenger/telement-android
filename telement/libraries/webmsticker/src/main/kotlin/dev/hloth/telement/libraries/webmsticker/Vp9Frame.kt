/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

private const val FRAME_MARKER = 2
private const val SYNC_CODE = 0x498342
private const val RGB = 7
private const val INDEX_MARKER = 0xC0
private const val INDEX_MARKER_MASK = 0xE0

/** The size of an index of a single frame, whose size takes at most three bytes in a sticker's file. */
internal const val MAX_SUPERFRAME_INDEX_BYTES = 5

/** The luma weights of red and blue in a color matrix. */
internal enum class YuvMatrix(val kr: Double, val kb: Double) {
    Bt601(0.299, 0.114),
    Bt709(0.2126, 0.0722),
    Bt2020(0.2627, 0.0593),
}

internal data class YuvColors(val matrix: YuvMatrix, val isFullRange: Boolean)

internal data class PictureSize(val width: Int, val height: Int)

/**
 * What the header of a VP9 frame says. [size] is null when the frame keeps the size of the frames it refers to, and
 * [colors] is null when it doesn't know them.
 */
internal data class Vp9Frame(val isKeyFrame: Boolean, val size: PictureSize?, val colors: YuvColors?)

/** Reads the header of an 8-bit 4:2:0 (profile 0) frame. */
internal fun readVp9Frame(bytes: ByteArray, frame: ByteRange): Vp9Frame {
    val bits = BitReader(bytes, frame)
    if (bits.read(2) != FRAME_MARKER) throw UnreadableStickerException("Not a VP9 frame")
    if (bits.read(2) != 0) throw UnreadableStickerException("Not VP9 profile 0")
    val showsEarlierFrame = bits.readFlag()
    if (showsEarlierFrame) return Vp9Frame(isKeyFrame = false, size = null, colors = null)
    val isKeyFrame = !bits.readFlag()
    val isShown = bits.readFlag()
    val isErrorResilient = bits.readFlag()
    if (isKeyFrame) {
        bits.readSyncCode()
        val colors = bits.readColors()
        return Vp9Frame(isKeyFrame = true, size = bits.readSize(), colors = colors)
    }
    val isIntraOnly = !isShown && bits.readFlag()
    // How it resets the contexts, then which of the eight kept frames it replaces.
    if (!isErrorResilient) bits.read(2)
    if (isIntraOnly) bits.readSyncCode()
    bits.read(8)
    if (isIntraOnly) return Vp9Frame(isKeyFrame = false, size = bits.readSize(), colors = null)
    // The three frames it refers to, then which of them has its size.
    bits.read(3 * 4)
    val hasSizeOfReference = (0 until 3).any { bits.readFlag() }
    return Vp9Frame(isKeyFrame = false, size = if (hasSizeOfReference) null else bits.readSize(), colors = null)
}

/** The frames of a packet: a superframe holds hidden ones too, and ends with an index of their sizes. */
internal fun splitVp9Packet(bytes: ByteArray, packet: ByteRange): List<ByteRange> {
    if (!hasSuperframeIndex(bytes, packet)) return listOf(packet)
    val end = packet.offset + packet.size
    val marker = bytes[end - 1].toInt()
    val frameCount = (marker and 7) + 1
    val sizeBytes = (marker shr 3 and 3) + 1
    val indexStart = end - 2 - frameCount * sizeBytes
    if (indexStart <= packet.offset || bytes[indexStart].toInt() != marker) throw UnreadableStickerException("A broken superframe index")
    var start = packet.offset
    return List(frameCount) { number ->
        var size = 0L
        for (index in 0 until sizeBytes) {
            size = size or (bytes[indexStart + 1 + number * sizeBytes + index].toLong() and 0xFF shl Byte.SIZE_BITS * index)
        }
        if (size == 0L || size > indexStart - start) throw UnreadableStickerException("A superframe index that lies")
        ByteRange(start, size.toInt()).also { start += it.size }
    }
}

/**
 * The index to append to a packet so that libvpx decodes only its first frame, or null when it has an index. Without
 * one, libvpx also decodes whatever follows the frame, which [readVp9Frame] can't find or check.
 */
internal fun createSuperframeIndex(bytes: ByteArray, packet: ByteRange): ByteArray? {
    if (hasSuperframeIndex(bytes, packet)) return null
    val sizeBytes = (Int.SIZE_BITS - packet.size.countLeadingZeroBits() + 7) / 8
    val marker = (INDEX_MARKER or (sizeBytes - 1 shl 3)).toByte()
    val size = ByteArray(sizeBytes) { (packet.size shr Byte.SIZE_BITS * it).toByte() }
    return byteArrayOf(marker) + size + marker
}

private fun hasSuperframeIndex(bytes: ByteArray, packet: ByteRange): Boolean {
    return bytes[packet.offset + packet.size - 1].toInt() and INDEX_MARKER_MASK == INDEX_MARKER
}

private fun BitReader.readFlag() = read(1) == 1

private fun BitReader.readSyncCode() {
    if (read(24) != SYNC_CODE) throw UnreadableStickerException("A VP9 frame without its sync code")
}

private fun BitReader.readColors(): YuvColors? {
    val matrix = when (read(3)) {
        0 -> null
        2 -> YuvMatrix.Bt709
        5 -> YuvMatrix.Bt2020
        RGB -> throw UnreadableStickerException("RGB in VP9 profile 0")
        else -> YuvMatrix.Bt601
    }
    val isFullRange = readFlag()
    return matrix?.let { YuvColors(it, isFullRange) }
}

private fun BitReader.readSize(): PictureSize {
    val width = read(16) + 1
    return PictureSize(width, height = read(16) + 1)
}

private class BitReader(private val bytes: ByteArray, private val range: ByteRange) {
    private var position = 0

    fun read(count: Int): Int {
        if (count > range.size * Byte.SIZE_BITS - position) throw UnreadableStickerException("A VP9 frame that is too short")
        var value = 0
        repeat(count) {
            val byte = bytes[range.offset + position / Byte.SIZE_BITS].toInt()
            value = value shl 1 or (byte shr 7 - position % Byte.SIZE_BITS and 1)
            position++
        }
        return value
    }
}
