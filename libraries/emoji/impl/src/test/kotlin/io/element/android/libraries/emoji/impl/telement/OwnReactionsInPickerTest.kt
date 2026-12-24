/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.libraries.emoji.impl.telement

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import io.element.android.emojibasebindings.Emoji
import io.element.android.libraries.designsystem.theme.components.SearchBarResultState
import io.element.android.libraries.emoji.impl.picker.EmojiPickerView
import io.element.android.libraries.emoji.impl.picker.aDefaultEmojiPickerState
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.setSafeContent
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import org.junit.Test

class OwnReactionsInPickerTest : RobolectricTest() {
    @Test
    fun `an own reaction is marked in any of its forms`() = runAndroidComposeUiTest<ComponentActivity> {
        setSafeContent {
            EmojiPickerView(
                state = aDefaultEmojiPickerState(
                    isSearchActive = true,
                    searchQuery = "a",
                    searchResults = SearchBarResultState.Results(persistentListOf(anEmoji("heart", HEART), anEmoji("fire", FIRE))),
                ),
                onSelectEmoji = {},
                selectedEmojis = persistentSetOf(BARE_HEART),
                contentDescription = { emoji, isSelected -> "${emoji.label} $isSelected" },
            )
        }

        onNodeWithContentDescription("heart true").assertExists()
        onNodeWithContentDescription("fire false").assertExists()
    }

    private fun anEmoji(label: String, unicode: String) = Emoji(
        hexcode = "",
        label = label,
        tags = null,
        shortcodes = persistentListOf(),
        unicode = unicode,
        skins = null,
    )
}
