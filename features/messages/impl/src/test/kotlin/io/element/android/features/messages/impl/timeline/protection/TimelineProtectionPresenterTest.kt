/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.protection

import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.mediavisibility.api.MediaVisibility
import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaVisibility
import dev.hloth.telement.libraries.mediavisibility.test.FakeRoomMediaVisibility
import io.element.android.features.contentscanner.api.ContentScannerService
import io.element.android.features.messages.impl.timeline.model.anAggregatedReaction
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.ui.media.contentvalidation.ContentValidationState
import io.element.android.libraries.matrix.ui.media.contentvalidation.ContentValidationValue
import io.element.android.libraries.matrix.ui.media.contentvalidation.DefaultContentValidationState
import io.element.android.tests.testutils.WarmUpRule
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class TimelineProtectionPresenterTest {
    @get:Rule
    val warmUpRule = WarmUpRule()

    @Test
    fun `present - initial state`() = runTest {
        val presenter = createPresenter()
        presenter.test {
            val initialState = awaitItem()
            assertThat(initialState.mediaVisibility).isEqualTo(MediaVisibility(showsByDefault = true))
        }
    }

    // Telement: RoomMediaVisibility combines the choices of the room and the account (TL-MED-009)
    @Test
    fun `present - media are hidden`() = runTest {
        val presenter = createPresenter(roomMediaVisibility = FakeRoomMediaVisibility(MediaVisibility(showsByDefault = false)))
        presenter.test {
            val initialState = awaitItem()
            assertThat(initialState.mediaVisibility).isEqualTo(MediaVisibility(showsByDefault = false))
            // ShowContent with null should have no effect.
            initialState.eventSink(TimelineProtectionEvent.ShowContent(eventId = null))
            initialState.eventSink(TimelineProtectionEvent.ShowContent(eventId = AN_EVENT_ID))
            val finalState = awaitItem()
            assertThat(finalState.hideMediaContent(AN_EVENT_ID, isMine = false)).isFalse()
            assertThat(finalState.hideMediaContent(AN_EVENT_ID_2, isMine = false)).isTrue()
        }
    }

    @Test
    fun `present - the last of Hide and Show counts for a message`() = runTest {
        val presenter = createPresenter()
        presenter.test {
            val state = awaitItem()
            assertThat(state.hideMediaContent(AN_EVENT_ID, isMine = true)).isFalse()

            state.eventSink(TimelineProtectionEvent.HideContent(AN_EVENT_ID))
            assertThat(awaitItem().hideMediaContent(AN_EVENT_ID, isMine = true)).isTrue()

            state.eventSink(TimelineProtectionEvent.ShowContent(AN_EVENT_ID))
            assertThat(awaitItem().hideMediaContent(AN_EVENT_ID, isMine = true)).isFalse()
        }
    }

    @Test
    fun `present - a picture reaction that was shown stays so while the room is open`() = runTest {
        val picture = anAggregatedReaction(key = "mxc://example.org/picture")
        val another = anAggregatedReaction(key = "mxc://example.org/another")
        val presenter = createPresenter(roomMediaVisibility = FakeRoomMediaVisibility(MediaVisibility(showsByDefault = false)))
        presenter.test {
            val state = awaitItem()
            assertThat(state.hidesPictureOf(picture)).isTrue()

            state.eventSink(TimelineProtectionEvent.ShowReactionPicture(picture.key))

            val shownState = awaitItem()
            assertThat(shownState.hidesPictureOf(picture)).isFalse()
            assertThat(shownState.hidesPictureOf(another)).isTrue()
        }
        // In a thread or among the pinned messages
        presenter.test {
            assertThat(awaitItem().hidesPictureOf(picture)).isFalse()
        }
    }

    @Test
    fun `present - media follow the choices of the room and the account while the chat is open`() = runTest {
        val roomMediaVisibility = FakeRoomMediaVisibility(MediaVisibility(showsByDefault = false))
        val presenter = createPresenter(roomMediaVisibility = roomMediaVisibility)
        presenter.test {
            assertThat(awaitItem().mediaVisibility).isEqualTo(MediaVisibility(showsByDefault = false))

            roomMediaVisibility.visibility.value = MediaVisibility(showsByDefault = true)
            assertThat(awaitItem().mediaVisibility).isEqualTo(MediaVisibility(showsByDefault = true))

            roomMediaVisibility.visibility.value = MediaVisibility(showsByDefault = false)
            assertThat(awaitItem().mediaVisibility).isEqualTo(MediaVisibility(showsByDefault = false))
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `present - validate media scans the media source`() = runTest {
        val url = "https://example.com/media"

        val contentScannerService = lambdaRecorder { _: List<MediaSource>, state: ContentValidationState ->
            state.update(url, ContentValidationValue.Valid)
        }
        val presenter = createPresenter(contentScannerService = contentScannerService)
        presenter.test {
            val validationState = DefaultContentValidationState(initial = mapOf(url to ContentValidationValue.Unknown))
            assertThat(validationState.getCurrentOverallState().isValid()).isFalse()

            val initialState = awaitItem()
            initialState.eventSink(
                TimelineProtectionEvent.ValidateContent(
                    mediaSources = listOf(MediaSource(url)),
                    validationState = validationState
                )
            )

            runCurrent()

            contentScannerService.assertions().isCalledOnce()
            assertThat(validationState.getCurrentOverallState().isValid()).isTrue()
        }
    }

    private fun createPresenter(
        roomMediaVisibility: RoomMediaVisibility = FakeRoomMediaVisibility(),
        contentScannerService: ContentScannerService = ContentScannerService { _: List<MediaSource>, _: ContentValidationState -> },
    ) = TimelineProtectionPresenter(
        roomMediaVisibility = roomMediaVisibility,
        contentScannerService = contentScannerService,
    )
}
