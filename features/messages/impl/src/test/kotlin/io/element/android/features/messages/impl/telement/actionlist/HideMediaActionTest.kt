/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telement.actionlist

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import dev.hloth.telement.libraries.mediavisibility.api.MediaVisibility
import io.element.android.features.messages.impl.aUserEventPermissions
import io.element.android.features.messages.impl.actionlist.ActionListEvent
import io.element.android.features.messages.impl.actionlist.ActionListState
import io.element.android.features.messages.impl.actionlist.createActionListPresenter
import io.element.android.features.messages.impl.actionlist.model.TimelineItemAction
import io.element.android.features.messages.impl.fixtures.aMessageEvent
import io.element.android.features.messages.impl.timeline.components.event.aTimelineItemGalleryContent
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemEventContent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemAttachmentsContent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemFileContent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemImageContent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemStickerContent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemTextContent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemVideoContent
import io.element.android.features.messages.impl.timeline.model.event.anAttachmentItem
import io.element.android.features.messages.impl.timeline.protection.aTimelineProtectionState
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_TRANSACTION_ID
import io.element.android.tests.testutils.WarmUpRule
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.test
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class HideMediaActionTest {
    @get:Rule
    val warmUpRule = WarmUpRule()

    private val pictures = listOf<TimelineItemEventContent>(
        aTimelineItemImageContent(),
        aTimelineItemVideoContent(),
        aTimelineItemGalleryContent(),
        aTimelineItemAttachmentsContent(attachments = listOf(anAttachmentItem(), anAttachmentItem(hasThumbnail = true))),
    )

    @Test
    fun `shown pictures and videos can be hidden, just before View source`() = runTest {
        for (content in pictures) {
            for (isMine in listOf(true, false)) {
                val actions = actionsFor(aMessageEvent(isMine = isMine, content = content), MediaVisibility(showsByDefault = true))
                assertWithMessage("$content").that(actions).containsAtLeast(TimelineItemAction.HideMedia, TimelineItemAction.ViewSource).inOrder()
                assertThat(actions.indexOf(TimelineItemAction.ViewSource) - actions.indexOf(TimelineItemAction.HideMedia)).isEqualTo(1)
            }
        }
    }

    @Test
    fun `hidden ones offer only Show, which is in the message`() = runTest {
        val hidesByRoom = MediaVisibility(showsByDefault = false)
        val hidesByChoice = MediaVisibility(showsByDefault = true, messageChoices = persistentMapOf(AN_EVENT_ID to false))
        for (content in pictures) {
            assertThat(actionsFor(aMessageEvent(isMine = false, content = content), hidesByRoom)).doesNotContain(TimelineItemAction.HideMedia)
            assertThat(actionsFor(aMessageEvent(isMine = true, content = content), hidesByChoice)).doesNotContain(TimelineItemAction.HideMedia)
        }
    }

    @Test
    fun `stickers, files, text and unsent pictures can't be hidden`() = runTest {
        val events = listOf(
            aMessageEvent(content = aTimelineItemStickerContent()),
            aMessageEvent(content = aTimelineItemFileContent()),
            aMessageEvent(content = aTimelineItemAttachmentsContent()),
            aMessageEvent(content = aTimelineItemTextContent()),
            aMessageEvent(eventId = null, transactionId = A_TRANSACTION_ID, content = aTimelineItemImageContent()),
        )
        for (event in events) {
            assertWithMessage("$event").that(actionsFor(event, MediaVisibility(showsByDefault = true))).doesNotContain(TimelineItemAction.HideMedia)
        }
    }

    private suspend fun actionsFor(event: TimelineItem.Event, mediaVisibility: MediaVisibility): List<TimelineItemAction> {
        var actions = emptyList<TimelineItemAction>()
        createActionListPresenter(
            isDeveloperModeEnabled = true,
            timelineProtectionPresenter = Presenter { aTimelineProtectionState(mediaVisibility) },
        ).test {
            awaitItem().eventSink(ActionListEvent.ComputeForMessage(event, aUserEventPermissions()))
            val target = consumeItemsUntilPredicate { it.target is ActionListState.Target.Success }.last().target
            actions = (target as ActionListState.Target.Success).actions
        }
        return actions
    }
}
