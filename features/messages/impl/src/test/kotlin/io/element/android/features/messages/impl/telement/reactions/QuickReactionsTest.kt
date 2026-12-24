/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telement.reactions

import com.google.common.truth.Truth.assertThat
import org.junit.Test

// Written as code points, as U+FE0F can't be seen
private const val THUMBS_UP = "\uD83D\uDC4D\uFE0F"
private const val HEART = "\u2764\uFE0F"

class QuickReactionsTest {
    @Test
    fun `the default reactions for a user who hasn't used any emoji`() {
        assertThat(quickReactions(emptyList())).containsExactly(THUMBS_UP, HEART, "🔥", "🥰", "👏", "😁").inOrder()
    }

    @Test
    fun `the most used emoji come first, and the default ones fill up`() {
        assertThat(quickReactions(listOf("😂", "🔥", "🙏"))).containsExactly("😂", "🔥", "🙏", THUMBS_UP, HEART, "🥰").inOrder()
    }

    @Test
    fun `an emoji shows once, whichever form it has`() {
        val bareHeart = "\u2764"

        assertThat(quickReactions(listOf(bareHeart))).containsExactly(bareHeart, THUMBS_UP, "🔥", "🥰", "👏", "😁").inOrder()
    }

    @Test
    fun `there are never more than six`() {
        val mostUsed = listOf("😂", "🙏", "🎉", "😢", "🤔", "👀", "🍕")

        assertThat(quickReactions(mostUsed)).containsExactly("😂", "🙏", "🎉", "😢", "🤔", "👀").inOrder()
    }
}
