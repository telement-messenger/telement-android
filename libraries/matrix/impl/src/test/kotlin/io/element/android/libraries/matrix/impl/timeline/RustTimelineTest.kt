/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */
@file:OptIn(ExperimentalCoroutinesApi::class)

package io.element.android.libraries.matrix.impl.timeline

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.media.AudioInfo
import io.element.android.libraries.matrix.api.media.FileInfo
import io.element.android.libraries.matrix.api.media.ImageInfo
import io.element.android.libraries.matrix.api.media.VideoInfo
import io.element.android.libraries.matrix.api.room.IntentionalMention
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.location.AssetType
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.api.timeline.item.virtual.VirtualTimelineItem
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiRoomListService
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiTimeline
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiTimelineItem
import io.element.android.libraries.matrix.impl.room.RoomContentForwarder
import io.element.android.libraries.matrix.impl.telement.fixtures.FakeFfiSendAttachmentJoinHandle
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_CAPTION
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.services.toolbox.api.systemclock.SystemClock
import io.element.android.services.toolbox.test.systemclock.A_FAKE_TIMESTAMP
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.matrix.rustcomponents.sdk.LocationContent
import org.matrix.rustcomponents.sdk.Mentions
import org.matrix.rustcomponents.sdk.TimelineDiff
import org.matrix.rustcomponents.sdk.UploadParameters
import java.io.File
import org.matrix.rustcomponents.sdk.AssetType as RustAssetType
import org.matrix.rustcomponents.sdk.Timeline as InnerTimeline

class RustTimelineTest {
    @Test
    fun `ensure that the timeline emits new loading item when pagination does not bring new events`() = runTest {
        val inner = FakeFfiTimeline()
        val paginationResult = CompletableDeferred<Boolean>()
        inner.paginateBackwardsResult = { paginationResult.await() }
        val systemClock = FakeSystemClock()
        val sut = createRustTimeline(
            inner = inner,
            systemClock = systemClock,
        )
        sut.timelineItems.test {
            // Give time for the listener to be set
            runCurrent()
            inner.emitDiff(
                listOf(
                    TimelineDiff.Reset(emptyList())
                )
            )
            with(awaitItem()) {
                assertThat(size).isEqualTo(2)
                // The loading
                assertThat((get(0) as MatrixTimelineItem.Virtual).virtual).isEqualTo(
                    VirtualTimelineItem.LoadingIndicator(
                        direction = Timeline.PaginationDirection.BACKWARDS,
                        timestamp = A_FAKE_TIMESTAMP,
                    )
                )
                // Typing notification
                assertThat((get(1) as MatrixTimelineItem.Virtual).virtual).isEqualTo(VirtualTimelineItem.TypingNotification)
            }
            systemClock.epochMillisResult = A_FAKE_TIMESTAMP + 1
            // Start pagination
            backgroundScope.launch { sut.paginate(Timeline.PaginationDirection.BACKWARDS) }
            runCurrent()
            // No new events received, finish the pagination with more events to load
            paginationResult.complete(false)
            // expect an item to be emitted, with an updated timestamp
            with(awaitItem()) {
                assertThat(size).isEqualTo(2)
                // The loading
                assertThat((get(0) as MatrixTimelineItem.Virtual).virtual).isEqualTo(
                    VirtualTimelineItem.LoadingIndicator(
                        direction = Timeline.PaginationDirection.BACKWARDS,
                        timestamp = A_FAKE_TIMESTAMP + 1,
                    )
                )
                // Typing notification
                assertThat((get(1) as MatrixTimelineItem.Virtual).virtual).isEqualTo(VirtualTimelineItem.TypingNotification)
            }
        }
    }

    @Test
    fun `ensure that starting a pagination does not emit a new loading item`() = runTest {
        val inner = FakeFfiTimeline()
        val paginationResult = CompletableDeferred<Boolean>()
        inner.paginateForwardsResult = { paginationResult.await() }
        val systemClock = FakeSystemClock()
        val sut = createRustTimeline(
            inner = inner,
            mode = Timeline.Mode.FocusedOnEvent(AN_EVENT_ID),
            systemClock = systemClock,
        )
        sut.timelineItems.test {
            // Give time for the listener to be set
            runCurrent()
            inner.emitDiff(listOf(TimelineDiff.Reset(listOf(FakeFfiTimelineItem()))))
            assertThat(awaitItem().forwardLoadingIndicatorTimestamp()).isEqualTo(A_FAKE_TIMESTAMP)
            systemClock.epochMillisResult = A_FAKE_TIMESTAMP + 1
            // Start pagination: a loading item with a new timestamp would trigger another pagination, which would be rejected
            backgroundScope.launch { sut.paginate(Timeline.PaginationDirection.FORWARDS) }
            runCurrent()
            assertThat(sut.forwardPaginationStatus.value.isPaginating).isTrue()
            expectNoEvents()
            // Finish pagination without new events: a loading item with a new timestamp is emitted, to paginate again
            paginationResult.complete(false)
            assertThat(awaitItem().forwardLoadingIndicatorTimestamp()).isEqualTo(A_FAKE_TIMESTAMP + 1)
        }
    }

    // Telement: every message has m.mentions, an empty one too (TL-TML-034)
    @Test
    fun `media is sent with the mentions of its caption`() = runTest {
        val sent = mutableListOf<UploadParameters>()
        val sut = createRustTimeline(inner = aFakeFfiTimelineSendingAttachments(sent))
        val mentions = listOf(IntentionalMention.User(A_USER_ID), IntentionalMention.Room)
        sut.sendImage(File("a"), null, AN_IMAGE_INFO, A_CAPTION, null, mentions, null)
        sut.sendVideo(File("a"), null, A_VIDEO_INFO, A_CAPTION, null, mentions, null)
        sut.sendAudio(File("a"), AN_AUDIO_INFO, A_CAPTION, null, mentions, null)
        sut.sendFile(File("a"), A_FILE_INFO, A_CAPTION, null, mentions, null)
        assertThat(sent.map { it.mentions }).containsExactlyElementsIn(List(4) { Mentions(listOf(A_USER_ID.value), true) })
    }

    @Test
    fun `media that mentions nobody says so`() = runTest {
        val sent = mutableListOf<UploadParameters>()
        val sut = createRustTimeline(inner = aFakeFfiTimelineSendingAttachments(sent))
        sut.sendImage(File("a"), null, AN_IMAGE_INFO, null, null, emptyList(), null)
        sut.sendVideo(File("a"), null, A_VIDEO_INFO, null, null, emptyList(), null)
        sut.sendAudio(File("a"), AN_AUDIO_INFO, null, null, emptyList(), null)
        sut.sendFile(File("a"), A_FILE_INFO, null, null, emptyList(), null)
        sut.sendVoiceMessage(File("a"), AN_AUDIO_INFO, listOf(0.5f), null)
        assertThat(sent.map { it.mentions }).containsExactlyElementsIn(List(5) { Mentions(emptyList(), false) })
    }

    @Test
    fun `a voice message has MSC1767's text and no caption`() = runTest {
        val sent = mutableListOf<UploadParameters>()
        val sut = createRustTimeline(inner = aFakeFfiTimelineSendingAttachments(sent))
        sut.sendVoiceMessage(File("a"), AN_AUDIO_INFO, listOf(0.5f), null)
        assertThat(sent.single().extraContentJson).isEqualTo("""{"org.matrix.msc1767.text":"Voice message"}""")
        assertThat(sent.single().caption).isNull()
    }

    @Test
    fun `a pin is sent by the SDK, without a zoom level`() = runTest {
        val sent = mutableListOf<LocationContent>()
        val inner = FakeFfiTimeline().apply { sendLocationResult = { sent += it } }
        val result = createRustTimeline(inner = inner).sendLocation(
            body = "Location",
            geoUri = "geo:1,2",
            assetType = AssetType.PIN,
            inReplyToEventId = null,
        )
        assertThat(result.isSuccess).isTrue()
        assertThat(sent).containsExactly(LocationContent("Location", "geo:1,2", null, null, RustAssetType.PIN))
    }
}

private val AN_IMAGE_INFO = ImageInfo(null, null, null, null, null, null, null)
private val A_VIDEO_INFO = VideoInfo(null, null, null, null, null, null, null, null)
private val AN_AUDIO_INFO = AudioInfo(null, null, null)
private val A_FILE_INFO = FileInfo(null, null, null, null)

private fun aFakeFfiTimelineSendingAttachments(sent: MutableList<UploadParameters>) = FakeFfiTimeline().apply {
    sendAttachmentResult = { params ->
        sent += params
        FakeFfiSendAttachmentJoinHandle()
    }
}

private fun List<MatrixTimelineItem>.forwardLoadingIndicatorTimestamp(): Long? {
    return filterIsInstance<MatrixTimelineItem.Virtual>()
        .map { it.virtual }
        .filterIsInstance<VirtualTimelineItem.LoadingIndicator>()
        .singleOrNull { it.direction == Timeline.PaginationDirection.FORWARDS }
        ?.timestamp
}

private fun TestScope.createRustTimeline(
    inner: InnerTimeline,
    mode: Timeline.Mode = Timeline.Mode.Live,
    systemClock: SystemClock = FakeSystemClock(),
    joinedRoom: JoinedRoom = FakeJoinedRoom().apply { givenRoomInfo(aRoomInfo()) },
    coroutineScope: CoroutineScope = backgroundScope,
    dispatcher: CoroutineDispatcher = testCoroutineDispatchers().io,
    roomContentForwarder: RoomContentForwarder = RoomContentForwarder(FakeFfiRoomListService(), A_USER_ID),
): RustTimeline {
    return RustTimeline(
        inner = inner,
        mode = mode,
        systemClock = systemClock,
        joinedRoom = joinedRoom,
        coroutineScope = coroutineScope,
        dispatcher = dispatcher,
        roomContentForwarder = roomContentForwarder,
    )
}
