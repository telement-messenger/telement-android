/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayingSlotsTest {
    private val playing = mutableListOf<Int>()

    @Test
    fun `slots go to who came first`() = runTest {
        val slots = createSlots()
        val players = List(5) { play(slots, it) }
        assertThat(playing).containsExactly(0, 1).inOrder()
        assertThat(slots.hasWaiting).isTrue()
        players[1].stop()
        assertThat(playing).containsExactly(0, 2).inOrder()
        players[0].stop()
        players[2].stop()
        assertThat(playing).containsExactly(3, 4).inOrder()
        assertThat(slots.hasWaiting).isFalse()
        players.forEach { it.stop() }
    }

    @Test
    fun `the limit grows to the maximum while stickers wait and keep up`() = runTest {
        val slots = createSlots(most = 4)
        val players = List(5) { play(slots, it) }
        repeat(10) { slots.report(keptUp = true, since = currentTime) }
        runCurrent()
        assertThat(playing).containsExactly(0, 1, 2, 3)
        players[4].stop()
        assertThat(slots.hasWaiting).isFalse()
        assertThat(slots.report(keptUp = false, since = currentTime)).isTrue()
        assertThat(slots.limit).isEqualTo(3)
        players.forEach { it.stop() }
    }

    @Test
    fun `the limit doesn't grow while nobody waits`() = runTest {
        val slots = createSlots()
        val player = play(slots, 0)
        slots.report(keptUp = true, since = currentTime)
        assertThat(slots.limit).isEqualTo(2)
        player.stop()
    }

    @Test
    fun `a late sticker lowers the limit for a minute, to one at least`() = runTest {
        val slots = createSlots()
        val players = List(3) { play(slots, it) }
        assertThat(slots.report(keptUp = false, since = currentTime)).isTrue()
        assertThat(slots.limit).isEqualTo(1)
        assertThat(slots.report(keptUp = false, since = currentTime)).isFalse()
        assertThat(slots.limit).isEqualTo(1)
        advanceTimeBy(59_999)
        slots.report(keptUp = true, since = currentTime)
        assertThat(slots.limit).isEqualTo(1)
        advanceTimeBy(1)
        slots.report(keptUp = true, since = currentTime)
        assertThat(slots.limit).isEqualTo(2)
        players.forEach { it.stop() }
    }

    @Test
    fun `stickers that were late together lower the limit once, and one of them leaves`() = runTest {
        val slots = createSlots(most = 3)
        val players = List(4) { play(slots, it) }
        slots.report(keptUp = true, since = currentTime)
        assertThat(slots.limit).isEqualTo(3)
        advanceTimeBy(1000)
        assertThat(List(3) { slots.report(keptUp = false, since = 0) }).containsExactly(true, false, false).inOrder()
        assertThat(slots.limit).isEqualTo(2)
        advanceTimeBy(1000)
        slots.report(keptUp = false, since = 1000)
        assertThat(slots.limit).isEqualTo(1)
        players.forEach { it.stop() }
    }

    @Test
    fun `nobody leaves when fewer play than the lowered limit allows`() = runTest {
        val slots = createSlots()
        val player = play(slots, 0)
        assertThat(slots.report(keptUp = false, since = currentTime)).isFalse()
        assertThat(slots.limit).isEqualTo(1)
        player.stop()
    }

    @Test
    fun `a sticker that stops while waiting leaves the queue`() = runTest {
        val slots = createSlots()
        val players = List(4) { play(slots, it) }
        players[2].stop()
        players[0].stop()
        assertThat(playing).containsExactly(1, 3)
        players.forEach { it.stop() }
        assertThat(slots.hasWaiting).isFalse()
    }

    @Test
    fun `a sticker that stops just as it gets a slot passes it on`() = runTest {
        val slots = createSlots(most = 1)
        val end = CompletableDeferred<Unit>()
        launch { slots.withSlot { end.await() } }
        runCurrent()
        val second = play(slots, 1)
        val third = play(slots, 2)
        end.complete(Unit)
        // The first one's slot is granted to the second when it runs, before the second can.
        launch { second.cancel() }
        runCurrent()
        assertThat(playing).containsExactly(2)
        third.stop()
        val fourth = play(slots, 3)
        assertThat(playing).containsExactly(3)
        fourth.stop()
    }

    private fun TestScope.createSlots(most: Int = 6) = PlayingSlots(most) { currentTime }

    private val TestScope.currentTime get() = testScheduler.currentTime

    private fun TestScope.play(slots: PlayingSlots, number: Int): Job {
        val player = launch {
            slots.withSlot {
                playing += number
                try {
                    CompletableDeferred<Unit>().await()
                } finally {
                    playing -= number
                }
            }
        }
        runCurrent()
        return player
    }

    private suspend fun Job.stop() {
        cancelAndJoin()
        yield()
    }
}
