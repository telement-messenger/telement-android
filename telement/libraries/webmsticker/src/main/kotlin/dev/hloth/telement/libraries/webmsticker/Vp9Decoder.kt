/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

import android.graphics.ImageFormat
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.os.SystemClock
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.Closeable

private const val WAIT_US = 10_000L
private const val PICTURE_TIMEOUT_MS = 2000
private const val US_PER_PACKET = 10_000L

/** Decodes one VP9 stream at a time. Only one coroutine may use it, on threads that may block. */
internal interface Vp9Decoder : Closeable {
    /** Starts over at the first of [packets]. A packet's number is its position; null ones aren't decoded. */
    fun start(packets: List<ByteRange?>)

    /**
     * Decodes the next picture and lends it to [read] with the number of its packet. A packet may give no picture.
     * @return the picture's number, or null after the last one.
     */
    suspend fun next(read: suspend (number: Int, picture: YuvPicture) -> Unit): Int?
}

/** The phone's decoders to try on a sticker: the first software one, then the first other one. */
internal fun vp9DecoderNames(): List<String> {
    val decoders = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { info ->
        !info.isEncoder && !info.isOtherName() && info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_VP9, ignoreCase = true) }
    }
    val (software, other) = decoders.partition { it.isSoftware() }
    return listOfNotNull(software.firstOrNull(), other.firstOrNull()).map { it.name }
}

private fun MediaCodecInfo.isOtherName() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isAlias

private fun MediaCodecInfo.isSoftware() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
    isSoftwareOnly
} else {
    name.startsWith("OMX.google.") || name.startsWith("c2.android.")
}

/** Android's VP9 decoder, giving its pictures as bytes instead of drawing them on a surface. */
internal class MediaCodecVp9Decoder private constructor(
    private val codec: MediaCodec,
    private val clip: WebmClip,
    private val isSoftware: Boolean,
) : Vp9Decoder {
    private val info = MediaCodec.BufferInfo()
    private var packets: List<ByteRange?> = emptyList()
    private var nextPacket = 0
    private var hasInput = false
    private var isInputDone = false
    private var isOutputDone = false

    override fun start(packets: List<ByteRange?>) {
        // Also how a codec that got its end of stream starts again.
        if (hasInput) reportingErrors { codec.flush() }
        this.packets = packets
        nextPacket = 0
        hasInput = false
        isInputDone = false
        isOutputDone = false
    }

    override suspend fun next(read: suspend (number: Int, picture: YuvPicture) -> Unit): Int? {
        val startedAt = SystemClock.uptimeMillis()
        while (!isOutputDone) {
            currentCoroutineContext().ensureActive()
            val index = reportingErrors {
                queuePackets()
                codec.dequeueOutputBuffer(info, WAIT_US)
            }
            if (index >= 0) readOutput(index, read)?.let { return it }
            if (SystemClock.uptimeMillis() - startedAt > PICTURE_TIMEOUT_MS) throw StickerDecodingException("No picture in $PICTURE_TIMEOUT_MS ms")
        }
        return null
    }

    override fun close() {
        try {
            codec.release()
        } catch (ignored: RuntimeException) {
            // Its process is gone, and the codec with it.
        }
    }

    private fun queuePackets() {
        while (!isInputDone) {
            val index = codec.dequeueInputBuffer(0)
            if (index < 0) return
            hasInput = true
            while (nextPacket < packets.size && packets[nextPacket] == null) nextPacket++
            val packet = packets.getOrNull(nextPacket)
            val timeUs = nextPacket * US_PER_PACKET
            if (packet == null) {
                codec.queueInputBuffer(index, 0, 0, timeUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                isInputDone = true
            } else {
                val buffer = codec.getInputBuffer(index) ?: throw StickerDecodingException("The decoder gave no input buffer")
                buffer.clear()
                buffer.put(clip.bytes, packet.offset, packet.size)
                // Android's software decoders are libvpx. Other decoders get the packet as it is.
                if (isSoftware) createSuperframeIndex(clip.bytes, packet)?.let { buffer.put(it) }
                codec.queueInputBuffer(index, 0, buffer.position(), timeUs, 0)
                nextPacket++
            }
        }
    }

    private suspend fun readOutput(index: Int, read: suspend (number: Int, picture: YuvPicture) -> Unit): Int? {
        isOutputDone = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
        try {
            if (info.size == 0) return null
            val number = ((info.presentationTimeUs + US_PER_PACKET / 2) / US_PER_PACKET).toInt()
            if (packets.getOrNull(number) == null) throw StickerDecodingException("A picture of no packet")
            read(number, reportingErrors { readPicture(index) })
            return number
        } finally {
            reportingErrors { codec.releaseOutputBuffer(index, false) }
        }
    }

    private fun readPicture(index: Int): YuvPicture {
        val image = codec.getOutputImage(index) ?: throw StickerDecodingException("The decoder gave no picture")
        val crop = image.cropRect
        if (image.format != ImageFormat.YUV_420_888) throw StickerDecodingException("A picture in format ${image.format}")
        if (crop.width() != clip.width || crop.height() != clip.height) throw StickerDecodingException("A picture of ${crop.width()}x${crop.height()}")
        val (y, u, v) = image.planes
        return YuvPicture(y.at(crop.left, crop.top), u.at(crop.left / 2, crop.top / 2), v.at(crop.left / 2, crop.top / 2))
    }

    private fun Image.Plane.at(left: Int, top: Int) = PicturePlane(buffer, rowStride, pixelStride, left, top)

    /** For calls that don't suspend: a cancellation is a [RuntimeException] too, and not the decoder's error. */
    private inline fun <T> reportingErrors(block: () -> T): T {
        try {
            return block()
        } catch (e: RuntimeException) {
            throw if (e.isCodecTaken()) NoDecoderException(e) else StickerDecodingException("The decoder failed", e)
        }
    }

    companion object {
        fun open(codecName: String, clip: WebmClip): MediaCodecVp9Decoder {
            var codec: MediaCodec? = null
            try {
                codec = MediaCodec.createByCodecName(codecName)
                codec.configure(formatOf(clip), null, null, 0)
                codec.start()
                return MediaCodecVp9Decoder(codec, clip, codec.codecInfo.isSoftware())
            } catch (e: Exception) {
                codec?.release()
                throw NoDecoderException(e)
            }
        }

        private fun formatOf(clip: WebmClip) = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_VP9, clip.width, clip.height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, COLOR_FormatYUV420Flexible)
            val largestPacket = (clip.colorPackets() + clip.alphaPackets()).maxOf { it?.size ?: 0 }
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, largestPacket + MAX_SUPERFRAME_INDEX_BYTES)
        }
    }
}

/** Whether the phone gave the codec to somebody else. */
private fun RuntimeException.isCodecTaken(): Boolean {
    return this is MediaCodec.CodecException &&
        (errorCode == MediaCodec.CodecException.ERROR_INSUFFICIENT_RESOURCE || errorCode == MediaCodec.CodecException.ERROR_RECLAIMED)
}
