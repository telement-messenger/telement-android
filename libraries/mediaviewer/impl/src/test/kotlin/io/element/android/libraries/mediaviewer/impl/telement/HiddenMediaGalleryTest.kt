/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.libraries.mediaviewer.impl.telement

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.mediavisibility.api.MediaVisibility
import dev.hloth.telement.libraries.mediavisibility.test.FakeRoomMediaVisibility
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.matrix.api.core.UniqueId
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_USER_ID_2
import io.element.android.libraries.matrix.test.media.FakeMatrixMediaLoader
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.ui.media.contentvalidation.DefaultContentValidationState
import io.element.android.libraries.mediaviewer.impl.datasource.FakeMediaGalleryDataSource
import io.element.android.libraries.mediaviewer.impl.details.MediaBottomSheetState
import io.element.android.libraries.mediaviewer.impl.gallery.FakeMediaGalleryNavigator
import io.element.android.libraries.mediaviewer.impl.gallery.MediaGalleryEvent
import io.element.android.libraries.mediaviewer.impl.gallery.MediaGalleryMode
import io.element.android.libraries.mediaviewer.impl.gallery.MediaGalleryPresenter
import io.element.android.libraries.mediaviewer.impl.gallery.MediaGalleryState
import io.element.android.libraries.mediaviewer.impl.gallery.MediaGalleryView
import io.element.android.libraries.mediaviewer.impl.gallery.aGroupedMediaItems
import io.element.android.libraries.mediaviewer.impl.local.LocalMediaActions
import io.element.android.libraries.mediaviewer.impl.model.GroupedMediaItems
import io.element.android.libraries.mediaviewer.impl.model.aMediaItemFile
import io.element.android.libraries.mediaviewer.impl.model.aMediaItemImage
import io.element.android.libraries.mediaviewer.test.FakeLocalMediaActions
import io.element.android.libraries.mediaviewer.test.FakeLocalMediaFactory
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.tests.testutils.EnsureNeverCalled
import io.element.android.tests.testutils.EnsureNeverCalledWithParam
import io.element.android.tests.testutils.EventsRecorder
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.setSafeContent
import io.element.android.tests.testutils.test
import io.mockk.mockk
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HiddenMediaGalleryTest : RobolectricTest() {
    private val roomMediaVisibility = FakeRoomMediaVisibility(MediaVisibility(showsByDefault = false))
    private val scanned = mutableListOf<MediaSource>()

    private val hidden = aMediaItemImage(
        id = UniqueId("hidden"),
        eventId = AN_EVENT_ID,
        senderId = A_USER_ID_2,
        mediaSourceUrl = "hidden",
        validationState = DefaultContentValidationState(),
    )
    private val mine = aMediaItemImage(
        id = UniqueId("mine"),
        eventId = AN_EVENT_ID_2,
        senderId = A_SESSION_ID,
        mediaSourceUrl = "mine",
        validationState = DefaultContentValidationState(),
    )

    @Test
    fun `a hidden picture isn't scanned until it is shown, and its sheet has no thumbnail`() = runTest {
        createPresenter().test {
            val state = consumeItemsUntilPredicate { it.groupedMediaItems.isSuccess() }.last()
            assertThat(state.hiddenItems).containsExactly(hidden.id)
            advanceUntilIdle()
            assertThat(scanned).containsExactly(mine.mediaSource)

            state.eventSink(MediaGalleryEvent.OpenInfo(hidden))
            val sheet = consumeItemsUntilPredicate { it.mediaBottomSheetState is MediaBottomSheetState.Details }.last().mediaBottomSheetState
            assertThat((sheet as MediaBottomSheetState.Details).thumbnailSource).isNull()

            state.eventSink(MediaGalleryEvent.ShowItem(hidden))
            assertThat(consumeItemsUntilPredicate { it.hiddenItems.isEmpty() }.last().hiddenItems).isEmpty()
            advanceUntilIdle()
            assertThat(scanned).contains(hidden.mediaSource)
        }
    }

    @Test
    fun `a file's sheet acts on that file, not on a hidden picture of the same message`() = runTest {
        val file = aMediaItemFile(id = UniqueId("file"), eventId = AN_EVENT_ID)
        val opened = mutableListOf<String>()
        val presenter = createPresenter(
            items = aGroupedMediaItems(imageAndVideoItems = listOf(hidden), fileItems = listOf(file)),
            localMediaActions = FakeLocalMediaActions(
                openResult = {
                    opened += it.info.filename
                    Result.success(Unit)
                },
            ),
        )
        presenter.test {
            val state = consumeItemsUntilPredicate { it.groupedMediaItems.isSuccess() }.last()
            state.eventSink(MediaGalleryEvent.OpenInfo(file))
            consumeItemsUntilPredicate { it.mediaBottomSheetState is MediaBottomSheetState.Details }.last()
                .eventSink(MediaGalleryEvent.OpenWith(AN_EVENT_ID))
            advanceUntilIdle()
            assertThat(opened).containsExactly(file.mediaInfo.filename)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a tap on a hidden picture shows it and doesn't open it`() = runAndroidComposeUiTest {
        val events = EventsRecorder<MediaGalleryEvent>()
        setSafeContent {
            MediaGalleryView(
                state = MediaGalleryState(
                    roomName = "",
                    mode = MediaGalleryMode.Images,
                    groupedMediaItems = AsyncData.Success(aGroupedMediaItems(imageAndVideoItems = listOf(hidden))),
                    hiddenItems = persistentSetOf(hidden.id),
                    mediaBottomSheetState = MediaBottomSheetState.Hidden,
                    snackbarMessage = null,
                    eventSink = events,
                ),
                onBackClick = EnsureNeverCalled(),
                onItemClick = EnsureNeverCalledWithParam(),
            )
        }
        onNodeWithContentDescription(checkNotNull(activity).getString(CommonStrings.common_image)).performClick()
        events.assertSingle(MediaGalleryEvent.ShowItem(hidden))
    }

    private fun createPresenter(
        items: GroupedMediaItems = aGroupedMediaItems(imageAndVideoItems = listOf(hidden, mine)),
        localMediaActions: LocalMediaActions = FakeLocalMediaActions(),
    ) = MediaGalleryPresenter(
        navigator = FakeMediaGalleryNavigator(),
        room = FakeBaseRoom(sessionId = A_SESSION_ID),
        mediaGalleryDataSource = FakeMediaGalleryDataSource(
            initialData = AsyncData.Success(items),
            startLambda = {},
        ),
        localMediaFactory = FakeLocalMediaFactory(mockk("localMediaUri")),
        mediaLoader = FakeMatrixMediaLoader(),
        localMediaActions = localMediaActions,
        snackbarDispatcher = SnackbarDispatcher(),
        contentScannerService = { sources, _ -> scanned += sources },
        roomMediaVisibility = roomMediaVisibility,
    )
}
