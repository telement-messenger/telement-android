/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.emoji.impl.telement

import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.accountdata.test.FakeGlobalAccountData
import dev.hloth.telement.libraries.wire.WireKeys.RECENT_EMOJI
import dev.hloth.telement.libraries.wire.WireKeys.RECENT_EMOJI_LEGACY
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonArray
import org.junit.Test

class RecentEmojiStoreTest {
    @Test
    fun `the forms of an emoji count as one, in the picker's form and with both totals`() = runTest {
        val accountData = FakeGlobalAccountData(RECENT_EMOJI to aHistory(BARE_THUMBS_UP to 4, BARE_HEART to 3, HEART to 2))
        val store = createStore(accountData)

        assertThat(store.mostUsed().getOrThrow()).containsExactly(HEART, THUMBS_UP).inOrder()

        assertThat(store.add(HEART).isSuccess).isTrue()
        assertThat(accountData.contents[RECENT_EMOJI].toString()).isEqualTo(aHistory(HEART to 6, THUMBS_UP to 4))
    }

    @Test
    fun `a new emoji comes first, in the picker's form`() = runTest {
        val accountData = FakeGlobalAccountData()
        val store = createStore(accountData)

        store.add(FIRE)
        store.add(BARE_HEART)
        store.add(DARK_THUMBS_UP)
        store.add("mxc://example.org/emoji")

        assertThat(accountData.contents[RECENT_EMOJI].toString())
            .isEqualTo(aHistory("mxc://example.org/emoji" to 1, DARK_THUMBS_UP to 1, HEART to 1, FIRE to 1))
    }

    @Test
    fun `the most used are first, of equal ones the most recent, and only those of the picker`() = runTest {
        val history = aHistory(FIRE to 1, "mxc://example.org/emoji" to 9, DARK_THUMBS_UP to 3, HEART to 1, THUMBS_UP to 3)

        val mostUsed = createStore(FakeGlobalAccountData(RECENT_EMOJI to history)).mostUsed()

        assertThat(mostUsed.getOrThrow()).containsExactly(DARK_THUMBS_UP, THUMBS_UP, FIRE, HEART).inOrder()
    }

    @Test
    fun `the legacy history counts only where it has a higher total, and is never written`() = runTest {
        val legacyHistory = """{"recent_emoji":[["$BARE_HEART",6],["$FIRE",3],["$THUMBS_UP",1]]}"""
        val accountData = FakeGlobalAccountData(
            RECENT_EMOJI to aHistory(THUMBS_UP to 2, BARE_HEART to 3, HEART to 2),
            RECENT_EMOJI_LEGACY to legacyHistory,
        )
        val store = createStore(accountData)

        assertThat(store.mostUsed().getOrThrow()).containsExactly(HEART, FIRE, THUMBS_UP).inOrder()

        store.add(THUMBS_UP)
        assertThat(accountData.contents[RECENT_EMOJI].toString()).isEqualTo(aHistory(THUMBS_UP to 3, HEART to 6, FIRE to 3))
        assertThat(accountData.contents[RECENT_EMOJI_LEGACY].toString()).isEqualTo(legacyHistory)
    }

    @Test
    fun `a legacy copy of the same uses doesn't count twice`() = runTest {
        val accountData = FakeGlobalAccountData(
            RECENT_EMOJI to aHistory(BARE_HEART to 3, HEART to 2),
            RECENT_EMOJI_LEGACY to """{"recent_emoji":[["$BARE_HEART",4]]}""",
        )

        createStore(accountData).add(HEART)

        assertThat(accountData.contents[RECENT_EMOJI].toString()).isEqualTo(aHistory(HEART to 6))
    }

    @Test
    fun `keeps 100 emoji and what else is in the account data`() = runTest {
        val history = aHistoryOf((1..100).map { "emoji $it" to it })
        val accountData = FakeGlobalAccountData(RECENT_EMOJI to history.dropLast(1) + ""","other":{"a":[1]}}""")

        createStore(accountData).add(FIRE)

        val content = accountData.contents.getValue(RECENT_EMOJI)
        val entries = content.getValue("recent_emoji").jsonArray
        assertThat(entries).hasSize(100)
        assertThat(entries.first().toString()).isEqualTo("""{"emoji":"$FIRE","total":1}""")
        assertThat(entries.last().toString()).isEqualTo("""{"emoji":"emoji 99","total":99}""")
        assertThat(content["other"].toString()).isEqualTo("""{"a":[1]}""")
    }

    @Test
    fun `reports what fails`() = runTest {
        val accountData = FakeGlobalAccountData(failure = IllegalStateException("Offline"))

        assertThat(createStore(accountData).mostUsed().isFailure).isTrue()
        assertThat(createStore(accountData).add(FIRE).isFailure).isTrue()
    }

    private fun createStore(accountData: FakeGlobalAccountData) = RecentEmojiStore(
        accountData = accountData,
        emojibaseProvider = aPickerWithFewEmoji(),
    )

    private fun aHistory(vararg totals: Pair<String, Int>) = aHistoryOf(totals.asList())

    private fun aHistoryOf(totals: List<Pair<String, Int>>): String {
        val entries = totals.joinToString(",") { (emoji, total) -> """{"emoji":"$emoji","total":$total}""" }
        return """{"recent_emoji":[$entries]}"""
    }
}
