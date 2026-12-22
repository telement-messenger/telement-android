/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Drawable
import com.google.common.truth.Truth.assertThat
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WebmStickerDrawableTest : RobolectricTest() {
    private val strikes = StickerStrikes()
    private var openedCount = 0
    private var closedCount = 0
    private val openCount get() = openedCount - closedCount

    @Test
    fun `nothing opens before the sticker is drawn`() = runTest {
        val row = createRow(isVisible = false)
        row.drawable.start()
        advanceTimeBy(5000)
        assertThat(openedCount).isEqualTo(0)
        row.scrollIn()
        advanceTimeBy(100)
        assertThat(openedCount).isEqualTo(1)
        assertThat(row.drawable.isRunning).isTrue()
    }

    @Test
    fun `a sticker that wasn't started doesn't play`() = runTest {
        val row = createRow()
        row.scrollIn()
        advanceTimeBy(1000)
        assertThat(openedCount).isEqualTo(0)
        assertThat(row.numbers()).containsExactly(0)
    }

    @Test
    fun `pictures come when they are due, over the loop too`() = runTest {
        val row = createRow(aClipFile(blockCount = 3, gapMs = 40))
        row.drawable.start()
        advanceTimeBy(1000)
        val shown = row.shown.dropWhile { it.bitmap === row.sticker.firstPicture }
        assertThat(shown.map { it.number }.take(7)).containsExactly(0, 1, 2, 0, 1, 2, 0).inOrder()
        assertThat(shown.zipWithNext { a, b -> b.time - a.time }.toSet()).containsExactly(40L)
        assertThat(openedCount).isEqualTo(1)
    }

    @Test
    fun `a picture that a packet doesn't give makes the one before it last longer`() = runTest {
        val row = createRow(aClipFile(blockCount = 4, gapMs = 40)) { FakeVp9Decoder(it, hiddenPictures = setOf(2), onClose = ::onClose) }
        row.drawable.start()
        advanceTimeBy(1000)
        val shown = row.shown.dropWhile { it.bitmap === row.sticker.firstPicture }
        assertThat(shown.map { it.number }.take(5)).containsExactly(0, 1, 3, 0, 1).inOrder()
        assertThat(shown.zipWithNext { a, b -> b.time - a.time }.take(4)).containsExactly(40L, 80L, 40L, 40L).inOrder()
    }

    @Test
    fun `slow decoding plays slower and doesn't skip`() = runTest {
        val row = createRow(aClipFile(blockCount = 3, gapMs = 40)) { FakeVp9Decoder(it, beforePicture = { _, _ -> delay(150) }, onClose = ::onClose) }
        row.drawable.start()
        advanceTimeBy(2000)
        val shown = row.shown.dropWhile { it.bitmap === row.sticker.firstPicture }
        assertThat(shown.map { it.number }.take(4)).containsExactly(0, 1, 2, 0).inOrder()
        assertThat(shown.zipWithNext { a, b -> b.time - a.time }.min()).isAtLeast(150)
    }

    @Test
    fun `a sticker that isn't drawn for a second closes its decoder until it is drawn again`() = runTest {
        val row = createRow()
        row.drawable.start()
        advanceTimeBy(500)
        assertThat(openCount).isEqualTo(1)
        row.isVisible = false
        advanceTimeBy(1100)
        assertThat(openCount).isEqualTo(0)
        advanceTimeBy(60_000)
        assertThat(openedCount).isEqualTo(1)
        row.shown.clear()
        row.scrollIn()
        advanceTimeBy(500)
        assertThat(openCount).isEqualTo(1)
        assertThat(row.numbers()).containsAtLeast(0, 1, 2)
    }

    @Test
    fun `a draw while the decoder closes keeps the sticker playing`() = runTest {
        lateinit var row: Row
        row = createRow {
            FakeVp9Decoder(it, onClose = {
                onClose()
                if (closedCount == 1) row.scrollIn()
            })
        }
        row.drawable.start()
        advanceTimeBy(500)
        row.isVisible = false
        advanceTimeBy(5000)
        assertThat(openedCount).isEqualTo(2)
        assertThat(openCount).isEqualTo(1)
    }

    @Test
    fun `stopping closes the decoder and goes back to the first picture`() = runTest {
        val row = createRow()
        row.drawable.start()
        advanceTimeBy(500)
        row.drawable.stop()
        assertThat(row.drawable.isRunning).isFalse()
        runCurrent()
        assertThat(openCount).isEqualTo(0)
        row.shown.clear()
        row.scrollIn()
        advanceTimeBy(5000)
        assertThat(row.shown.single().bitmap).isSameInstanceAs(row.sticker.firstPicture)
        row.drawable.start()
        advanceTimeBy(500)
        assertThat(openedCount).isEqualTo(2)
        assertThat(openCount).isEqualTo(1)
    }

    @Test
    fun `stopping while the decoder opens or decodes closes it`() = runTest {
        val row = createRow { FakeVp9Decoder(it, beforePicture = { _, _ -> delay(1000) }, onClose = ::onClose) }
        row.drawable.start()
        advanceTimeBy(100)
        assertThat(openCount).isEqualTo(1)
        row.drawable.stop()
        row.drawable.start()
        advanceTimeBy(100)
        assertThat(openedCount).isEqualTo(2)
        assertThat(openCount).isEqualTo(1)
        row.drawable.stop()
        runCurrent()
        assertThat(openCount).isEqualTo(0)
        assertThat(strikes.count(row.sticker.id)).isEqualTo(0)
    }

    @Test
    fun `stopping while waiting for a turn leaves the queue`() = runTest {
        val playback = createPlayback(most = 1)
        val first = createRow(playback = playback)
        val second = createRow(aClipFile(gapMs = 30), playback = playback)
        first.drawable.start()
        advanceTimeBy(10)
        second.drawable.start()
        advanceTimeBy(10)
        assertThat(playback.slots.hasWaiting).isTrue()
        second.drawable.stop()
        runCurrent()
        assertThat(playback.slots.hasWaiting).isFalse()
        advanceTimeBy(20_000)
        assertThat(openedCount).isEqualTo(1)
    }

    @Test
    fun `stickers take turns when not all of them can play`() = runTest {
        val playback = createPlayback(most = 1)
        val rows = List(3) { createRow(aClipFile(blockCount = 3, gapMs = 30 + it), playback = playback) }
        rows.forEach { it.drawable.start() }
        fun arePlaying() = rows.map { it.shown.size > 3 }
        advanceTimeBy(2900)
        assertThat(arePlaying()).containsExactly(true, false, false).inOrder()
        advanceTimeBy(300)
        rows.forEach { it.shown.clear() }
        advanceTimeBy(2500)
        assertThat(arePlaying()).containsExactly(false, true, false).inOrder()
        advanceTimeBy(600)
        rows.forEach { it.shown.clear() }
        advanceTimeBy(2400)
        assertThat(arePlaying()).containsExactly(false, false, true).inOrder()
        assertThat(openCount).isAtMost(1)
    }

    @Test
    fun `more stickers play while the phone keeps up`() = runTest {
        val playback = createPlayback(most = 4)
        val rows = List(4) { createRow(aClipFile(blockCount = 30, gapMs = 30 + it), playback = playback) }
        rows.forEach { it.drawable.start() }
        advanceTimeBy(500)
        assertThat(openCount).isEqualTo(2)
        advanceTimeBy(3000)
        assertThat(openCount).isEqualTo(4)
    }

    @Test
    fun `fewer stickers play when their pictures come late`() = runTest {
        val playback = createPlayback(most = 4)
        val rows = List(3) {
            createRow(aClipFile(blockCount = 30, gapMs = 30 + it), playback) { clip ->
                FakeVp9Decoder(clip, beforePicture = { _, _ -> delay(200) }, onClose = ::onClose)
            }
        }
        rows.forEach { it.drawable.start() }
        advanceTimeBy(500)
        assertThat(openCount).isEqualTo(2)
        advanceTimeBy(10_000)
        assertThat(playback.slots.limit).isEqualTo(1)
        assertThat(openCount).isEqualTo(1)
    }

    @Test
    fun `one of two stickers that are late together stops, and the other plays on`() = runTest {
        val playback = createPlayback(most = 2)
        val rows = List(3) {
            createRow(aClipFile(blockCount = 40, gapMs = 30 + it), playback) { clip ->
                FakeVp9Decoder(clip, beforePicture = { _, _ -> delay(200) }, onClose = ::onClose)
            }
        }
        rows.forEach { it.drawable.start() }
        advanceTimeBy(5900)
        assertThat(playback.slots.limit).isEqualTo(2)
        assertThat(closedCount).isEqualTo(0)
        advanceTimeBy(500)
        assertThat(playback.slots.limit).isEqualTo(1)
        assertThat(openedCount).isEqualTo(2)
        assertThat(closedCount).isEqualTo(1)
    }

    @Test
    fun `a clip as fast as the screen isn't late`() = runTest {
        val playback = createPlayback(most = 2)
        // Blocks at the same time, which the reader spreads over the frames of a 60 Hz screen.
        val fastRow = createRow(aClipFile(blockCount = 60, gapMs = 0), playback, frameMs = 17)
        val rows = List(2) { createRow(aClipFile(gapMs = 40 + it), playback, frameMs = 17) }
        (listOf(fastRow) + rows).forEach { it.drawable.start() }
        repeat(60) {
            advanceTimeBy(1000)
            assertThat(playback.slots.limit).isEqualTo(2)
        }
        assertThat(fastRow.shown.size).isGreaterThan(200)
    }

    @Test
    fun `hidden pictures with long gaps don't keep a slot from others`() = runTest {
        listOf(setOf(1, 2, 3), setOf(1, 2, 3, 4)).forEach { hiddenPictures ->
            val playback = createPlayback(most = 1)
            val hostile = createRow(aClipFile(blockCount = 5, gapMs = 10_000), playback) {
                FakeVp9Decoder(it, hiddenPictures = hiddenPictures, onClose = ::onClose)
            }
            val other = createRow(aClipFile(gapMs = 30), playback)
            hostile.drawable.start()
            advanceTimeBy(10)
            other.drawable.start()
            advanceTimeBy(9000)
            assertThat(other.shown.size).isEqualTo(1)
            advanceTimeBy(2500)
            assertThat(other.shown.size).isGreaterThan(10)
            hostile.drawable.stop()
            other.drawable.stop()
        }
    }

    @Test
    fun `a decoder closes within two seconds during a long gap too`() = runTest {
        val row = createRow(aClipFile(blockCount = 5, gapMs = 10_000))
        row.drawable.start()
        advanceTimeBy(3500)
        assertThat(openCount).isEqualTo(1)
        row.isVisible = false
        advanceTimeBy(2100)
        assertThat(openCount).isEqualTo(0)
        advanceTimeBy(60_000)
        assertThat(openedCount).isEqualTo(1)
    }

    @Test
    fun `long clips on probation take turns, and one alone isn't cut off`() = runTest {
        val playback = createPlayback()
        val first = createRow(aClipFile(blockCount = 20, gapMs = 1000), playback)
        val second = createRow(aClipFile(blockCount = 21, gapMs = 1000), playback)
        listOf(first, second).forEach { strikes.add(it.sticker.id, before = 0) }
        first.drawable.start()
        advanceTimeBy(15_000)
        assertThat(openedCount).isEqualTo(1)
        second.drawable.start()
        advanceTimeBy(1500)
        assertThat(openedCount).isEqualTo(2)
        assertThat(openCount).isEqualTo(1)
        assertThat(second.shown.size).isGreaterThan(1)
        assertThat(strikes.count(first.sticker.id)).isEqualTo(1)
    }

    @Test
    fun `the stickers on the screen share a limit of memory`() = runTest {
        val heapByteCount = createRow().sticker.heapByteCount()
        val playback = createPlayback(memory = StickerMemory(heapByteCount * 3 / 2))
        val rows = List(3) { createRow(aClipFile(gapMs = 30 + it), playback) }
        rows[0].drawable.start()
        rows[1].drawable.start()
        advanceTimeBy(500)
        assertThat(openedCount).isEqualTo(1)
        assertThat(rows[1].shown.single().bitmap).isSameInstanceAs(rows[1].sticker.firstPicture)
        rows[0].drawable.stop()
        rows[2].drawable.start()
        advanceTimeBy(500)
        assertThat(openedCount).isEqualTo(2)
        assertThat(rows[2].numbers()).containsExactly(0, 1, 2)
    }

    @Test
    fun `the picture on the screen and the shared first one are never written`() = runTest {
        val row = createRow(aClipFile(blockCount = 5))
        row.drawable.start()
        repeat(200) {
            val last = row.shown.lastOrNull()
            advanceTimeBy(7)
            if (last != null && last === row.shown.last()) assertThat(numberOfColor(last.bitmap.getPixel(0, 0))).isEqualTo(last.number)
            assertThat(numberOfColor(row.sticker.firstPicture.getPixel(0, 0))).isEqualTo(0)
        }
        assertThat(row.shown.map { it.bitmap }.toSet()).hasSize(3)
    }

    @Test
    fun `a clip of one picture never opens a decoder`() = runTest {
        val row = createRow(aClipFile(blockCount = 1))
        row.drawable.start()
        advanceTimeBy(5000)
        assertThat(openedCount).isEqualTo(0)
    }

    @Test
    fun `a file that keeps failing gets one more try, then stays still`() = runTest {
        val row = createRow { FakeVp9Decoder(it, beforePicture = { _, number -> check(number < 2) }, onClose = ::onClose) }
        row.drawable.start()
        advanceTimeBy(500)
        assertThat(openedCount).isEqualTo(1)
        val lastPicture = row.shown.last()
        assertThat(lastPicture.number).isEqualTo(1)
        advanceTimeBy(1500)
        assertThat(openedCount).isEqualTo(2)
        advanceTimeBy(60_000)
        row.scrollIn()
        advanceTimeBy(60_000)
        assertThat(openedCount).isEqualTo(2)
        assertThat(openCount).isEqualTo(0)
        assertThat(row.shown.last().number).isEqualTo(1)
        assertThat(strikes.isRefused(row.sticker.id)).isTrue()
    }

    @Test
    fun `a file that fails only after a clean loop can't fail forever`() = runTest {
        var pictureCount = 0
        val row = createRow { FakeVp9Decoder(it, beforePicture = { _, _ -> check(++pictureCount % 5 != 0) }, onClose = ::onClose) }
        row.drawable.start()
        advanceTimeBy(120_000)
        row.scrollIn()
        advanceTimeBy(120_000)
        assertThat(openCount).isEqualTo(0)
        // The failures, and the turn that ended its probation.
        assertThat(openedCount).isAtMost(3)
    }

    @Test
    fun `a clip that gives no pictures ends`() = runTest {
        val row = createRow { FakeVp9Decoder(it, hiddenPictures = setOf(0, 1, 2), onClose = ::onClose) }
        row.drawable.start()
        advanceTimeBy(60_000)
        assertThat(openedCount).isEqualTo(2)
        assertThat(openCount).isEqualTo(0)
    }

    @Test
    fun `stickers that failed with another one all play again`() = runTest {
        val playback = createPlayback()
        var isCrashed = false
        val rows = List(2) {
            createRow(aClipFile(gapMs = 30 + it), playback) { clip ->
                FakeVp9Decoder(clip, beforePicture = { _, _ -> check(!isCrashed) }, onClose = ::onClose)
            }
        }
        rows.forEach { it.drawable.start() }
        advanceTimeBy(500)
        isCrashed = true
        advanceTimeBy(100)
        assertThat(openCount).isEqualTo(0)
        isCrashed = false
        advanceTimeBy(5000)
        assertThat(openCount).isEqualTo(2)
        rows.forEach { assertThat(strikes.count(it.sticker.id)).isEqualTo(0) }
    }

    @Test
    fun `without a free decoder it tries again after five seconds, while it is on the screen`() = runTest {
        var isTaken = true
        val row = createRow {
            if (isTaken) {
                openedCount--
                throw NoDecoderException(cause = null)
            }
            FakeVp9Decoder(it, onClose = ::onClose)
        }
        row.drawable.start()
        advanceTimeBy(4000)
        isTaken = false
        assertThat(openedCount).isEqualTo(0)
        advanceTimeBy(1500)
        assertThat(openedCount).isEqualTo(1)
        assertThat(strikes.count(row.sticker.id)).isEqualTo(0)
    }

    @Test
    fun `without memory it tries again after five seconds, without a strike`() = runTest {
        var isFull = true
        val row = createRow {
            FakeVp9Decoder(it, beforePicture = { _, _ -> if (isFull) throw OutOfMemoryError("Not really") }, onClose = ::onClose)
        }
        row.drawable.start()
        advanceTimeBy(4000)
        assertThat(openedCount).isEqualTo(1)
        assertThat(openCount).isEqualTo(0)
        isFull = false
        advanceTimeBy(1500)
        assertThat(openCount).isEqualTo(1)
        assertThat(strikes.count(row.sticker.id)).isEqualTo(0)
    }

    @Test
    fun `it fills its bounds and says the size of the clip`() = runTest {
        val row = createRow()
        assertThat(row.drawable.intrinsicWidth to row.drawable.intrinsicHeight).isEqualTo(4 to 4)
        row.drawable.alpha = 100
        assertThat(row.drawable.alpha).isEqualTo(100)
        row.scrollIn()
        assertThat(row.shown.single().bounds).isEqualTo(Rect(0, 0, 40, 40))
    }

    private data class Shown(val time: Long, val bitmap: Bitmap, val number: Int, val bounds: Rect)

    /** Draws a sticker one frame after it asks for it, while it is visible. */
    private class Row(
        val sticker: LoadedSticker,
        playback: StickerPlayback,
        private val scope: TestScope,
        var isVisible: Boolean,
        private val frameMs: Long,
    ) : Drawable.Callback {
        val drawable = WebmStickerDrawable(sticker, playback) { scope.testScheduler.currentTime }
        val shown = mutableListOf<Shown>()

        private val canvas = object : Canvas() {
            override fun drawBitmap(bitmap: Bitmap, src: Rect?, dst: Rect, paint: Paint?) {
                val picture = Shown(scope.testScheduler.currentTime, bitmap, numberOfColor(bitmap.getPixel(0, 0)), Rect(dst))
                if (shown.lastOrNull()?.bitmap !== bitmap) shown += picture
            }
        }

        init {
            drawable.setBounds(0, 0, 40, 40)
            drawable.callback = this
        }

        fun scrollIn() {
            isVisible = true
            drawable.draw(canvas)
        }

        fun numbers() = shown.map { it.number }.toSet()

        override fun invalidateDrawable(who: Drawable) {
            scope.backgroundScope.launch {
                delay(frameMs)
                if (isVisible) drawable.draw(canvas)
            }
        }

        override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) = Unit

        override fun unscheduleDrawable(who: Drawable, what: Runnable) = Unit
    }

    private fun onClose() {
        closedCount++
    }

    private suspend fun TestScope.createRow(
        file: ByteArray = aClipFile(),
        playback: StickerPlayback? = null,
        isVisible: Boolean = true,
        frameMs: Long = 1,
        createDecoder: (WebmClip) -> Vp9Decoder = { FakeVp9Decoder(it, onClose = ::onClose) },
    ): Row {
        val worker = StandardTestDispatcher(testScheduler)
        val loader = StickerLoader(listOf("fake"), { _, clip -> FakeVp9Decoder(clip) }, StickerStrikes(), worker, Semaphore(1), 1)
        val sticker = loader.load(readWebm(file), sampleSize = 1)
        createDecoders[sticker.clip.durationMs] = createDecoder
        return Row(sticker, playback ?: createPlayback(), this, isVisible, frameMs)
    }

    private val createDecoders = mutableMapOf<Long, (WebmClip) -> Vp9Decoder>()

    private fun TestScope.createPlayback(most: Int = 6, memory: StickerMemory = StickerMemory(1024 * 1024)): StickerPlayback {
        val worker = StandardTestDispatcher(testScheduler)
        val open = { _: String, clip: WebmClip ->
            openedCount++
            createDecoders.getValue(clip.durationMs)(clip)
        }
        return StickerPlayback(
            loader = StickerLoader(listOf("fake"), open, strikes, worker, Semaphore(1), 1),
            strikes = strikes,
            slots = PlayingSlots(most) { testScheduler.currentTime },
            memory = memory,
            conversions = Semaphore(1),
            open = open,
            scope = backgroundScope,
            worker = worker,
        )
    }
}
