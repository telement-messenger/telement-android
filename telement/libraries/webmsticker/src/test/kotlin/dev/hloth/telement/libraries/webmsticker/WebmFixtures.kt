/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

import java.io.ByteArrayOutputStream

/** Made by Telement Desktop: 512x300, 30 blocks with alpha, BT.709 full range. */
internal fun ballWebm() = resource("ball.webm")

/** Made with FFmpeg's libvpx-vp9: 160x120, 30 blocks with alpha, a segment of unknown size and no known colors. */
internal fun ffmpegWebm() = resource("ffmpeg-160x120.webm")

/** As [ffmpegWebm], but 161x121. */
internal fun oddFfmpegWebm() = resource("ffmpeg-161x121.webm")

private fun resource(name: String): ByteArray {
    val classLoader = checkNotNull(ByteRange::class.java.classLoader)
    val stream = checkNotNull(classLoader.getResourceAsStream(name)) { "No $name" }
    return stream.use { it.readBytes() }
}

internal object Ebml {
    const val HEADER = 0x1A45DFA3
    const val DOC_TYPE = 0x4282
    const val SEGMENT = 0x18538067
    const val INFO = 0x1549A966
    const val TIMESTAMP_SCALE = 0x2AD7B1
    const val DURATION = 0x4489
    const val TRACKS = 0x1654AE6B
    const val TRACK_ENTRY = 0xAE
    const val TRACK_NUMBER = 0xD7
    const val TRACK_TYPE = 0x83
    const val CODEC_ID = 0x86
    const val VIDEO = 0xE0
    const val ALPHA_MODE = 0x53C0
    const val COLOUR = 0x55B0
    const val MATRIX = 0x55B1
    const val RANGE = 0x55B9
    const val TRANSFER = 0x55BA
    const val PRIMARIES = 0x55BB
    const val CLUSTER = 0x1F43B675
    const val TIMESTAMP = 0xE7
    const val SIMPLE_BLOCK = 0xA3
    const val BLOCK_GROUP = 0xA0
    const val BLOCK = 0xA1
    const val REFERENCE_BLOCK = 0xFB
    const val BLOCK_DURATION = 0x9B
    const val BLOCK_ADDITIONS = 0x75A1
    const val BLOCK_MORE = 0xA6
    const val BLOCK_ADD_ID = 0xEE
    const val BLOCK_ADDITIONAL = 0xA5
    const val VOID = 0xEC
    const val CUES = 0x1C53BB6B
}

/** An element whose size takes [sizeBytes] bytes. [claimedSize] may lie about it. */
internal fun sizedElement(id: Int, data: ByteArray, sizeBytes: Int = 4, claimedSize: Long = data.size.toLong()): ByteArray {
    val size = ByteArray(sizeBytes) { (claimedSize shr 8 * (sizeBytes - 1 - it)).toByte() }
    size[0] = (size[0].toInt() or (0x100 shr sizeBytes)).toByte()
    return idBytes(id) + size + data
}

internal fun element(id: Int, vararg children: ByteArray) = sizedElement(id, joined(*children))

internal fun element(id: Int, value: Long) = sizedElement(id, ByteArray(8) { (value shr 8 * (7 - it)).toByte() })

internal fun element(id: Int, text: String) = sizedElement(id, text.toByteArray())

internal fun elementOfUnknownSize(id: Int, vararg children: ByteArray) = idBytes(id) + 0xFF.toByte() + joined(*children)

internal fun joined(vararg parts: ByteArray): ByteArray = ByteArrayOutputStream().apply { parts.forEach { write(it) } }.toByteArray()

private fun idBytes(id: Int): ByteArray {
    val length = (Int.SIZE_BITS - id.countLeadingZeroBits() + 7) / 8
    return ByteArray(length) { (id shr 8 * (length - 1 - it)).toByte() }
}

/** The data of a block: its track, its timestamp in its cluster, its flags and its packet. */
internal fun blockData(packet: ByteArray, timestamp: Int = 0, track: Int = 1, flags: Int = 0): ByteArray {
    return byteArrayOf((0x80 or track).toByte(), (timestamp shr 8).toByte(), timestamp.toByte(), flags.toByte()) + packet
}

internal fun simpleBlock(timestamp: Int = 0, packet: ByteArray = aKeyFrame(), track: Int = 1, flags: Int = 0): ByteArray {
    return element(Ebml.SIMPLE_BLOCK, blockData(packet, timestamp, track, flags))
}

internal fun blockWithAlpha(timestamp: Int = 0, packet: ByteArray = aKeyFrame(), alpha: ByteArray = aKeyFrame()): ByteArray {
    return element(Ebml.BLOCK_GROUP, element(Ebml.BLOCK, blockData(packet, timestamp)), additions(alpha))
}

internal fun additions(alpha: ByteArray): ByteArray {
    return element(Ebml.BLOCK_ADDITIONS, element(Ebml.BLOCK_MORE, element(Ebml.BLOCK_ADD_ID, 1), element(Ebml.BLOCK_ADDITIONAL, alpha)))
}

/** The header of a VP9 key frame, followed by a byte that nothing reads. */
internal fun aKeyFrame(width: Int = 4, height: Int = 4, colorSpace: Int = 0, isFullRange: Boolean = false, profile: Int = 0, syncCode: Int = 0x498342) = bits(
    2 to 2,
    profile to 2,
    // Not an earlier frame, a key frame, shown, not error resilient.
    0b0010 to 4,
    syncCode to 24,
    colorSpace to 3,
    (if (isFullRange) 1 else 0) to 1,
    width - 1 to 16,
    height - 1 to 16,
)

/** The header of a frame that keeps the size of the frame it refers to, or sets its own [size]. */
internal fun anInterFrame(size: PictureSize? = null): ByteArray {
    val start = arrayOf(2 to 2, 0 to 2, 0b0110 to 4, 0 to 2, 0 to 8, 0 to 12)
    return if (size == null) bits(*start, 0b01 to 2) else bits(*start, 0 to 3, size.width - 1 to 16, size.height - 1 to 16)
}

/** The header of a hidden frame that refers to no other. */
internal fun anIntraOnlyFrame(width: Int = 4, height: Int = 4) =
    bits(2 to 2, 0 to 2, 0b0100 to 4, 1 to 1, 0 to 2, 0x498342 to 24, 0 to 8, width - 1 to 16, height - 1 to 16)

/** A frame that shows an earlier one. */
internal fun aRepeatedFrame() = byteArrayOf(0x88.toByte())

/** Several frames in one packet. [claimedSizes] may lie about them. */
internal fun aSuperframe(vararg frames: ByteArray, claimedSizes: List<Int> = frames.map { it.size }): ByteArray {
    val marker = byteArrayOf((0xC0 or (1 shl 3) or claimedSizes.size - 1).toByte())
    val sizes = claimedSizes.map { byteArrayOf(it.toByte(), (it shr 8).toByte()) }
    return joined(*frames, marker, *sizes.toTypedArray(), marker)
}

/** The bits of each value, by its count of bits, then a byte of zeros. */
internal fun bits(vararg fields: Pair<Int, Int>): ByteArray {
    val bits = fields.joinToString("") { (value, count) -> value.toString(radix = 2).padStart(count, '0').takeLast(count) }
    return bits.chunked(8) { it.padEnd(8, '0').toString().toInt(radix = 2).toByte() }.toByteArray() + 0
}

internal fun aHeader(docType: String = "webm") = element(Ebml.HEADER, element(Ebml.DOC_TYPE, docType))

internal fun aVideoTrack(vararg video: ByteArray, number: Long = 1, codec: String = "V_VP9"): ByteArray {
    return element(
        Ebml.TRACK_ENTRY,
        element(Ebml.TRACK_NUMBER, number),
        element(Ebml.TRACK_TYPE, 1),
        element(Ebml.CODEC_ID, codec),
        element(Ebml.VIDEO, *video),
    )
}

internal fun alphaMode(value: Long = 1) = element(Ebml.ALPHA_MODE, value)

internal fun aCluster(vararg blocks: ByteArray, timestamp: Long = 0) = element(Ebml.CLUSTER, element(Ebml.TIMESTAMP, timestamp), *blocks)

internal fun aWebm(vararg clusters: ByteArray, tracks: ByteArray = element(Ebml.TRACKS, aVideoTrack(alphaMode()))): ByteArray {
    return aHeader() + element(Ebml.SEGMENT, tracks, *clusters)
}
