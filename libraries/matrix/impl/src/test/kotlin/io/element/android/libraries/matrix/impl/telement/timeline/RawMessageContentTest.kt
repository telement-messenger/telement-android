/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.timeline

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.timeline.item.event.EventContent
import io.element.android.libraries.matrix.api.timeline.item.event.GalleryItemType
import io.element.android.libraries.matrix.api.timeline.item.event.GalleryMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.MessageType
import io.element.android.libraries.matrix.api.timeline.item.event.VideoMessageType
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustEventTimelineItem
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustGalleryItemTypeVideo
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustGalleryMessageContent
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustMessageTypeGallery
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustTimelineItemContentMsgLike
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustVideoMessageContent
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiLazyTimelineItemProvider
import io.element.android.libraries.matrix.impl.timeline.item.event.EventMessageMapper
import io.element.android.libraries.matrix.impl.timeline.item.event.EventTimelineItemMapper
import io.element.android.tests.testutils.lambda.lambdaError
import org.junit.Test
import org.matrix.rustcomponents.sdk.MsgLikeContent
import org.matrix.rustcomponents.sdk.MsgLikeKind
import org.matrix.rustcomponents.sdk.TimelineItemContent
import org.matrix.rustcomponents.sdk.MessageContent as RustMessageContent
import org.matrix.rustcomponents.sdk.MessageType as RustMessageType

class RawMessageContentTest {
    private val mapper = EventTimelineItemMapper()

    @Test
    fun `a video whose JSON has MSC4546's stable flag is a video note`() {
        val content = mapItem(
            rustMessageType = RustMessageType.Video(aRustVideoMessageContent()),
            latestJson = { anEvent("""{"msgtype": "m.video", "body": "Video message.mp4", "url": "mxc://server/video", "m.circle": true}""") },
        )
        assertThat(content.videoType().isCircle).isTrue()
    }

    @Test
    fun `a video the SDK knows as a video note doesn't ask for its JSON`() {
        val content = mapItem(
            rustMessageType = RustMessageType.Video(aRustVideoMessageContent().copy(circle = true)),
            latestJson = { lambdaError() },
        )
        assertThat(content.videoType().isCircle).isTrue()
    }

    @Test
    fun `an edited video is read from its latest edit`() {
        val edit = $$"""
            {
                "msgtype": "m.video",
                "body": "* Video message.mp4",
                "m.new_content": {"msgtype": "m.video", "body": "Video message.mp4", "m.circle": true},
                "m.relates_to": {"rel_type": "m.replace", "event_id": "$original"}
            }
        """.trimIndent()
        val content = mapItem(
            rustMessageType = RustMessageType.Video(aRustVideoMessageContent()),
            latestJson = { anEvent(edit) },
        )
        assertThat(content.videoType().isCircle).isTrue()
    }

    @Test
    fun `a video without a circle flag in its JSON is an ordinary video`() {
        val content = mapItem(
            rustMessageType = RustMessageType.Video(aRustVideoMessageContent()),
            latestJson = { anEvent("""{"msgtype": "m.video", "body": "a.mp4", "m.circle": "true"}""") },
        )
        assertThat(content.videoType().isCircle).isFalse()
    }

    @Test
    fun `a video without readable JSON stays as the SDK mapped it`() {
        val sdkContent = RawMessageContent.complete(aVideoContent()) { null }
        assertThat(sdkContent).isEqualTo(aVideoContent())
        val unreadable = RawMessageContent.complete(aVideoContent()) { """{"content": """ }
        assertThat(unreadable).isEqualTo(aVideoContent())
    }

    @Test
    fun `a text message doesn't ask for its JSON`() {
        val item = mapper.map(
            aRustEventTimelineItem(
                content = aRustTimelineItemContentMsgLike(),
                lazyProvider = FakeFfiLazyTimelineItemProvider(latestJsonResult = { lambdaError() }),
            )
        )
        assertThat(item.content).isInstanceOf(MessageContent::class.java)
    }

    @Test
    fun `a gallery's video keeps the SDK's circle flag`() {
        val gallery = EventMessageMapper().mapMessageType(
            aRustMessageTypeGallery(
                aRustGalleryMessageContent(itemTypes = listOf(aRustGalleryItemTypeVideo(aRustVideoMessageContent().copy(circle = true))))
            )
        ) as GalleryMessageType
        assertThat((gallery.items.single() as GalleryItemType.Video).content.isCircle).isTrue()
    }

    private fun mapItem(rustMessageType: RustMessageType, latestJson: () -> String?): EventContent {
        return mapper.map(
            aRustEventTimelineItem(
                content = TimelineItemContent.MsgLike(
                    content = MsgLikeContent(
                        kind = MsgLikeKind.Message(
                            content = RustMessageContent(msgType = rustMessageType, body = "body", isEdited = false, mentions = null),
                        ),
                        threadRoot = null,
                        inReplyTo = null,
                        threadSummary = null,
                    ),
                ),
                lazyProvider = FakeFfiLazyTimelineItemProvider(latestJsonResult = latestJson),
            )
        ).content
    }

    private fun anEvent(content: String) = $$"""{"type": "m.room.message", "event_id": "$event", "content": $$content}"""

    private fun aVideoContent() = MessageContent(
        body = "a.mp4",
        inReplyTo = null,
        isEdited = false,
        threadInfo = null,
        type = VideoMessageType(
            filename = "a.mp4",
            caption = null,
            formattedCaption = null,
            source = MediaSource("mxc://server/video"),
            info = null,
        ),
    )

    private fun EventContent.messageType(): MessageType = (this as MessageContent).type

    private fun EventContent.videoType(): VideoMessageType = messageType() as VideoMessageType
}
