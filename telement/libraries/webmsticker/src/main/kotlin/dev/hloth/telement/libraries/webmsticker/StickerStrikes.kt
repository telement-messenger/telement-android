/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

import kotlinx.coroutines.sync.Mutex
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max

private const val MAX_FILES = 64
private const val MAX_STRIKES = 2

/**
 * Counts how often a sticker's file made a decoder fail, so that a file that breaks decoders isn't tried forever. It
 * remembers the last files until the app restarts. Any thread may use it.
 */
internal class StickerStrikes {
    private val strikes = object : LinkedHashMap<String, Int>(MAX_FILES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>) = size > MAX_FILES
    }
    private val probation = Mutex()
    private val waitingForProbation = AtomicInteger()

    val isProbationAwaited: Boolean
        get() = waitingForProbation.get() > 0

    fun count(id: String): Int = synchronized(strikes) { strikes[id] ?: 0 }

    fun isRefused(id: String): Boolean = count(id) >= MAX_STRIKES

    /** Adds a strike to the [before] there were when the attempt began, so rows that fail together count as one failure. */
    fun add(id: String, before: Int) {
        synchronized(strikes) { strikes[id] = max(strikes[id] ?: 0, before + 1) }
    }

    fun clear(id: String) {
        synchronized(strikes) { strikes.remove(id) }
    }

    /** Runs [block] with the strikes of a file. Files that have any play one at a time, so the one to blame shows itself. */
    suspend fun <T> onProbation(id: String, block: suspend (strikesBefore: Int) -> T): T {
        if (count(id) == 0) return block(0)
        waitForProbation()
        try {
            // It may have been forgiven while it waited.
            val strikesBefore = count(id)
            if (strikesBefore > 0) return block(strikesBefore)
        } finally {
            probation.unlock()
        }
        return block(0)
    }

    private suspend fun waitForProbation() {
        waitingForProbation.incrementAndGet()
        try {
            probation.lock()
        } finally {
            waitingForProbation.decrementAndGet()
        }
    }
}
