/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

/** The largest file that plays as a sticker, or shows a picture at all. */
const val MAX_WEBM_STICKER_BYTES = 1024 * 1024

private const val MAX_BLOCKS = 600
private const val MAX_SIDE = 1024
private val allowedSides = 2..MAX_SIDE

// What the longest clip of the largest pictures takes, so it stops only files with too many hidden frames.
private const val MAX_DECODED_PIXELS = 1L * MAX_SIDE * MAX_SIDE * MAX_BLOCKS

private const val MAX_TIMESTAMP = Long.MAX_VALUE / 4
private const val MAX_TIMESTAMP_SCALE = 1_000_000_000L
private const val NS_PER_MS = 1_000_000L

// The time of a frame on a 60 Hz screen: a faster clip would always be late there, as if the phone couldn't keep up.
private const val MIN_GAP_NS = 17 * NS_PER_MS
private const val DEFAULT_GAP_NS = 33 * NS_PER_MS
private const val MAX_GAP_NS = 10_000 * NS_PER_MS

private const val VIDEO_TRACK = 1L
private const val ALPHA_BLOCK = 1L
private const val LACING = 0x06
private const val UNSPECIFIED_COLOR = 2L
private const val LIMITED_RANGE = 1L
private const val FULL_RANGE = 2L

private object Ids {
    const val EBML = 0x1A45DFA3
    const val DOC_TYPE = 0x4282
    const val SEGMENT = 0x18538067
    const val INFO = 0x1549A966
    const val TIMESTAMP_SCALE = 0x2AD7B1
    const val TRACKS = 0x1654AE6B
    const val TRACK_ENTRY = 0xAE
    const val TRACK_NUMBER = 0xD7
    const val TRACK_TYPE = 0x83
    const val CODEC_ID = 0x86
    const val VIDEO = 0xE0
    const val ALPHA_MODE = 0x53C0
    const val COLOUR = 0x55B0
    const val MATRIX_COEFFICIENTS = 0x55B1
    const val RANGE = 0x55B9
    const val TRANSFER_CHARACTERISTICS = 0x55BA
    const val PRIMARIES = 0x55BB
    const val CLUSTER = 0x1F43B675
    const val TIMESTAMP = 0xE7
    const val SIMPLE_BLOCK = 0xA3
    const val BLOCK_GROUP = 0xA0
    const val BLOCK = 0xA1
    const val BLOCK_DURATION = 0x9B
    const val BLOCK_ADDITIONS = 0x75A1
    const val BLOCK_MORE = 0xA6
    const val BLOCK_ADD_ID = 0xEE
    const val BLOCK_ADDITIONAL = 0xA5
}

/** Bytes of a file, which are known to be inside it. */
internal data class ByteRange(val offset: Int, val size: Int)

/**
 * A block of a WebM video.
 * @property startMs when it shows, from the start of the clip.
 * @property color the VP9 packet of the picture.
 * @property alpha the VP9 packet whose luma is the picture's alpha; null when the picture is opaque.
 */
internal data class WebmFrame(val startMs: Long, val color: ByteRange, val alpha: ByteRange?)

/** A WebM video of VP9 pictures, small enough to play as a sticker. [frameCount] is of both streams, with the hidden frames. */
internal class WebmClip(
    val bytes: ByteArray,
    val width: Int,
    val height: Int,
    val colors: YuvColors,
    val frames: List<WebmFrame>,
    val durationMs: Long,
    val frameCount: Int,
) {
    /** The pixels to decode for one loop and its alpha. */
    fun decodedPixels(): Long = 1L * width * height * frameCount

    fun colorPackets(): List<ByteRange> = frames.map { it.color }

    /** The alpha packets by the number of their block; all null for an opaque clip. */
    fun alphaPackets(): List<ByteRange?> = frames.map { it.alpha }
}

/**
 * Reads a WebM file, or throws an [UnreadableStickerException] when Telement can't play it as a sticker. That is a
 * [TooLongStickerException] when it can still be read with [isFirstPictureOnly], as a clip of its first block.
 */
internal fun readWebm(bytes: ByteArray, isFirstPictureOnly: Boolean = false): WebmClip = WebmDemuxer(bytes, isFirstPictureOnly).read()

private class WebmDemuxer(private val bytes: ByteArray, private val isFirstPictureOnly: Boolean) {
    private data class VideoTrack(val number: Long, val hasAlpha: Boolean, val colors: YuvColors?)

    private data class Vp9Stream(val size: PictureSize, val frameCount: Int)

    private data class Block(val timestamp: Long, val duration: Long?, val color: ByteRange, val alpha: ByteRange?)

    private val ebml = EbmlReader(bytes, unsizedIds = setOf(Ids.SEGMENT, Ids.CLUSTER))
    private val blocks = mutableListOf<Block>()
    private var timestampScale = NS_PER_MS
    private var track: VideoTrack? = null

    private val isComplete: Boolean
        get() = isFirstPictureOnly && blocks.isNotEmpty()

    fun read(): WebmClip {
        if (bytes.size > MAX_WEBM_STICKER_BYTES) throw UnreadableStickerException("Larger than $MAX_WEBM_STICKER_BYTES bytes")
        readSegment(findSegment())
        if (blocks.isEmpty()) throw UnreadableStickerException("No pictures")
        val color = readStream(blocks.map { it.color })
        val alpha = blocks.mapNotNull { it.alpha }.ifEmpty { null }?.let(::readStream)
        if (alpha != null && alpha.size != color.size) throw UnreadableStickerException("The alpha has another size than the picture")
        val colors = track?.colors ?: readFirstFrame(blocks.first().color).colors ?: YuvColors(YuvMatrix.Bt601, isFullRange = false)
        return createClip(color.size, colors, frameCount = color.frameCount + (alpha?.frameCount ?: 0))
    }

    /**
     * Checks every frame of a stream, as a later or a hidden one may set another size, and hidden ones take as much work
     * as those that show.
     */
    private fun readStream(packets: List<ByteRange>): Vp9Stream {
        val firstFrame = readFirstFrame(packets.first())
        val size = firstFrame.size.takeIf { firstFrame.isKeyFrame } ?: throw UnreadableStickerException("The first frame isn't a key frame")
        if (size.width !in allowedSides || size.height !in allowedSides) throw UnreadableStickerException("Pictures of ${size.width}x${size.height}")
        val frames = packets.flatMap { splitVp9Packet(bytes, it) }
        if (frames.any { frame -> readVp9Frame(bytes, frame).size.let { it != null && it != size } }) {
            throw UnreadableStickerException("Frames of several sizes")
        }
        if (size.width.toLong() * size.height * frames.size > MAX_DECODED_PIXELS) {
            throw TooLongStickerException("${frames.size} frames of ${size.width}x${size.height}")
        }
        return Vp9Stream(size, frames.size)
    }

    private fun readFirstFrame(packet: ByteRange) = readVp9Frame(bytes, splitVp9Packet(bytes, packet).first())

    private fun findSegment(): EbmlElement {
        val header = ebml.readElement(0, bytes.size)
        var docType = ""
        if (header.id == Ids.EBML) {
            ebml.forEachChild(header) { if (it.id == Ids.DOC_TYPE) docType = ebml.readText(it) }
        }
        if (docType != "webm") throw UnreadableStickerException("Not a WebM file")
        var position = header.end
        while (position < bytes.size) {
            val element = ebml.readElement(position, bytes.size)
            if (element.id == Ids.SEGMENT) return element
            position = element.end
        }
        throw UnreadableStickerException("No segment")
    }

    private fun readSegment(segment: EbmlElement) {
        var position = segment.start
        while (position < segment.end && !isComplete) {
            val child = ebml.readElement(position, segment.end)
            when (child.id) {
                Ids.INFO -> readInfo(child)
                Ids.TRACKS -> readTracks(child)
            }
            position = if (child.id == Ids.CLUSTER) readCluster(child) else child.end
        }
    }

    private fun readInfo(info: EbmlElement) {
        ebml.forEachChild(info) { if (it.id == Ids.TIMESTAMP_SCALE) timestampScale = ebml.readUnsigned(it) }
        if (timestampScale !in 1..MAX_TIMESTAMP_SCALE) throw UnreadableStickerException("A timestamp scale of $timestampScale")
    }

    private fun readTracks(tracks: EbmlElement) {
        ebml.forEachChild(tracks) { if (it.id == Ids.TRACK_ENTRY && track == null) track = readVideoTrack(it) }
    }

    private fun readVideoTrack(entry: EbmlElement): VideoTrack? {
        var number: Long? = null
        var type = 0L
        var codec = ""
        var hasAlpha = false
        var colors: YuvColors? = null
        ebml.forEachChild(entry) { child ->
            when (child.id) {
                Ids.TRACK_NUMBER -> number = ebml.readUnsigned(child)
                Ids.TRACK_TYPE -> type = ebml.readUnsigned(child)
                Ids.CODEC_ID -> codec = ebml.readText(child)
                Ids.VIDEO -> ebml.forEachChild(child) {
                    when (it.id) {
                        Ids.ALPHA_MODE -> hasAlpha = ebml.readUnsigned(it) == 1L
                        Ids.COLOUR -> colors = readColors(it)
                    }
                }
            }
        }
        if (type != VIDEO_TRACK) return null
        if (codec != "V_VP9") throw UnreadableStickerException("Not VP9 video")
        return VideoTrack(number ?: throw UnreadableStickerException("A track without a number"), hasAlpha, colors)
    }

    /** As in Chromium, the container's colors count only when all four parts are there. */
    private fun readColors(colour: EbmlElement): YuvColors? {
        var matrix = UNSPECIFIED_COLOR
        var primaries = UNSPECIFIED_COLOR
        var transfer = UNSPECIFIED_COLOR
        var range = 0L
        ebml.forEachChild(colour) {
            when (it.id) {
                Ids.MATRIX_COEFFICIENTS -> matrix = ebml.readUnsigned(it)
                Ids.PRIMARIES -> primaries = ebml.readUnsigned(it)
                Ids.TRANSFER_CHARACTERISTICS -> transfer = ebml.readUnsigned(it)
                Ids.RANGE -> range = ebml.readUnsigned(it)
            }
        }
        if (UNSPECIFIED_COLOR in setOf(matrix, primaries, transfer) || range !in LIMITED_RANGE..FULL_RANGE) return null
        val yuvMatrix = when (matrix) {
            1L -> YuvMatrix.Bt709
            9L, 10L -> YuvMatrix.Bt2020
            else -> YuvMatrix.Bt601
        }
        return YuvColors(yuvMatrix, isFullRange = range == FULL_RANGE)
    }

    /** Returns where the cluster ends: one of unknown size ends at the next element of the segment. */
    private fun readCluster(cluster: EbmlElement): Int {
        val track = track ?: throw UnreadableStickerException("A cluster before the tracks")
        var timestamp: Long? = null
        var position = cluster.start
        while (position < cluster.end && !isComplete) {
            val child = ebml.readElement(position, cluster.end)
            if (!cluster.isSizeKnown && child.isSegmentLevel()) return position
            when (child.id) {
                Ids.TIMESTAMP -> timestamp = ebml.readUnsigned(child)
                Ids.SIMPLE_BLOCK -> addBlock(track, timestamp, block = child, duration = null, additions = null)
                Ids.BLOCK_GROUP -> readBlockGroup(track, timestamp, child)
            }
            position = child.end
        }
        return cluster.end
    }

    /** Only the elements of a segment, and the segment itself, have IDs of four bytes. */
    private fun EbmlElement.isSegmentLevel() = id ushr 24 != 0

    private fun readBlockGroup(track: VideoTrack, clusterTimestamp: Long?, group: EbmlElement) {
        var block: EbmlElement? = null
        var duration: Long? = null
        var additions: EbmlElement? = null
        ebml.forEachChild(group) {
            when (it.id) {
                Ids.BLOCK -> block = it
                Ids.BLOCK_DURATION -> duration = ebml.readUnsigned(it)
                Ids.BLOCK_ADDITIONS -> additions = it
            }
        }
        block?.let { addBlock(track, clusterTimestamp, it, duration, additions) }
    }

    private fun addBlock(track: VideoTrack, clusterTimestamp: Long?, block: EbmlElement, duration: Long?, additions: EbmlElement?) {
        val numberLength = ebml.readNumberLength(block.start, block.end)
        if (ebml.readNumber(block.start, numberLength) != track.number) return
        if (clusterTimestamp == null || clusterTimestamp > MAX_TIMESTAMP) throw UnreadableStickerException("A block without a usable cluster timestamp")
        if (blocks.size == MAX_BLOCKS) throw TooLongStickerException("More than $MAX_BLOCKS pictures")
        // The block's own timestamp (a signed 16-bit number) and flags, then the packet.
        val position = block.start + numberLength
        val packet = position + 3
        if (packet >= block.end) throw UnreadableStickerException("An empty block")
        if (bytes[position + 2].toInt() and LACING != 0) throw UnreadableStickerException("A block with lacing")
        val relativeTimestamp = bytes[position].toInt() shl Byte.SIZE_BITS or (bytes[position + 1].toInt() and 0xFF)
        blocks += Block(
            timestamp = clusterTimestamp + relativeTimestamp,
            duration = duration,
            color = ByteRange(packet, block.end - packet),
            alpha = additions?.takeIf { track.hasAlpha }?.let(::readAlpha),
        )
    }

    private fun readAlpha(additions: EbmlElement): ByteRange? {
        var alpha: ByteRange? = null
        ebml.forEachChild(additions) { more ->
            if (more.id != Ids.BLOCK_MORE) return@forEachChild
            var addId = ALPHA_BLOCK
            var additional: EbmlElement? = null
            ebml.forEachChild(more) {
                when (it.id) {
                    Ids.BLOCK_ADD_ID -> addId = ebml.readUnsigned(it)
                    Ids.BLOCK_ADDITIONAL -> additional = it
                }
            }
            if (addId == ALPHA_BLOCK) additional?.let { alpha = ByteRange(it.start, it.end - it.start) }
        }
        if (alpha?.size == 0) throw UnreadableStickerException("An empty alpha packet")
        return alpha
    }

    /** Pictures are timed by the gaps between them, so that late, equal or far timestamps can't stop the clip. */
    private fun createClip(size: PictureSize, colors: YuvColors, frameCount: Int): WebmClip {
        var startNs = 0L
        var gapNs = DEFAULT_GAP_NS
        val frames = blocks.mapIndexed { index, block ->
            val ticks = blocks.getOrNull(index + 1)?.let { it.timestamp - block.timestamp } ?: block.duration
            if (ticks != null) gapNs = ticks.toGapNs()
            WebmFrame(startNs / NS_PER_MS, block.color, block.alpha).also { startNs += gapNs }
        }
        return WebmClip(bytes, size.width, size.height, colors, frames, durationMs = startNs / NS_PER_MS, frameCount)
    }

    private fun Long.toGapNs(): Long {
        val ticks = coerceIn(0, MAX_GAP_NS / timestampScale + 1)
        return (ticks * timestampScale).coerceIn(MIN_GAP_NS, MAX_GAP_NS)
    }
}
