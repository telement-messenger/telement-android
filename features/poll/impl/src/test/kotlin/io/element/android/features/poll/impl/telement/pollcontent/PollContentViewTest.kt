/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.poll.impl.telement.pollcontent

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import com.google.common.truth.Truth.assertThat
import io.element.android.features.poll.api.pollcontent.PollAnswerItem
import io.element.android.features.poll.api.pollcontent.PollContentView
import io.element.android.features.poll.api.pollcontent.aPollAnswerItem
import io.element.android.features.poll.api.pollcontent.aPollContentState
import io.element.android.libraries.matrix.api.poll.PollAnswer
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class PollContentViewTest : RobolectricTest() {
    @Test
    fun `a tap on an answer votes for it`() {
        assertThat(votesAfterTapOn(PIZZA, selected = emptySet())).containsExactly(listOf(PIZZA.id))
    }

    @Test
    fun `a tap on another answer replaces the user's vote`() {
        assertThat(votesAfterTapOn(PIZZA, selected = setOf(PASTA))).containsExactly(listOf(PIZZA.id))
    }

    @Test
    fun `a tap on the answer the user voted for changes nothing`() {
        assertThat(votesAfterTapOn(PIZZA, selected = setOf(PIZZA))).isEmpty()
    }

    @Test
    fun `a tap on one of two answers the user voted for elsewhere makes it the only one`() {
        assertThat(votesAfterTapOn(PIZZA, selected = setOf(PIZZA, PASTA))).containsExactly(listOf(PIZZA.id))
    }

    private fun votesAfterTapOn(answer: PollAnswer, selected: Set<PollAnswer>): List<List<String>> {
        val votes = mutableListOf<List<String>>()
        runAndroidComposeUiTest<ComponentActivity> {
            setContent {
                PollContentView(
                    state = aPollContentState(
                        eventId = AN_EVENT_ID,
                        answerItems = persistentListOf(anAnswerItem(PIZZA, selected), anAnswerItem(PASTA, selected)),
                    ),
                    onSendPollResponse = { _, answerIds -> votes.add(answerIds) },
                    onEditPoll = {},
                    onEndPoll = {},
                )
            }
            onNodeWithText(answer.text, useUnmergedTree = true).performClick()
        }
        return votes
    }

    private fun anAnswerItem(answer: PollAnswer, selected: Set<PollAnswer>): PollAnswerItem {
        return aPollAnswerItem(answer = answer, isSelected = answer in selected)
    }
}

private val PIZZA = PollAnswer("id_1", "Pizza")
private val PASTA = PollAnswer("id_2", "Pasta")
