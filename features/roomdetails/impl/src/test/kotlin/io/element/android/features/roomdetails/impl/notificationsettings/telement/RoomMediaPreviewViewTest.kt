/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.roomdetails.impl.notificationsettings.telement

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaChoice
import dev.hloth.telement.libraries.uistrings.TelementStrings
import io.element.android.libraries.matrix.api.media.MediaPreviewValue
import io.element.android.tests.testutils.EventsRecorder
import io.element.android.tests.testutils.clickOn
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.setSafeContent
import org.junit.Test

class RoomMediaPreviewViewTest : RobolectricTest() {
    private val events = EventsRecorder<RoomMediaPreviewEvent>()

    @Test
    fun `each choice sends its value`() = runAndroidComposeUiTest<ComponentActivity> {
        setSafeContent {
            RoomMediaPreviewView(aRoomMediaPreviewState(accountValue = MediaPreviewValue.Private, eventSink = events))
        }
        clickOn(TelementStrings.telement_media_preview_always_hide)
        clickOn(TelementStrings.telement_media_preview_always_show)
        clickOnSameAsAccount(TelementStrings.telement_media_preview_in_private_rooms)
        events.assertList(
            listOf(
                RoomMediaPreviewEvent.SetChoice(MediaPreviewValue.Off),
                RoomMediaPreviewEvent.SetChoice(MediaPreviewValue.On),
                RoomMediaPreviewEvent.SetChoice(null),
            )
        )
    }

    @Test
    fun `nothing can be chosen while the room's choice is unknown`() = runAndroidComposeUiTest<ComponentActivity> {
        setSafeContent {
            RoomMediaPreviewView(aRoomMediaPreviewState(choice = RoomMediaChoice.Unknown, eventSink = events))
        }
        clickOn(TelementStrings.telement_media_preview_always_hide)
        events.assertEmpty()
    }

    private fun AndroidComposeUiTest<ComponentActivity>.clickOnSameAsAccount(accountChoice: Int) {
        val activity = checkNotNull(activity)
        val title = activity.getString(TelementStrings.telement_media_preview_same_as_account, activity.getString(accountChoice))
        onNodeWithText(title).performClick()
    }
}
