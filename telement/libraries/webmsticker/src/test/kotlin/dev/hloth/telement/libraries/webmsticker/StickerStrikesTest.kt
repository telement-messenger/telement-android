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
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StickerStrikesTest {
    private val strikes = StickerStrikes()

    @Test
    fun `a file is refused after two strikes, and a clean loop forgives it`() {
        assertThat(strikes.isRefused("a")).isFalse()
        strikes.add("a", before = 0)
        assertThat(strikes.isRefused("a")).isFalse()
        strikes.clear("a")
        strikes.add("a", before = 0)
        assertThat(strikes.isRefused("a")).isFalse()
        strikes.add("a", before = 1)
        assertThat(strikes.isRefused("a")).isTrue()
        assertThat(strikes.isRefused("b")).isFalse()
    }

    @Test
    fun `rows of one file that fail together give it one strike`() {
        strikes.add("a", before = 0)
        strikes.add("a", before = 0)
        assertThat(strikes.count("a")).isEqualTo(1)
    }

    @Test
    fun `only the last 64 files are remembered`() {
        repeat(65) { strikes.add("$it", before = 1) }
        assertThat(strikes.isRefused("0")).isFalse()
        assertThat(strikes.isRefused("1")).isTrue()
        assertThat(strikes.isRefused("64")).isTrue()
    }

    @Test
    fun `files with a strike take turns, and the others don't wait for them`() = runTest {
        strikes.add("a", before = 0)
        strikes.add("b", before = 0)
        val log = mutableListOf<String>()
        val gates = mapOf("a" to CompletableDeferred<Unit>(), "b" to CompletableDeferred(), "c" to CompletableDeferred())
        gates.forEach { (id, gate) ->
            launch {
                strikes.onProbation(id) { strikesBefore ->
                    log += "$id starts with $strikesBefore"
                    gate.await()
                }
            }
        }
        runCurrent()
        assertThat(log).containsExactly("a starts with 1", "c starts with 0")
        assertThat(strikes.isProbationAwaited).isTrue()
        // Forgiven while it waited, so it no longer needs to be alone.
        strikes.clear("b")
        gates.getValue("a").complete(Unit)
        runCurrent()
        assertThat(log.last()).isEqualTo("b starts with 0")
        assertThat(strikes.isProbationAwaited).isFalse()
        strikes.add("d", before = 0)
        launch { strikes.onProbation("d") { log += "d starts with $it" } }
        runCurrent()
        assertThat(log.last()).isEqualTo("d starts with 1")
        gates.values.forEach { it.complete(Unit) }
    }
}
