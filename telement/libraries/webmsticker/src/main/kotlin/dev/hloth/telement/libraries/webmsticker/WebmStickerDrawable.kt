/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

private const val DRAW_TIMEOUT_MS = 1000L
private const val LONGEST_WAIT_MS = 1000L
private const val LATE_MS = 50
private const val PICTURES_PER_REPORT = 30
private const val LATE_PICTURES_ALLOWED = 3
private const val TURN_TO_LOOP_END_MS = 3000
private const val LONGEST_TURN_MS = 10_000
private const val RETRY_AFTER_FAILURE_MS = 1000L
private const val RETRY_WITHOUT_RESOURCES_MS = 5000L
private const val MAX_FAILURES = 2

/**
 * A playing sticker. It decodes only while it is drawn: a picture that isn't drawn within a second ends its session,
 * which closes its decoder, and the next draw starts a new one. For the main thread.
 */
internal class WebmStickerDrawable(
    sticker: LoadedSticker,
    private val playback: StickerPlayback,
    private val clock: () -> Long = SystemClock::uptimeMillis,
) : Drawable(), Animatable {
    private enum class TurnEnd { HandedOver, NotDrawn, NoResources, Failed, Refused }

    private val clipWidth = sticker.clip.width
    private val clipHeight = sticker.clip.height
    private val firstPicture = sticker.firstPicture
    private val strikes = playback.strikes
    private val slots = playback.slots
    private val worker = playback.worker
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    // Null once it won't play, as its file and its alpha take a lot of memory.
    private var playable = sticker.takeIf { it.clip.frames.size > 1 }
    private var isHeld = false
    private var isStarted = false
    private var session: Job? = null

    private var onScreen = firstPicture
    private var due: Bitmap? = null
    private var drawn: CompletableDeferred<Unit>? = null

    override fun draw(canvas: Canvas) {
        due?.let { onScreen = it }
        due = null
        canvas.drawBitmap(onScreen, null, bounds, paint)
        drawn?.complete(Unit)
        val sticker = playable
        if (isStarted && session == null && sticker != null) startSession(sticker)
    }

    override fun start() {
        if (isStarted) return
        isStarted = true
        playable?.let(::hold)
        invalidateSelf()
    }

    override fun stop() {
        isStarted = false
        session?.cancel()
        session = null
        drawn = null
        due = null
        onScreen = firstPicture
        release()
    }

    override fun isRunning() = isStarted

    override fun getIntrinsicWidth() = clipWidth

    override fun getIntrinsicHeight() = clipHeight

    override fun getAlpha() = paint.alpha

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun getColorFilter(): ColorFilter? = paint.colorFilter

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    private fun hold(sticker: LoadedSticker) {
        isHeld = playback.memory.hold(sticker)
        if (isHeld) return
        Timber.d("The stickers on the screen leave no memory for one of ${clipWidth}x$clipHeight to play")
        playable = null
    }

    private fun release() {
        if (isHeld) playable?.let(playback.memory::release)
        isHeld = false
    }

    private fun giveUp() {
        release()
        playable = null
    }

    private fun startSession(sticker: LoadedSticker) {
        // The scope dispatches, so nothing of it runs inside draw().
        session = playback.scope.launch {
            try {
                playInTurns(sticker)
            } finally {
                if (session === coroutineContext.job) session = null
            }
        }
    }

    private suspend fun playInTurns(sticker: LoadedSticker) {
        var failures = 0
        while (true) {
            // Probation comes first, so that a file waiting for it holds no slot.
            val end = strikes.onProbation(sticker.id) { strikesBefore -> slots.withSlot { playTurn(sticker, strikesBefore) } }
            when (end) {
                TurnEnd.HandedOver -> Unit
                // It may have been drawn while its decoder closed, and that draw couldn't start a session.
                TurnEnd.NotDrawn -> if (drawn?.isCompleted != true) return
                TurnEnd.NoResources -> delay(RETRY_WITHOUT_RESOURCES_MS)
                TurnEnd.Failed -> if (++failures < MAX_FAILURES) delay(RETRY_AFTER_FAILURE_MS) else giveUp()
                TurnEnd.Refused -> giveUp()
            }
            if (playable == null) return
        }
    }

    private suspend fun playTurn(sticker: LoadedSticker, strikesBefore: Int): TurnEnd {
        if (strikes.isRefused(sticker.id)) return TurnEnd.Refused
        // After a wait, only a sticker that is still on the screen opens a decoder.
        if (!show(onScreen)) return TurnEnd.NotDrawn
        return try {
            playWithDecoder(sticker, isOnProbation = strikesBefore > 0)
        } catch (e: CancellationException) {
            throw e
        } catch (e: NoDecoderException) {
            endWithoutResources(e)
        } catch (e: OutOfMemoryError) {
            // Says more about the phone than about this file, and must not end the app.
            endWithoutResources(e)
        } catch (e: Exception) {
            Timber.w(e, "A playing sticker of ${clipWidth}x$clipHeight failed")
            strikes.add(sticker.id, strikesBefore)
            TurnEnd.Failed
        }
    }

    private fun endWithoutResources(cause: Throwable): TurnEnd {
        Timber.w(cause, "No decoder or memory for a playing sticker of ${clipWidth}x$clipHeight")
        slots.report(keptUp = false, since = clock())
        return TurnEnd.NoResources
    }

    private suspend fun playWithDecoder(sticker: LoadedSticker, isOnProbation: Boolean): TurnEnd {
        // Kept outside of withContext, which drops its result when the session is canceled meanwhile.
        var decoder: Vp9Decoder? = null
        try {
            val pictures = withContext(worker) {
                val opened = playback.openDecoder(sticker).also { decoder = it }
                StickerPictures(opened, sticker.clip, sticker.masks, sticker.sampleSize, playback.conversions)
            }
            return Turn(sticker, pictures, isOnProbation).play()
        } finally {
            withContext(NonCancellable + worker) { decoder?.close() }
        }
    }

    /** Returns whether [picture] was drawn. */
    private suspend fun show(picture: Bitmap): Boolean {
        val signal = CompletableDeferred<Unit>()
        drawn = signal
        due = picture
        invalidateSelf()
        withTimeoutOrNull(DRAW_TIMEOUT_MS) { signal.await() }
        if (!signal.isCompleted) due = null
        return signal.isCompleted
    }

    private inner class Turn(sticker: LoadedSticker, private val pictures: StickerPictures, private val isOnProbation: Boolean) {
        private val id = sticker.id
        private val clip = sticker.clip

        // Never the bitmaps of another turn, whose last conversion may still be running after a cancellation.
        private val spares = List(2) { pictures.newBitmap() }
        private val startedAt = clock()
        private var dueAt = startedAt
        private var previousStart: Long? = null
        private var reportSince = startedAt
        private var shownSinceReport = 0
        private var lateSinceReport = 0

        suspend fun play(): TurnEnd {
            while (true) {
                playLoop()?.let { return it }
                strikes.clear(id)
                val hasPlayedEnough = slots.hasWaiting && clock() - startedAt >= TURN_TO_LOOP_END_MS
                // Off probation, it lets the next file have it.
                if (hasPlayedEnough || isOnProbation) return TurnEnd.HandedOver
            }
        }

        /** Plays the clip once. Returns null at its end, or why it stopped before. */
        private suspend fun playLoop(): TurnEnd? {
            withContext(worker) { pictures.startOver() }
            var isEmpty = true
            while (true) {
                val target = if (onScreen === spares[0]) spares[1] else spares[0]
                val number = withContext(worker) { pictures.next(target) } ?: break
                isEmpty = false
                waitFor(clip.frames[number].startMs)?.let { return it }
                if (!show(target)) return TurnEnd.NotDrawn
                if (isTurnOver()) return TurnEnd.HandedOver
            }
            if (isEmpty) throw StickerDecodingException("A clip without pictures")
            return null
        }

        /**
         * Waits until a picture is due. When it is late, all after it move, so the sticker plays slower but doesn't jump.
         * Returns null then, or why the turn ended before.
         */
        private suspend fun waitFor(start: Long): TurnEnd? {
            val gap = previousStart?.let { if (start > it) start - it else clip.durationMs - it + start } ?: 0
            previousStart = start
            dueAt += gap
            // Hidden pictures may add up to more than an hour, with the decoder open.
            while (dueAt - clock() > LONGEST_WAIT_MS) {
                delay(LONGEST_WAIT_MS)
                if (!show(onScreen)) return TurnEnd.NotDrawn
                if (isTurnTooLong()) return TurnEnd.HandedOver
            }
            delay(dueAt - clock())
            if (clock() - dueAt > LATE_MS) {
                dueAt = clock()
                lateSinceReport++
            }
            return null
        }

        private fun isTurnOver(): Boolean {
            if (++shownSinceReport == PICTURES_PER_REPORT) {
                val hasToLeave = slots.report(keptUp = lateSinceReport <= LATE_PICTURES_ALLOWED, since = reportSince)
                shownSinceReport = 0
                lateSinceReport = 0
                reportSince = clock()
                if (hasToLeave) return true
            }
            return isTurnTooLong()
        }

        private fun isTurnTooLong(): Boolean {
            val isAwaited = slots.hasWaiting || isOnProbation && strikes.isProbationAwaited
            return isAwaited && clock() - startedAt >= LONGEST_TURN_MS
        }
    }
}
