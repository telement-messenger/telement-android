/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telement.messagecomposer

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import io.element.android.features.messages.impl.R
import io.element.android.features.messages.impl.messagecomposer.AttachmentsBottomSheet
import io.element.android.features.messages.impl.messagecomposer.aMessageComposerState
import io.element.android.tests.testutils.assertNoNodeWithText
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.setSafeContent
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
class AttachmentsBottomSheetTest : RobolectricTest() {
    @Test
    @Config(qualifiers = "h1024dp")
    fun `a poll is offered outside threads`() = runAndroidComposeUiTest {
        setAttachmentsBottomSheet(isInThreadTimeline = false)
        onNodeWithText(RuntimeEnvironment.getApplication().getString(R.string.screen_room_attachment_source_poll)).assertExists()
    }

    @Test
    @Config(qualifiers = "h1024dp")
    fun `a poll isn't offered in a thread`() = runAndroidComposeUiTest {
        setAttachmentsBottomSheet(isInThreadTimeline = true)
        onNodeWithText(RuntimeEnvironment.getApplication().getString(R.string.screen_room_attachment_source_files)).assertExists()
        assertNoNodeWithText(R.string.screen_room_attachment_source_poll)
    }

    private fun AndroidComposeUiTest<ComponentActivity>.setAttachmentsBottomSheet(isInThreadTimeline: Boolean) {
        setSafeContent {
            AttachmentsBottomSheet(
                state = aMessageComposerState(isInThreadTimeline = isInThreadTimeline, showAttachmentSourcePicker = true),
                onSendLocationClick = {},
                onCreatePollClick = {},
                enableTextFormatting = false,
            )
        }
    }
}
