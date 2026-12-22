/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

import com.google.common.truth.Truth.assertThat
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.nio.ByteBuffer
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class StickerLoaderTest : RobolectricTest() {
    private val strikes = StickerStrikes()
    private val opened = mutableListOf<String>()
    private var closedCount = 0

    @Test
    fun `a sticker is loaded with its first picture and all of its alpha`() = runTest {
        val sticker = createLoader().load(aClipFile(blockCount = 3, hasAlpha = true))
        assertThat(sticker.codecName).isEqualTo("software")
        assertThat(numberOfColor(sticker.firstPicture.getPixel(3, 3))).isEqualTo(0)
        val mask = ByteArray(16)
        for (number in 0..2) assertThat(sticker.masks?.read(number, mask)).isTrue()
        assertThat(mask.toSet()).containsExactly((-1).toByte())
        assertThat(sticker.id).hasLength(64)
        assertThatAllAreClosed()
    }

    @Test
    fun `an opaque sticker has no masks and may be loaded at half its size`() = runTest {
        val sticker = createLoader().load(aClipFile(), sampleSize = 2)
        assertThat(sticker.masks).isNull()
        assertThat(sticker.firstPicture.width to sticker.firstPicture.height).isEqualTo(2 to 2)
        assertThat(sticker.sampleSize).isEqualTo(2)
    }

    @Test
    fun `hidden pictures and pictures without their alpha don't come first`() = runTest {
        val loader = createLoader { _, clip -> FakeVp9Decoder(clip, hiddenPictures = setOf(0), hiddenAlpha = setOf(1), onClose = { closedCount++ }) }
        val sticker = loader.load(aClipFile(blockCount = 3, hasAlpha = true))
        assertThat(numberOfColor(sticker.firstPicture.getPixel(0, 0))).isEqualTo(2)
    }

    @Test
    fun `the second codec is tried when the first one fails`() = runTest {
        val loader = createLoader { codecName, clip ->
            FakeVp9Decoder(clip, beforePicture = { _, _ -> check(codecName != "software") }, onClose = { closedCount++ })
        }
        assertThat(loader.load(aClipFile()).codecName).isEqualTo("hardware")
        assertThat(opened).containsExactly("software", "hardware").inOrder()
        assertThat(strikes.count(idOf(aClipFile()))).isEqualTo(0)
        assertThatAllAreClosed()
    }

    @Test
    fun `a file that fails twice is refused without opening a codec`() = runTest {
        val loader = createLoader { _, clip -> FakeVp9Decoder(clip, beforePicture = { _, _ -> error("Broken") }, onClose = { closedCount++ }) }
        repeat(2) { assertThat(loader.failureOf(aClipFile())).isInstanceOf(StickerDecodingException::class.java) }
        assertThat(opened).hasSize(4)
        assertThat(loader.failureOf(aClipFile())).isInstanceOf(StickerDecodingException::class.java)
        assertThat(opened).hasSize(4)
        assertThatAllAreClosed()
    }

    @Test
    fun `a codec that isn't free is no strike, unless another codec failed on the file`() = runTest {
        val busyLoader = createLoader { _, _ -> throw NoDecoderException(cause = null) }
        repeat(3) { assertThat(busyLoader.failureOf(aClipFile())).isInstanceOf(NoDecoderException::class.java) }
        assertThat(strikes.count(idOf(aClipFile()))).isEqualTo(0)

        // As when the file crashed the codecs' process, which takes a moment to come back.
        val crashedLoader = createLoader { codecName, clip ->
            if (codecName == "hardware") throw NoDecoderException(cause = null)
            FakeVp9Decoder(clip, beforePicture = { _, _ -> error("Crashed") }, onClose = { closedCount++ })
        }
        assertThat(crashedLoader.failureOf(aClipFile())).isInstanceOf(StickerDecodingException::class.java)
        assertThat(strikes.count(idOf(aClipFile()))).isEqualTo(1)
    }

    @Test
    fun `a phone without a VP9 decoder has none to spare`() = runTest {
        val loader = createLoader(codecNames = emptyList())
        assertThat(loader.failureOf(aClipFile())).isInstanceOf(NoDecoderException::class.java)
    }

    @Test
    fun `a clip without pictures is an error`() = runTest {
        val loader = createLoader { _, clip -> FakeVp9Decoder(clip, hiddenPictures = setOf(0, 1, 2), onClose = { closedCount++ }) }
        assertThat(loader.failureOf(aClipFile())).isInstanceOf(StickerDecodingException::class.java)
        assertThatAllAreClosed()
    }

    @Test
    fun `alpha that doesn't compress is refused at 3 MiB`() = runTest {
        val clipFile = aWebm(aCluster(*Array(76) { blockWithAlpha(it * 40, aKeyFrame(1024, 1024), aKeyFrame(1024, 1024)) }))
        val noise = Random(1).nextBytes(1024 * 1024)
        val loader = createLoader { _, clip -> NoiseDecoder(clip, noise) }
        assertThat(loader.failureOf(clipFile)).hasMessageThat().contains("alpha")
    }

    @Test
    fun `a file that needs too much memory fails at the first codec`() = runTest {
        val loader = createLoader { _, clip ->
            FakeVp9Decoder(clip, beforePicture = { _, _ -> throw OutOfMemoryError("Not really") }, onClose = { closedCount++ })
        }
        repeat(2) { assertThat(loader.failureOf(aClipFile())).isInstanceOf(StickerDecodingException::class.java) }
        assertThat(opened).containsExactly("software", "software")
        assertThat(strikes.isRefused(idOf(aClipFile()))).isTrue()
        assertThatAllAreClosed()
    }

    @Test
    fun `the first picture of a clip is kept apart from the whole clip`() = runTest {
        val loader = createLoader()
        val still = loader.load(readWebm(aClipFile(), isFirstPictureOnly = true), sampleSize = 1)
        val sticker = loader.load(aClipFile())
        assertThat(still.clip.frames).hasSize(1)
        assertThat(sticker.clip.frames).hasSize(3)
        assertThat(still.id).isEqualTo(sticker.id)
    }

    @Test
    fun `parallel loads of one file decode it once`() = runTest {
        val loader = createLoader { _, clip -> FakeVp9Decoder(clip, beforePicture = { _, _ -> delay(100) }, onClose = { closedCount++ }) }
        val stickers = List(4) { async { loader.load(aClipFile()) } }.awaitAll()
        assertThat(opened).hasSize(1)
        assertThat(stickers.toSet()).hasSize(1)
        assertThat(loader.load(aClipFile())).isSameInstanceAs(stickers.first())
        assertThat(loader.load(aClipFile(), sampleSize = 2)).isNotSameInstanceAs(stickers.first())
        assertThat(opened).hasSize(2)
    }

    @Test
    fun `a load that takes ten seconds is an error and a strike, not a cancellation`() = runTest {
        val loader = createLoader { _, clip -> FakeVp9Decoder(clip, beforePicture = { _, _ -> awaitCancellation() }, onClose = { closedCount++ }) }
        assertThat(loader.failureOf(aClipFile())).isInstanceOf(StickerDecodingException::class.java)
        assertThat(testScheduler.currentTime).isEqualTo(10_000)
        assertThat(strikes.count(idOf(aClipFile()))).isEqualTo(1)
        assertThatAllAreClosed()
    }

    @Test
    fun `waiting for other stickers doesn't count as loading`() = runTest {
        val loader = createLoader { _, clip -> FakeVp9Decoder(clip, beforePicture = { _, _ -> delay(6000) }, onClose = { closedCount++ }) }
        val stickers = List(3) { index -> async { loader.load(aClipFile(blockCount = index + 1)) } }.awaitAll()
        assertThat(stickers).hasSize(3)
        assertThat(testScheduler.currentTime).isEqualTo(18_000)
    }

    @Test
    fun `long clips don't keep the usual ones waiting`() = runTest {
        val loader = createLoader { _, clip ->
            FakeVp9Decoder(clip, beforePicture = { _, _ -> delay(if (clip.width == 1024) 8000 else 100) }, onClose = { closedCount++ })
        }
        val longLoads = List(2) { async { loader.load(aLongClipFile(blockCount = 100 + it)) } }
        runCurrent()
        repeat(3) { loader.load(aClipFile(blockCount = it + 1)) }
        assertThat(testScheduler.currentTime).isEqualTo(300)
        assertThat(opened).hasSize(4)
        longLoads.awaitAll()
        assertThat(testScheduler.currentTime).isEqualTo(16_000)
    }

    @Test
    fun `a long clip has thirty seconds to load`() = runTest {
        val loader = createLoader { _, clip -> FakeVp9Decoder(clip, beforePicture = { _, _ -> delay(1000) }, onClose = { closedCount++ }) }
        // Its 28 pictures of alpha, then the first one.
        assertThat(loader.load(aLongClipFile(blockCount = 28, framesPerBlock = 4, hasAlpha = true)).masks).isNotNull()
        assertThat(testScheduler.currentTime).isEqualTo(29_000)
        assertThat(loader.failureOf(aLongClipFile(blockCount = 30, framesPerBlock = 4, hasAlpha = true))).isInstanceOf(StickerDecodingException::class.java)
        assertThat(testScheduler.currentTime).isEqualTo(59_000)
        assertThatAllAreClosed()
    }

    @Test
    fun `a long load stops when its row goes away, and lets the next one start`() = runTest {
        val loader = createLoader { _, clip -> FakeVp9Decoder(clip, beforePicture = { _, _ -> delay(100) }, onClose = { closedCount++ }) }
        val file = aLongClipFile(blockCount = 100, hasAlpha = true)
        val load = launch { loader.load(file) }
        val nextLoad = async { loader.load(aLongClipFile(blockCount = 101)) }
        advanceTimeBy(550)
        assertThat(opened).hasSize(1)
        load.cancelAndJoin()
        assertThat(closedCount).isEqualTo(1)
        nextLoad.await()
        assertThat(testScheduler.currentTime).isEqualTo(650)
        assertThat(strikes.count(idOf(aLongClipFile(blockCount = 100, hasAlpha = true)))).isEqualTo(0)
    }

    @Test
    fun `a canceled load closes its codec without a strike`() = runTest {
        val loader = createLoader { _, clip -> FakeVp9Decoder(clip, beforePicture = { _, _ -> awaitCancellation() }, onClose = { closedCount++ }) }
        val load = launch { loader.load(aClipFile()) }
        runCurrent()
        assertThat(opened).hasSize(1)
        load.cancelAndJoin()
        runCurrent()
        assertThatAllAreClosed()
        assertThat(strikes.count(idOf(aClipFile()))).isEqualTo(0)
    }

    @Test
    fun `the oldest sticker leaves a full cache`() = runTest {
        val bytesOfOne = createLoader().load(aClipFile()).byteCount()
        val loader = createLoader(cacheBytes = bytesOfOne * 5 / 2)
        opened.clear()
        for (gapMs in listOf(20, 30, 40)) loader.load(aClipFile(gapMs = gapMs))
        loader.load(aClipFile(gapMs = 40))
        loader.load(aClipFile(gapMs = 30))
        assertThat(opened).hasSize(3)
        loader.load(aClipFile(gapMs = 20))
        assertThat(opened).hasSize(4)
    }

    private fun TestScope.createLoader(
        codecNames: List<String> = listOf("software", "hardware"),
        cacheBytes: Int = 1024 * 1024,
        open: (codecName: String, clip: WebmClip) -> Vp9Decoder = { _, clip -> FakeVp9Decoder(clip, onClose = { closedCount++ }) },
    ) = StickerLoader(
        codecNames = codecNames,
        open = { codecName, clip ->
            opened += codecName
            open(codecName, clip)
        },
        strikes = strikes,
        worker = StandardTestDispatcher(testScheduler),
        conversions = Semaphore(1),
        cacheBytes = cacheBytes,
    )

    /** A clip of 1024px whose blocks may hold hidden frames. */
    private fun aLongClipFile(blockCount: Int, framesPerBlock: Int = 1, hasAlpha: Boolean = false): ByteArray {
        val packet = aSuperframe(*Array(framesPerBlock) { aKeyFrame(1024, 1024) })
        return aWebm(aCluster(*Array(blockCount) { if (hasAlpha) blockWithAlpha(it * 40, packet, packet) else simpleBlock(it * 40, packet) }))
    }

    private suspend fun StickerLoader.load(file: ByteArray, sampleSize: Int = 1) = load(readWebm(file), sampleSize)

    private suspend fun StickerLoader.failureOf(file: ByteArray): WebmStickerException? = try {
        load(file)
        null
    } catch (expected: WebmStickerException) {
        expected
    }

    private suspend fun TestScope.idOf(file: ByteArray) =
        StickerLoader(listOf("any"), { _, clip -> FakeVp9Decoder(clip) }, StickerStrikes(), StandardTestDispatcher(testScheduler), Semaphore(1), 1)
            .load(file)
            .id

    private fun assertThatAllAreClosed() {
        assertThat(opened).isNotEmpty()
        assertThat(closedCount).isEqualTo(opened.size)
    }

    private class NoiseDecoder(private val clip: WebmClip, private val noise: ByteArray) : Vp9Decoder {
        private var number = 0

        override fun start(packets: List<ByteRange?>) = Unit

        override suspend fun next(read: suspend (number: Int, picture: YuvPicture) -> Unit): Int {
            val plane = PicturePlane(ByteBuffer.wrap(noise), rowStride = clip.width, pixelStride = 1, left = 0, top = 0)
            read(number, YuvPicture(plane, plane, plane))
            return number++
        }

        override fun close() = Unit
    }
}
