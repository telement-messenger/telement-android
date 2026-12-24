/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telement.reactions

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.emoji.api.recentemojis.AddRecentEmoji
import io.element.android.libraries.matrix.api.timeline.item.event.toEventOrTransactionId
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.timeline.FakeTimeline
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ChooseReactionTest {
    private val counted = mutableListOf<String>()
    private val addRecentEmoji = AddRecentEmoji { emoji ->
        counted += emoji
        Result.success(Unit)
    }

    @Test
    fun `a reaction that is added counts`() = runTest {
        val timeline = aTimeline(Result.success(true))

        timeline.chooseReaction("🔥", AN_EVENT_ID.toEventOrTransactionId(), addRecentEmoji)

        assertThat(counted).containsExactly("🔥")
    }

    @Test
    fun `a reaction that is removed or fails doesn't count`() = runTest {
        aTimeline(Result.success(false)).chooseReaction("🔥", AN_EVENT_ID.toEventOrTransactionId(), addRecentEmoji)
        aTimeline(Result.failure(Exception())).chooseReaction("🔥", AN_EVENT_ID.toEventOrTransactionId(), addRecentEmoji)

        assertThat(counted).isEmpty()
    }

    private fun aTimeline(toggleResult: Result<Boolean>) = FakeTimeline().apply {
        toggleReactionLambda = { _, _ -> toggleResult }
    }
}
