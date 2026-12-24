/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.libraries.textcomposer.telement

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.ui.messages.reply.InReplyToDetails
import io.element.android.libraries.textcomposer.TextComposer
import io.element.android.libraries.textcomposer.model.MessageComposerMode
import io.element.android.libraries.textcomposer.model.VoiceMessageState
import io.element.android.libraries.textcomposer.model.aTextEditorStateMarkdown
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.wysiwyg.display.TextDisplay
import org.junit.Test

class ReplyKeyboardTest : RobolectricTest() {
    @Test
    fun `a reply opens the keyboard once, not again when its picture gets shown or hidden`() = runAndroidComposeUiTest<ComponentActivity> {
        var focusRequests = 0
        var composerMode by mutableStateOf(aReply(AN_EVENT_ID, hideImage = true))
        setContent {
            TextComposer(
                state = aTextEditorStateMarkdown(initialText = "", initialFocus = false),
                voiceMessageState = VoiceMessageState.Idle,
                composerMode = composerMode,
                onRequestFocus = { focusRequests++ },
                onSendMessage = {},
                onResetComposerMode = {},
                onAddAttachment = {},
                onDismissTextFormatting = {},
                onVoiceRecorderEvent = {},
                onVoicePlayerEvent = {},
                onSendVoiceMessage = {},
                onDeleteVoiceMessage = {},
                onError = {},
                onTyping = {},
                onReceiveSuggestion = {},
                onSelectRichContent = null,
                resolveMentionDisplay = { _, _ -> TextDisplay.Plain },
                resolveAtRoomMentionDisplay = { TextDisplay.Plain },
            )
        }
        waitForIdle()
        assertThat(focusRequests).isEqualTo(1)

        composerMode = aReply(AN_EVENT_ID, hideImage = false)
        waitForIdle()
        assertThat(focusRequests).isEqualTo(1)

        composerMode = aReply(AN_EVENT_ID_2, hideImage = false)
        waitForIdle()
        assertThat(focusRequests).isEqualTo(2)
    }

    private fun aReply(eventId: EventId, hideImage: Boolean): MessageComposerMode {
        return MessageComposerMode.Reply(replyToDetails = InReplyToDetails.Loading(eventId), hideImage = hideImage)
    }
}
