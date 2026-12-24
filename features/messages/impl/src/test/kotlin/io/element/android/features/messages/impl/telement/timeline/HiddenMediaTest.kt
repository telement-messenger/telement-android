/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telement.timeline

import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.mediavisibility.api.MediaVisibility
import io.element.android.features.messages.impl.timeline.TimelineView
import io.element.android.features.messages.impl.timeline.aTimelineItemEvent
import io.element.android.features.messages.impl.timeline.aTimelineRoomInfo
import io.element.android.features.messages.impl.timeline.aTimelineState
import io.element.android.features.messages.impl.timeline.components.event.aGalleryItem
import io.element.android.features.messages.impl.timeline.components.event.aTimelineItemGalleryContent
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemEventContent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemAttachmentsContent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemImageContent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemStickerContent
import io.element.android.features.messages.impl.timeline.model.event.anAttachmentItem
import io.element.android.features.messages.impl.timeline.protection.TimelineProtectionEvent
import io.element.android.features.messages.impl.timeline.protection.aTimelineProtectionState
import io.element.android.libraries.designsystem.preview.USER_NAME_SENDER
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.timeline.item.event.ImageMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.ProfileDetails
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.A_USER_ID_2
import io.element.android.libraries.matrix.ui.messages.reply.InReplyToDetails
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.tests.testutils.EventsRecorder
import io.element.android.tests.testutils.clickOn
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.setSafeContent
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

private const val A_PICTURE = "mxc://example.org/picture"
private const val ANOTHER_PICTURE = "mxc://example.org/another"
private const val A_QUOTED_PICTURE = "mxc://example.org/quoted"

/** What a chat shows and loads while the room's or the account's choice hides media (TL-MED-009). */
@OptIn(ExperimentalTestApi::class)
class HiddenMediaTest : RobolectricTest() {
    private val requestedMedia = RequestedMedia()
    private val events = EventsRecorder<TimelineProtectionEvent>()

    @Test
    fun `someone else's picture shows only Show and isn't loaded`() = runAndroidComposeUiTest<ComponentActivity> {
        setTimeline(aTimelineItemEvent(eventId = AN_EVENT_ID, content = aPicture()))

        assertShowButtons(1)
        assertThat(requestedMedia.urls).isEmpty()
    }

    @Test
    fun `the user's own picture shows, sent or on its way`() = runAndroidComposeUiTest<ComponentActivity> {
        setTimeline(aTimelineItemEvent(eventId = AN_EVENT_ID, isMine = true, content = aPicture()))
        assertShowButtons(0)
        assertThat(requestedMedia.urls).contains(A_PICTURE)
    }

    @Test
    fun `the user's own picture shows before it has an event ID`() = runAndroidComposeUiTest<ComponentActivity> {
        setTimeline(aTimelineItemEvent(isMine = true, content = aPicture()).copy(eventId = null))
        assertShowButtons(0)
        assertThat(requestedMedia.urls).contains(A_PICTURE)
    }

    @Test
    fun `the user's own picture that was hidden stays closed, also with a tap beside Show`() = runAndroidComposeUiTest<ComponentActivity> {
        setTimeline(
            event = aTimelineItemEvent(eventId = AN_EVENT_ID, isMine = true, content = aPicture()),
            mediaVisibility = MediaVisibility(showsByDefault = true, messageChoices = persistentMapOf(AN_EVENT_ID to false)),
            onContentClick = { error("Opened") },
        )
        assertShowButtons(1)
        assertThat(requestedMedia.urls).isEmpty()

        onNodeWithText(checkNotNull(activity).getString(CommonStrings.action_show)).performTouchInput { click(topCenter - Offset(0f, 40f)) }
        events.assertEmpty()
    }

    @Test
    fun `a quote loads the user's own picture and no one else's`() = runAndroidComposeUiTest<ComponentActivity> {
        setTimeline(aTimelineItemEvent(eventId = AN_EVENT_ID, inReplyTo = aQuotedPicture(senderId = A_USER_ID)))
        assertThat(requestedMedia.urls).containsExactly(A_QUOTED_PICTURE)
    }

    @Test
    fun `a quote doesn't load someone else's picture`() = runAndroidComposeUiTest<ComponentActivity> {
        setTimeline(aTimelineItemEvent(eventId = AN_EVENT_ID, isMine = true, inReplyTo = aQuotedPicture(senderId = A_USER_ID_2)))
        assertThat(requestedMedia.urls).isEmpty()
    }

    @Test
    fun `a gallery is behind one Show, which reveals all of it`() = runAndroidComposeUiTest<ComponentActivity> {
        setTimeline(aTimelineItemEvent(eventId = AN_EVENT_ID, content = aGallery()))
        assertShowButtons(1)
        assertThat(requestedMedia.urls).isEmpty()

        clickOn(CommonStrings.action_show)
        events.assertSingle(TimelineProtectionEvent.ShowContent(AN_EVENT_ID))
    }

    @Test
    fun `the user's own gallery shows`() = runAndroidComposeUiTest<ComponentActivity> {
        setTimeline(aTimelineItemEvent(eventId = AN_EVENT_ID, isMine = true, content = aGallery()))
        assertShowButtons(0)
        assertThat(requestedMedia.urls).containsAtLeast(A_PICTURE, ANOTHER_PICTURE)
    }

    @Test
    fun `a list of attachments keeps its names and has one Show for its thumbnails`() = runAndroidComposeUiTest<ComponentActivity> {
        val content = aTimelineItemAttachmentsContent(
            attachments = listOf(
                anAttachmentItem(filename = "a.jpg", mimeType = "image/jpeg", thumbnailSource = MediaSource(A_PICTURE)),
                anAttachmentItem(filename = "b.jpg", mimeType = "image/jpeg", thumbnailSource = MediaSource(ANOTHER_PICTURE)),
                anAttachmentItem(filename = "c.pdf"),
            ),
        )
        setTimeline(aTimelineItemEvent(eventId = AN_EVENT_ID, content = content))
        assertShowButtons(1)
        onNodeWithText("a.jpg").assertExists()
        onNodeWithText("c.pdf").assertExists()
        assertThat(requestedMedia.urls).isEmpty()

        clickOn(CommonStrings.action_show)
        events.assertSingle(TimelineProtectionEvent.ShowContent(AN_EVENT_ID))
    }

    @Test
    fun `a list of attachments without thumbnails has nothing to show`() = runAndroidComposeUiTest<ComponentActivity> {
        setTimeline(aTimelineItemEvent(eventId = AN_EVENT_ID, content = aTimelineItemAttachmentsContent()))
        assertShowButtons(0)
    }

    @Test
    fun `a screen reader's tap on a message shows its hidden picture and opens nothing`() = runAndroidComposeUiTest<ComponentActivity> {
        turnScreenReaderOn()
        setTimeline(aTimelineItemEvent(eventId = AN_EVENT_ID, content = aPicture()), onContentClick = { error("Opened") })

        tapOnMessage()

        events.assertSingle(TimelineProtectionEvent.ShowContent(AN_EVENT_ID))
    }

    @Test
    fun `a screen reader's tap on a message opens a picture that shows`() = runAndroidComposeUiTest<ComponentActivity> {
        turnScreenReaderOn()
        val opened = mutableListOf<TimelineItem.Event>()
        setTimeline(aTimelineItemEvent(eventId = AN_EVENT_ID, isMine = true, content = aPicture()), onContentClick = { opened += it })

        tapOnMessage()

        assertThat(opened).hasSize(1)
        events.assertEmpty()
    }

    @Test
    fun `a screen reader's tap on files without thumbnails shows nothing, as nothing is hidden`() = runAndroidComposeUiTest<ComponentActivity> {
        turnScreenReaderOn()
        val opened = mutableListOf<TimelineItem.Event>()
        setTimeline(aTimelineItemEvent(eventId = AN_EVENT_ID, content = aTimelineItemAttachmentsContent()), onContentClick = { opened += it })

        tapOnMessage()

        assertThat(opened).hasSize(1)
        events.assertEmpty()
    }

    @Test
    fun `a screen reader doesn't hear what a hidden sticker shows`() = runAndroidComposeUiTest<ComponentActivity> {
        val content = aTimelineItemStickerContent(mediaSource = MediaSource(A_PICTURE))
        setTimeline(aTimelineItemEvent(eventId = AN_EVENT_ID, content = content))

        onAllNodes(hasContentDescription(content.bestDescription), useUnmergedTree = true).assertCountEquals(0)
        assertShowButtons(1)
        assertThat(requestedMedia.urls).isEmpty()
    }

    private fun turnScreenReaderOn() {
        val accessibilityManager = RuntimeEnvironment.getApplication().getSystemService(AccessibilityManager::class.java)
        shadowOf(accessibilityManager).setTouchExplorationEnabled(true)
    }

    private fun AndroidComposeUiTest<ComponentActivity>.tapOnMessage() {
        onNode(hasContentDescription(USER_NAME_SENDER) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun aGallery(): TimelineItemEventContent = aTimelineItemGalleryContent(
        items = listOf(A_PICTURE, ANOTHER_PICTURE).map { aGalleryItem(mediaSource = MediaSource(it)) },
    )

    private fun aPicture(): TimelineItemEventContent = aTimelineItemImageContent().copy(mediaSource = MediaSource(A_PICTURE))

    private fun aQuotedPicture(senderId: UserId) = InReplyToDetails.Ready(
        eventId = AN_EVENT_ID_2,
        senderId = senderId,
        senderProfile = ProfileDetails.Unavailable,
        eventContent = MessageContent(
            body = "picture.jpg",
            inReplyTo = null,
            isEdited = false,
            threadInfo = null,
            type = ImageMessageType(filename = "picture.jpg", caption = null, formattedCaption = null, source = MediaSource(A_QUOTED_PICTURE), info = null),
        ),
        textContent = "picture.jpg",
    )

    private fun AndroidComposeUiTest<ComponentActivity>.assertShowButtons(count: Int) {
        onAllNodesWithText(checkNotNull(activity).getString(CommonStrings.action_show)).assertCountEquals(count)
    }

    private fun AndroidComposeUiTest<ComponentActivity>.setTimeline(
        event: TimelineItem.Event,
        mediaVisibility: MediaVisibility = MediaVisibility(showsByDefault = false),
        onContentClick: (TimelineItem.Event) -> Unit = {},
    ) {
        setSafeContent(clearAndroidUiDispatcher = true) {
            TimelineView(
                state = aTimelineState(
                    timelineItems = persistentListOf(event),
                    timelineRoomInfo = aTimelineRoomInfo(currentUserId = A_USER_ID),
                ),
                timelineProtectionState = aTimelineProtectionState(
                    mediaVisibility = mediaVisibility,
                    eventSink = events,
                ),
                onUserDataClick = {},
                onLinkClick = {},
                onContentClick = onContentClick,
                onMessageLongClick = {},
                onSwipeToReply = {},
                onReactionClick = { _, _ -> },
                onReactionLongClick = { _, _ -> },
                onMoreReactionsClick = {},
                onReadReceiptClick = {},
                onGalleryItemClick = { _, _ -> },
                onJoinCallClick = {},
            )
        }
        waitForIdle()
    }
}
