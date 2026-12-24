/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.messages.impl.telement.reactions

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import io.element.android.features.messages.impl.actionlist.ActionListState
import io.element.android.features.messages.impl.actionlist.ActionListView
import io.element.android.features.messages.impl.actionlist.anActionListState
import io.element.android.features.messages.impl.crypto.sendfailure.VerifiedUserSendFailure
import io.element.android.features.messages.impl.timeline.aTimelineItemEvent
import io.element.android.features.messages.impl.timeline.aTimelineItemReactions
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.setSafeContent
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

class QuickReactionsRowTest : RobolectricTest() {
    @Test
    @Config(qualifiers = "h1024dp")
    fun `an own reaction is marked in any of its forms`() = runAndroidComposeUiTest<ComponentActivity> {
        // The user has reacted with the thumbs up with U+FE0F
        val bareThumbsUp = "\uD83D\uDC4D"
        setSafeContent {
            ActionListView(
                state = anActionListState(
                    target = ActionListState.Target.Success(
                        event = aTimelineItemEvent(timelineItemReactions = aTimelineItemReactions(count = 1, isHighlighted = true)),
                        sentTimeFull = "",
                        displayEmojiReactions = true,
                        verifiedUserSendFailure = VerifiedUserSendFailure.None,
                        recentEmojis = persistentListOf(bareThumbsUp, "🔥"),
                        actions = persistentListOf(),
                    ),
                ),
                onSelectAction = { _, _ -> },
                onEmojiReactionClick = { _, _ -> },
                onCustomReactionClick = {},
                onVerifiedUserSendFailureClick = {},
            )
        }

        val context = RuntimeEnvironment.getApplication()
        onNode(hasClickLabel(context.getString(CommonStrings.a11y_remove_reaction_with, bareThumbsUp))).assertExists()
        onNode(hasClickLabel(context.getString(CommonStrings.a11y_react_with, "🔥"))).assertExists()
    }

    private fun hasClickLabel(label: String) = SemanticsMatcher("has the click label $label") {
        it.config.getOrNull(SemanticsActions.OnClick)?.label == label
    }
}
