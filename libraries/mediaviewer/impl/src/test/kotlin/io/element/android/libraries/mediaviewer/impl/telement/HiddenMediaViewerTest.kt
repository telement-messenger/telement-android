/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.telement

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.mediavisibility.api.MediaVisibility
import dev.hloth.telement.libraries.mediavisibility.test.FakeRoomMediaVisibility
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UniqueId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.AN_EVENT_ID_3
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_USER_ID_2
import io.element.android.libraries.matrix.test.media.FakeMatrixMediaLoader
import io.element.android.libraries.matrix.ui.media.contentvalidation.NoopContentValidationState
import io.element.android.libraries.matrix.ui.media.contentvalidation.NoopEventContentValidationCache
import io.element.android.libraries.mediaviewer.api.GalleryInfo
import io.element.android.libraries.mediaviewer.api.GalleryItemData
import io.element.android.libraries.mediaviewer.api.MediaViewerEntryPoint
import io.element.android.libraries.mediaviewer.api.MediaViewerEntryPoint.MediaViewerMode
import io.element.android.libraries.mediaviewer.impl.datasource.FakeMediaGalleryDataSource
import io.element.android.libraries.mediaviewer.impl.gallery.aGroupedMediaItems
import io.element.android.libraries.mediaviewer.impl.model.MediaItem
import io.element.android.libraries.mediaviewer.impl.model.aMediaItemAudio
import io.element.android.libraries.mediaviewer.impl.model.aMediaItemFile
import io.element.android.libraries.mediaviewer.impl.model.aMediaItemImage
import io.element.android.libraries.mediaviewer.impl.model.aMediaItemLoadingIndicator
import io.element.android.libraries.mediaviewer.impl.model.aMediaItemVoice
import io.element.android.libraries.mediaviewer.impl.viewer.GalleryMediaGalleryDataSource
import io.element.android.libraries.mediaviewer.impl.viewer.MediaViewerDataSource
import io.element.android.libraries.mediaviewer.impl.viewer.MediaViewerEvent
import io.element.android.libraries.mediaviewer.impl.viewer.MediaViewerPageData
import io.element.android.libraries.mediaviewer.impl.viewer.PagerKeysHandler
import io.element.android.libraries.mediaviewer.impl.viewer.createMediaViewerEntryPointParams
import io.element.android.libraries.mediaviewer.impl.viewer.createMediaViewerPresenter
import io.element.android.libraries.mediaviewer.test.FakeLocalMediaFactory
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.WarmUpRule
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.test
import io.element.android.tests.testutils.testCoroutineDispatchers
import io.mockk.mockk
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

private val EVENT_SHOWN_BY_CHOICE = EventId("\$shownByChoice")

@OptIn(ExperimentalCoroutinesApi::class)
class HiddenMediaViewerTest {
    @get:Rule
    val warmUpRule = WarmUpRule()

    private val localMediaFactory = FakeLocalMediaFactory(mockk("localMediaUri"))
    private val roomMediaVisibility = FakeRoomMediaVisibility(
        MediaVisibility(showsByDefault = false, messageChoices = persistentMapOf(EVENT_SHOWN_BY_CHOICE to true))
    )

    private val opened = anItem(AN_EVENT_ID, A_USER_ID_2)
    private val hidden = anItem(AN_EVENT_ID_2, A_USER_ID_2)
    private val hiddenToo = anItem(EventId("\$hiddenToo"), A_USER_ID_2)
    private val mine = anItem(AN_EVENT_ID_3, A_SESSION_ID)
    private val shownByChoice = anItem(EVENT_SHOWN_BY_CHOICE, A_USER_ID_2)
    private val avatar = anItem(eventId = null, senderId = null)
    private val olderOnes = aMediaItemLoadingIndicator(direction = Timeline.PaginationDirection.BACKWARDS)

    @Test
    fun `hidden pictures aren't pages, and come and go without changing the other pages`() = runTest {
        createDataSource(listOf(hidden, opened, mine, shownByChoice, avatar, olderOnes)).dataFlow.test {
            val pages = awaitItem()
            assertThat(pages.map { it.eventId() }).containsExactly(AN_EVENT_ID, AN_EVENT_ID_3, EVENT_SHOWN_BY_CHOICE, null, null).inOrder()
            assertThat(pages.last()).isInstanceOf(MediaViewerPageData.Loading::class.java)

            roomMediaVisibility.visibility.value = MediaVisibility(showsByDefault = true)
            val allPages = awaitItem()
            assertThat(allPages.first().eventId()).isEqualTo(AN_EVENT_ID_2)
            assertThat(allPages.drop(1)).isEqualTo(pages)

            roomMediaVisibility.visibility.value = MediaVisibility(showsByDefault = false)
            assertThat(awaitItem().map { it.eventId() }).containsExactly(AN_EVENT_ID, AN_EVENT_ID_3, null, null).inOrder()
        }
    }

    @Test
    fun `the picture on the screen stays when it gets hidden`() = runTest {
        roomMediaVisibility.visibility.value = MediaVisibility(showsByDefault = true)
        val dataSource = createDataSource(listOf(opened, hidden))
        dataSource.dataFlow.test {
            dataSource.keepOnScreen(awaitItem().last())

            roomMediaVisibility.visibility.value = MediaVisibility(showsByDefault = false)
            assertThat(awaitItem().map { it.eventId() }).containsExactly(AN_EVENT_ID_2)
        }
    }

    @Test
    fun `opening one item of a hidden gallery keeps its hidden neighbors out`() = runTest {
        // Drawn as a list of attachments, whose items open whether or not it is hidden. The viewer gets them in reverse.
        val names = listOf("report.pdf", "photo.jpg", "video.mp4")
        for ((opened, pages) in mapOf(0 to listOf("report.pdf"), 1 to listOf("photo.jpg", "report.pdf"), 2 to listOf("video.mp4", "report.pdf"))) {
            val inputs = aGallery(names, opened)
            val galleryDataSource = GalleryMediaGalleryDataSource.createFrom(
                eventId = inputs.eventId,
                galleryItems = inputs.galleryItems,
                galleryInfo = inputs.galleryInfo,
                contentValidationState = NoopContentValidationState(),
            )
            roomMediaVisibility.visibility.value = MediaVisibility(showsByDefault = false)
            val presenter = createMediaViewerPresenter(
                localMediaFactory = localMediaFactory,
                inputs = inputs,
                mediaGalleryDataSource = galleryDataSource,
                roomMediaVisibility = roomMediaVisibility,
            )
            presenter.test {
                val state = awaitItem()
                assertThat(state.listData.map { it.filename() }).containsExactlyElementsIn(pages).inOrder()
                assertThat(state.listData[state.currentIndex].filename()).isEqualTo(names[opened])

                roomMediaVisibility.setShown(AN_EVENT_ID, true)
                consumeItemsUntilPredicate { it.listData.size == names.size }
                cancelAndIgnoreRemainingEvents()
            }
        }
    }

    @Test
    fun `paging in the files leaves out the hidden pictures and videos among them, unless one was opened`() = runTest {
        val openedFile = aFile(AN_EVENT_ID, MimeTypes.Png)
        val files = listOf(
            openedFile,
            // Another one of the message that was opened
            aFile(AN_EVENT_ID, MimeTypes.Jpeg),
            aFile(AN_EVENT_ID_2, MimeTypes.Mp4),
            aFile(AN_EVENT_ID_3, MimeTypes.Jpeg, senderId = A_SESSION_ID),
            aFile(AN_EVENT_ID_2, MimeTypes.Pdf),
            aFile(EVENT_SHOWN_BY_CHOICE, MimeTypes.Png),
            // The viewer draws them by their type, whatever they were sent as
            anAudio(AN_EVENT_ID_2, MimeTypes.Gif),
            aMediaItemVoice().let { it.copy(eventId = AN_EVENT_ID_2, mediaInfo = it.mediaInfo.copy(mimeType = MimeTypes.Mp4, senderId = A_USER_ID_2)) },
            anAudio(AN_EVENT_ID_2, MimeTypes.Mp3),
        )
        createDataSource(
            items = files,
            mode = MediaViewerMode.TimelineFilesAndAudios(Timeline.Mode.Media),
            openedMediaSource = openedFile.mediaSource,
        ).dataFlow.test {
            assertThat(awaitItem().map { (it as MediaViewerPageData.MediaViewerData).mediaInfo.mimeType to it.eventId() }).containsExactly(
                MimeTypes.Png to AN_EVENT_ID,
                MimeTypes.Jpeg to AN_EVENT_ID_3,
                MimeTypes.Pdf to AN_EVENT_ID_2,
                MimeTypes.Png to EVENT_SHOWN_BY_CHOICE,
                MimeTypes.Mp3 to AN_EVENT_ID_2,
            ).inOrder()

            roomMediaVisibility.visibility.value = MediaVisibility(showsByDefault = true)
            assertThat(awaitItem()).hasSize(files.size)
        }
    }

    @Test
    fun `Media and files lists every file, as it shows only their names`() {
        assertThat(roomMediaVisibility.visibility.value.shows(aFile(AN_EVENT_ID_2, MimeTypes.Jpeg), A_SESSION_ID)).isTrue()
    }

    @Test
    fun `a hidden picture that was opened is no page any more once the viewer is on another one`() = runTest {
        createPresenter(createGalleryDataSource(listOf(opened, hidden, mine))).test {
            val state = awaitItem()
            assertThat(state.listData.map { it.eventId() }).containsExactly(AN_EVENT_ID, AN_EVENT_ID_3).inOrder()
            state.eventSink(MediaViewerEvent.OnNavigateTo(1))
            assertThat(consumeItemsUntilPredicate { it.currentIndex == 1 }.last().listData).hasSize(2)

            roomMediaVisibility.visibility.value = MediaVisibility(showsByDefault = true)
            consumeItemsUntilPredicate { it.listData.size == 3 }

            roomMediaVisibility.visibility.value = MediaVisibility(showsByDefault = false)
            val finalState = consumeItemsUntilPredicate { it.listData.size == 1 }.last()
            assertThat(finalState.listData.map { it.eventId() }).containsExactly(AN_EVENT_ID_3)
        }
    }

    @Test
    fun `coming back after Forward, the viewer is on the picture that it was on`() = runTest {
        // With the opened one still a page, and hidden
        for (showsByDefault in listOf(true, false)) {
            roomMediaVisibility.visibility.value = MediaVisibility(showsByDefault = showsByDefault)
            val presenter = createPresenter(createGalleryDataSource(listOf(opened, mine, avatar)))
            presenter.test {
                val state = awaitItem()
                assertThat(state.listData[state.currentIndex].eventId()).isEqualTo(AN_EVENT_ID)
                state.eventSink(MediaViewerEvent.OnNavigateTo(1))
                cancelAndIgnoreRemainingEvents()
            }
            presenter.test {
                val state = awaitItem()
                assertThat(state.listData).hasSize(if (showsByDefault) 3 else 2)
                assertThat(state.listData[state.currentIndex].eventId()).isEqualTo(AN_EVENT_ID_3)
                cancelAndIgnoreRemainingEvents()
            }
        }
    }

    @Test
    fun `a loading page beside a picture asks once when what comes is hidden, and on the screen each time`() = runTest {
        var isReady = false
        val loadMore = lambdaRecorder<Timeline.PaginationDirection, Unit> { }
        val dataSource = createDataSource(listOf(hidden, opened, mine, hiddenToo), isReady = { isReady }, loadMore = loadMore)
        val (openedPage, minePage) = dataSource.dataFlow.value
        dataSource.loadMore(Timeline.PaginationDirection.BACKWARDS, isOnScreen = false)
        loadMore.assertions().isNeverCalled()

        isReady = true
        repeat(2) {
            dataSource.loadMore(Timeline.PaginationDirection.BACKWARDS, isOnScreen = false)
            dataSource.keepOnScreen(openedPage)
        }
        loadMore.assertions().isCalledExactly(1)
        repeat(2) { dataSource.loadMore(Timeline.PaginationDirection.FORWARDS, isOnScreen = false) }
        loadMore.assertions().isCalledExactly(2)

        repeat(2) { dataSource.loadMore(Timeline.PaginationDirection.BACKWARDS, isOnScreen = true) }
        loadMore.assertions().isCalledExactly(4)

        dataSource.keepOnScreen(minePage)
        dataSource.loadMore(Timeline.PaginationDirection.BACKWARDS, isOnScreen = false)
        loadMore.assertions().isCalledExactly(5)
    }

    @Test
    fun `a loading page beside a picture asks until there is a next one when nothing is hidden`() = runTest {
        val loadMore = lambdaRecorder<Timeline.PaginationDirection, Unit> { }
        val dataSource = createDataSource(listOf(opened, mine), loadMore = loadMore)

        repeat(3) { dataSource.loadMore(Timeline.PaginationDirection.BACKWARDS, isOnScreen = false) }

        loadMore.assertions().isCalledExactly(3)
    }

    @Test
    fun `at the end the viewer says that there are no more, also when only hidden ones came`() = runTest {
        roomMediaVisibility.setShown(AN_EVENT_ID, true)
        val newer = aMediaItemLoadingIndicator(id = UniqueId("newer"), direction = Timeline.PaginationDirection.FORWARDS)
        assertSaysNoMore(listOf(opened, olderOnes), index = 1, listOf(opened, hidden), saysNoMore = true)
        assertSaysNoMore(listOf(newer, opened, olderOnes), index = 2, listOf(newer, opened), saysNoMore = true)
        assertSaysNoMore(listOf(newer, opened), index = 0, listOf(hidden, opened), saysNoMore = true)
        assertSaysNoMore(listOf(opened, mine), index = 1, listOf(opened), saysNoMore = false)
    }

    private suspend fun TestScope.assertSaysNoMore(before: List<MediaItem>, index: Int, after: List<MediaItem>, saysNoMore: Boolean) {
        val galleryDataSource = createGalleryDataSource(before)
        createPresenter(galleryDataSource).test {
            val state = awaitItem()
            advanceTimeBy(1.seconds)
            state.eventSink(MediaViewerEvent.OnNavigateTo(index))
            advanceTimeBy(1.seconds)
            galleryDataSource.emitGroupedMediaItems(AsyncData.Success(aGroupedMediaItems(imageAndVideoItems = after)))
            advanceTimeBy(1.seconds)
            val finalState = expectMostRecentItem()
            assertThat(finalState.listData).hasSize(after.count { it != hidden })
            assertThat(finalState.snackbarMessage != null).isEqualTo(saysNoMore)
        }
    }

    private fun createGalleryDataSource(images: List<MediaItem>) = FakeMediaGalleryDataSource(
        initialData = AsyncData.Success(aGroupedMediaItems(imageAndVideoItems = images)),
        startLambda = {},
    )

    private fun TestScope.createPresenter(galleryDataSource: FakeMediaGalleryDataSource) = createMediaViewerPresenter(
        localMediaFactory = localMediaFactory,
        inputs = createMediaViewerEntryPointParams(eventId = AN_EVENT_ID, mode = MediaViewerMode.TimelineImagesAndVideos(Timeline.Mode.Media))
            .copy(mediaSource = opened.mediaSource),
        mediaGalleryDataSource = galleryDataSource,
        roomMediaVisibility = roomMediaVisibility,
    )

    private fun aGallery(filenames: List<String>, openedIndex: Int) = MediaViewerEntryPoint.Params.EventGallery(
        eventId = AN_EVENT_ID,
        galleryInfo = GalleryInfo(
            caption = null,
            senderId = A_USER_ID_2,
            senderName = null,
            senderAvatar = null,
            dateSent = null,
            dateSentFull = null,
            initialIndex = openedIndex,
        ),
        galleryItems = filenames.reversed().map { filename ->
            GalleryItemData(
                filename = filename,
                mimeType = when (filename.substringAfter('.')) {
                    "jpg" -> MimeTypes.Jpeg
                    "mp4" -> MimeTypes.Mp4
                    else -> MimeTypes.Pdf
                },
                mediaSource = MediaSource("mxc://example.org/$filename"),
                thumbnailSource = null,
                type = GalleryItemData.Type.File,
                blurHash = null,
            )
        },
    )

    private fun MediaViewerPageData.filename() = (this as? MediaViewerPageData.MediaViewerData)?.mediaInfo?.filename

    private fun anItem(eventId: EventId?, senderId: UserId?) = aMediaItemImage(
        id = UniqueId("$eventId"),
        eventId = eventId,
        senderId = senderId,
        mediaSourceUrl = "$eventId",
    )

    private fun aFile(eventId: EventId, mimeType: String, senderId: UserId = A_USER_ID_2): MediaItem.File {
        val file = aMediaItemFile(id = UniqueId("$eventId $mimeType"), eventId = eventId)
        return file.copy(
            mediaInfo = file.mediaInfo.copy(mimeType = mimeType, senderId = senderId),
            mediaSource = MediaSource("$eventId $mimeType"),
        )
    }

    private fun anAudio(eventId: EventId, mimeType: String) = aMediaItemAudio(id = UniqueId("audio $mimeType"), eventId = eventId).let {
        it.copy(mediaInfo = it.mediaInfo.copy(mimeType = mimeType, senderId = A_USER_ID_2), mediaSource = MediaSource("audio $mimeType"))
    }

    private fun MediaViewerPageData.eventId() = (this as? MediaViewerPageData.MediaViewerData)?.eventId

    private fun TestScope.createDataSource(
        items: List<MediaItem>,
        mode: MediaViewerMode = MediaViewerMode.TimelineImagesAndVideos(Timeline.Mode.Media),
        openedMediaSource: MediaSource = opened.mediaSource,
        isReady: () -> Boolean = { true },
        loadMore: (Timeline.PaginationDirection) -> Unit = {},
    ) = MediaViewerDataSource(
        mode = mode,
        coroutineScope = backgroundScope,
        dispatcher = testCoroutineDispatchers().computation,
        galleryDataSource = FakeMediaGalleryDataSource(
            initialData = AsyncData.Success(aGroupedMediaItems(imageAndVideoItems = items, fileItems = items)),
            isReadyResult = isReady,
            loadMoreLambda = loadMore,
        ),
        mediaLoader = FakeMatrixMediaLoader(),
        localMediaFactory = localMediaFactory,
        systemClock = FakeSystemClock(),
        pagerKeysHandler = PagerKeysHandler(),
        contentScannerService = { _, _ -> },
        contentValidationCache = NoopEventContentValidationCache(),
        roomMediaVisibility = roomMediaVisibility,
        sessionId = A_SESSION_ID,
        openedEventId = AN_EVENT_ID,
        openedMediaSource = openedMediaSource,
    )
}
