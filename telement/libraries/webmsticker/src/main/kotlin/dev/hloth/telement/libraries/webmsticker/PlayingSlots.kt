/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

import kotlinx.coroutines.CompletableDeferred
import timber.log.Timber
import kotlin.math.min

private const val FIRST_LIMIT = 2
private const val RAISE_PAUSE_MS = 60_000

/**
 * Lets as many stickers play at once as the phone keeps up with; the others wait for their turn. For the main thread.
 * @param most the most stickers that may ever play at once.
 * @param clock the time in milliseconds.
 */
internal class PlayingSlots(private val most: Int, private val clock: () -> Long) {
    private val waiting = ArrayDeque<CompletableDeferred<Unit>>()
    private var playing = 0
    private var lastCutAt: Long? = null

    var limit = min(FIRST_LIMIT, most)
        private set

    val hasWaiting: Boolean
        get() = waiting.isNotEmpty()

    /** Runs [block] once there is a slot, first come, first served. */
    suspend fun <T> withSlot(block: suspend () -> T): T {
        takeSlot()
        try {
            return block()
        } finally {
            releaseSlot()
        }
    }

    /**
     * Tells whether a sticker kept up since a time. Late pictures from before the last cut say nothing about the new
     * limit, so stickers that are late together lower it once.
     * @return whether the sticker has to give up its slot, which only the one that lowered the limit does.
     */
    fun report(keptUp: Boolean, since: Long): Boolean {
        val cutAt = lastCutAt
        if (keptUp) {
            val hasPaused = cutAt == null || clock() - cutAt >= RAISE_PAUSE_MS
            if (hasWaiting && limit < most && hasPaused) {
                setLimit(limit + 1)
                grantSlots()
            }
            return false
        }
        if (cutAt != null && since < cutAt) return false
        lastCutAt = clock()
        if (limit == 1) return false
        setLimit(limit - 1)
        return playing > limit
    }

    private fun setLimit(newLimit: Int) {
        Timber.d("$newLimit stickers may play at once, not $limit")
        limit = newLimit
    }

    private suspend fun takeSlot() {
        if (playing < limit && !hasWaiting) {
            playing++
            return
        }
        val turn = CompletableDeferred<Unit>()
        waiting.addLast(turn)
        var isTaken = false
        try {
            turn.await()
            isTaken = true
        } finally {
            // A sticker that stops just after it was granted a slot passes it on.
            if (!isTaken && !waiting.remove(turn)) releaseSlot()
        }
    }

    private fun releaseSlot() {
        playing--
        grantSlots()
    }

    private fun grantSlots() {
        while (playing < limit && hasWaiting) {
            playing++
            waiting.removeFirst().complete(Unit)
        }
    }
}
