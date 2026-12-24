/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.search.telement

import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaChoice
import dev.hloth.telement.libraries.mediavisibility.test.FakeMessageMediaChoiceStore
import dev.hloth.telement.libraries.mediavisibility.test.FakeRoomMediaChoiceStore
import io.element.android.features.home.impl.search.GlobalSearchEvent
import io.element.android.features.home.impl.search.GlobalSearchResults
import io.element.android.features.home.impl.search.GlobalSearchState
import io.element.android.features.home.impl.search.GlobalSearchTarget
import io.element.android.features.home.impl.search.MessageSearchListItem
import io.element.android.features.home.impl.search.aMessageSearchResult
import io.element.android.features.home.impl.search.createGlobalSearchPresenter
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.media.ImageInfo
import io.element.android.libraries.matrix.api.media.MediaPreviewValue
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.search.MessageSearchResult
import io.element.android.libraries.matrix.api.timeline.item.event.ImageMessageType
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.AN_EVENT_ID_3
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_USER_ID_2
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.FakeSdkPendingTask
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.search.FakeMessageSearch
import io.element.android.libraries.matrix.test.search.FakeMessageSearchService
import io.element.android.libraries.matrix.test.search.FakeSearchBackfillService
import io.element.android.libraries.matrix.test.timeline.aMessageContent
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.test
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** Which pictures show in the message search's results (TL-MED-009). */
@OptIn(ExperimentalCoroutinesApi::class)
class HiddenMediaSearchTest {
    private val roomMediaChoiceStore = FakeRoomMediaChoiceStore(defaultChoice = RoomMediaChoice.Unknown)
    private val messageMediaChoiceStore = FakeMessageMediaChoiceStore(persistentMapOf(AN_EVENT_ID_3 to true))
    private val messageSearch = FakeMessageSearch()

    @Test
    fun `a room that was never opened shows only the user's own pictures and the ones shown by choice`() = runTest {
        val matrixClient = FakeMatrixClient(
            searchBackfillService = FakeSearchBackfillService(startSearchBackfillLambda = { Result.success(FakeSdkPendingTask()) }),
        ).apply {
            getRoomInfoLambda = { Result.success(aRoomInfo()) }
        }
        val presenter = createGlobalSearchPresenter(
            messageSearchService = FakeMessageSearchService(messageSearch),
            matrixClient = matrixClient,
            roomMediaChoiceStore = roomMediaChoiceStore,
            messageMediaChoiceStore = messageMediaChoiceStore,
        )
        presenter.test {
            val initialState = awaitItem()
            initialState.eventSink(GlobalSearchEvent.UpdateTarget(GlobalSearchTarget.MESSAGES))
            initialState.queryState.edit { append("A query") }
            advanceUntilIdle()
            messageSearch.emitResults(
                persistentListOf(aPicture(AN_EVENT_ID, A_USER_ID_2), aPicture(AN_EVENT_ID_2, A_SESSION_ID), aPicture(AN_EVENT_ID_3, A_USER_ID_2))
            )
            consumeItemsUntilPredicate { it.eventsWithPictures() == listOf(AN_EVENT_ID_2, AN_EVENT_ID_3) }
            assertThat(roomMediaChoiceStore.refreshedRooms).isEmpty()

            // Hidden in the chat meanwhile
            messageMediaChoiceStore.set(AN_EVENT_ID_3, false)
            consumeItemsUntilPredicate { it.eventsWithPictures() == listOf(AN_EVENT_ID_2) }

            // The room's choice is known by now
            roomMediaChoiceStore.givenChoice(A_ROOM_ID, RoomMediaChoice.Own(MediaPreviewValue.On))
            messageSearch.emitResults(persistentListOf(aPicture(AN_EVENT_ID, A_USER_ID_2)))
            consumeItemsUntilPredicate { it.eventsWithPictures() == listOf(AN_EVENT_ID) }
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun aPicture(eventId: EventId, senderId: UserId): MessageSearchResult = aMessageSearchResult(
        roomId = A_ROOM_ID,
        eventId = eventId,
        senderId = senderId,
        content = aMessageContent(
            messageType = ImageMessageType(
                filename = "picture.jpg",
                caption = null,
                formattedCaption = null,
                source = MediaSource("mxc://example.org/picture"),
                info = ImageInfo(
                    height = null,
                    width = null,
                    mimetype = null,
                    size = null,
                    thumbnailInfo = null,
                    thumbnailSource = null,
                    blurhash = "LKO2?U%2Tw=w]~RBVZRi};RPxuwH",
                ),
            ),
        ),
    )

    /** The events whose thumbnail and blurhash show. Null until there are results, or when one shows only one of the two. */
    private fun GlobalSearchState.eventsWithPictures(): List<EventId>? {
        if (results !is AsyncData.Success) return null
        val media = (results.dataOrNull() as? GlobalSearchResults.MessageSearchResults)?.results.orEmpty().filterIsInstance<MessageSearchListItem.Media>()
        val withThumbnail = media.filter { it.mediaContent.thumbnailSource != null }
        val withBlurhash = media.filter { it.mediaContent.blurhash != null }
        return withThumbnail.takeIf { it == withBlurhash }?.map { it.messageSearchResult.eventId }
    }
}
