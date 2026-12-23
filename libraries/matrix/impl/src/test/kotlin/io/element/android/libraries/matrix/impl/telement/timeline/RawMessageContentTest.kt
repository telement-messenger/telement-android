/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.timeline

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.media.AudioDetails
import io.element.android.libraries.matrix.api.media.AudioInfo
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.room.location.AssetType
import io.element.android.libraries.matrix.api.timeline.item.EventThreadInfo
import io.element.android.libraries.matrix.api.timeline.item.event.AudioMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.EventContent
import io.element.android.libraries.matrix.api.timeline.item.event.GalleryItemType
import io.element.android.libraries.matrix.api.timeline.item.event.GalleryMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.InReplyTo
import io.element.android.libraries.matrix.api.timeline.item.event.LocationMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.MessageType
import io.element.android.libraries.matrix.api.timeline.item.event.StickerContent
import io.element.android.libraries.matrix.api.timeline.item.event.TextMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.VideoMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.VoiceMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.telement.TelementStickerData
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustAudioMessageContent
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustEventTimelineItem
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustGalleryItemTypeVideo
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustGalleryMessageContent
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustMessageTypeGallery
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustTimelineItemContentMsgLike
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustVideoMessageContent
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiLazyTimelineItemProvider
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiMediaSource
import io.element.android.libraries.matrix.impl.timeline.item.event.EventMessageMapper
import io.element.android.libraries.matrix.impl.timeline.item.event.EventTimelineItemMapper
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_THREAD_ID
import io.element.android.tests.testutils.lambda.lambdaError
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test
import org.matrix.rustcomponents.sdk.ImageInfo
import org.matrix.rustcomponents.sdk.LocationContent
import org.matrix.rustcomponents.sdk.MsgLikeContent
import org.matrix.rustcomponents.sdk.MsgLikeKind
import org.matrix.rustcomponents.sdk.TimelineItemContent
import org.matrix.rustcomponents.sdk.UnstableVoiceContent
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import org.matrix.rustcomponents.sdk.AssetType as RustAssetType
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
        val sdkContent = RawMessageContent.complete(aVideoContent(), originalJson = { lambdaError() }, latestJson = { null })
        assertThat(sdkContent).isEqualTo(aVideoContent())
        val unreadable = RawMessageContent.complete(aVideoContent(), originalJson = { lambdaError() }, latestJson = { """{"content": """ })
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

    @Test
    fun `audio with the legacy MSC2516 voice mark is a voice message with its waveform`() {
        val content = mapItem(
            rustMessageType = RustMessageType.Audio(aRustAudioMessageContent(filename = "Voice message.ogg")),
            latestJson = {
                anEvent(
                    """
                    {
                        "msgtype": "m.audio",
                        "body": "Voice message.ogg",
                        "org.matrix.msc2516.voice": {},
                        "org.matrix.msc1767.audio": {"duration": 5230, "waveform": [0, 512, 1024]}
                    }
                    """.trimIndent()
                )
            },
        )
        assertThat(content.messageType()).isEqualTo(
            VoiceMessageType(
                filename = "Voice message.ogg",
                caption = null,
                formattedCaption = null,
                source = MediaSource(url = "mxc://server/audio", json = """{"url":"mxc://server/audio"}"""),
                info = null,
                details = AudioDetails(duration = 5230.milliseconds, waveform = persistentListOf(0f, 0.5f, 1f)),
            )
        )
    }

    @Test
    fun `a legacy voice message without an audio part has no waveform`() {
        val content = mapItem(
            rustMessageType = RustMessageType.Audio(aRustAudioMessageContent()),
            latestJson = { anEvent("""{"msgtype": "m.audio", "body": "a.ogg", "org.matrix.msc2516.voice": {}}""") },
        )
        assertThat((content.messageType() as VoiceMessageType).details).isNull()
    }

    @Test
    fun `a legacy voice message's audio part without a duration takes the file's`() {
        val audio = MessageContent(
            body = "a.ogg",
            inReplyTo = null,
            isEdited = false,
            threadInfo = null,
            type = AudioMessageType(
                filename = "a.ogg",
                caption = null,
                formattedCaption = null,
                source = MediaSource("mxc://server/audio"),
                info = AudioInfo(duration = 3.seconds, size = null, mimetype = "audio/ogg"),
            ),
        )
        val json = anEvent("""{"msgtype": "m.audio", "org.matrix.msc2516.voice": true, "org.matrix.msc1767.audio": {"waveform": [256]}}""")
        val result = RawMessageContent.complete(audio, originalJson = { lambdaError() }, latestJson = { json })
        assertThat((result.messageType() as VoiceMessageType).details).isEqualTo(
            AudioDetails(duration = 3.seconds, waveform = persistentListOf(0.25f))
        )
    }

    @Test
    fun `audio without a voice mark stays audio`() {
        val content = mapItem(
            rustMessageType = RustMessageType.Audio(aRustAudioMessageContent()),
            latestJson = { anEvent("""{"msgtype": "m.audio", "body": "audio.mp3", "org.matrix.msc2516.voice": false}""") },
        )
        assertThat(content.messageType()).isInstanceOf(AudioMessageType::class.java)
    }

    @Test
    fun `a voice message the SDK knows doesn't ask for its JSON`() {
        val content = mapItem(
            rustMessageType = RustMessageType.Audio(aRustAudioMessageContent(voice = UnstableVoiceContent())),
            latestJson = { lambdaError() },
        )
        assertThat(content.messageType()).isInstanceOf(VoiceMessageType::class.java)
    }

    @Test
    fun `a location with only MSC3488's stable names is read from them`() {
        val content = mapItem(
            rustMessageType = aRustLocation(),
            latestJson = {
                anEvent(
                    """
                    {
                        "msgtype": "m.location",
                        "body": "Location",
                        "geo_uri": "geo:51.5,-0.12",
                        "m.location": {"uri": "geo:48.85,2.35", "description": "Paris"},
                        "m.asset": {"type": "m.pin"}
                    }
                    """.trimIndent()
                )
            },
        )
        assertThat(content.messageType()).isEqualTo(
            LocationMessageType(body = "Location", geoUri = "geo:48.85,2.35", description = "Paris", assetType = AssetType.PIN)
        )
    }

    @Test
    fun `a location's unstable names win over the stable ones`() {
        val content = mapItem(
            rustMessageType = aRustLocation(description = "London", asset = RustAssetType.SENDER),
            latestJson = {
                anEvent(
                    """
                    {
                        "msgtype": "m.location",
                        "body": "Location",
                        "geo_uri": "geo:51.5,-0.12",
                        "org.matrix.msc3488.location": {"uri": "geo:51.5,-0.12", "description": "London"},
                        "org.matrix.msc3488.asset": {"type": "m.self"},
                        "m.location": {"uri": "geo:48.85,2.35", "description": "Paris"},
                        "m.asset": {"type": "m.pin"}
                    }
                    """.trimIndent()
                )
            },
        )
        assertThat(content.messageType()).isEqualTo(
            LocationMessageType(body = "Location", geoUri = "geo:51.5,-0.12", description = "London", assetType = AssetType.SENDER)
        )
    }

    @Test
    fun `a location with an unknown asset type has an unknown asset`() {
        val content = mapItem(
            rustMessageType = aRustLocation(),
            latestJson = { anEvent("""{"msgtype": "m.location", "body": "Location", "geo_uri": "geo:51.5,-0.12", "m.asset": {"type": "m.custom"}}""") },
        )
        assertThat((content.messageType() as LocationMessageType).assetType).isEqualTo(AssetType.UNKNOWN)
    }

    private fun aRustLocation(description: String? = null, asset: RustAssetType = RustAssetType.SENDER) = RustMessageType.Location(
        content = LocationContent(body = "Location", geoUri = "geo:51.5,-0.12", description = description, zoomLevel = null, asset = asset)
    )

    @Test
    fun `a sticker carries its emoji, animated flags and pack reference`() {
        val sticker = """
            {
                "body": "😁",
                "url": "mxc://example.org/grin",
                "info": {
                    "w": 256,
                    "h": 256,
                    "mimetype": "image/webp",
                    "is_animated": false,
                    "org.matrix.msc4230.is_animated": false,
                    "dev.hloth.telement.emoji": ["😁"]
                },
                "m.mentions": {},
                "com.beeper.msc4459.image_source_packs": {
                    "mxc://example.org/grin": {
                        "room_id": "!moods:example.org",
                        "via": ["example.org", "other.org"],
                        "state_key": "moods-a1b2c3",
                        "shortcode": "grin",
                        "dev.hloth.telement.snapshot": "mxc://example.org/snapshot-7"
                    }
                }
            }
        """.trimIndent()
        val content = mapSticker(latestJson = { aSticker(sticker) })
        assertThat(content.telement).isEqualTo(
            TelementStickerData(
                isAnimated = false,
                packReference = TelementStickerData.PackReference(
                    roomId = "!moods:example.org",
                    stateKey = "moods-a1b2c3",
                    shortcode = "grin",
                    via = persistentListOf("example.org", "other.org"),
                    snapshotUrl = "mxc://example.org/snapshot-7",
                ),
                packLink = null,
                emoji = persistentListOf("😁"),
            )
        )
    }

    @Test
    fun `a bridged sticker carries its emoji, MSC4230's unstable flag and its pack link`() {
        val sticker = """
            {
                "body": "👍",
                "url": "mxc://example.org/cat",
                "info": {
                    "mimetype": "video/webm",
                    "org.matrix.msc4230.is_animated": true,
                    "fi.mau.bridged_sticker": {"network": "telegram", "id": "1", "emoji": "👍", "pack_url": "https://t.me/addstickers/Cats"}
                }
            }
        """.trimIndent()
        val content = mapSticker(latestJson = { aSticker(sticker) })
        assertThat(content.telement).isEqualTo(
            TelementStickerData(
                isAnimated = true,
                packReference = null,
                packLink = "https://t.me/addstickers/Cats",
                emoji = persistentListOf("👍"),
            )
        )
    }

    @Test
    fun `a sticker without JSON carries nothing of Telement's`() {
        assertThat(mapSticker(latestJson = { null }).telement).isNull()
    }

    @Test
    fun `a thread message that names the one before it only for older clients shows no quote, edited too`() {
        val original = anEvent($$"""{"body": "hi", "m.relates_to": {"rel_type": "m.thread", "event_id": "$root", "is_falling_back": true}}""")
        assertThat(aTextReply(A_THREAD).withOriginalJson(original).inReplyTo).isNull()
        assertThat(aTextReply(A_THREAD).copy(isEdited = true).withOriginalJson(original).inReplyTo).isNull()
    }

    @Test
    fun `a reply in a thread keeps its quote`() {
        val reply = aTextReply(A_THREAD)
        val original = anEvent($$"""{"body": "hi", "m.relates_to": {"rel_type": "m.thread", "event_id": "$root", "is_falling_back": false}}""")
        assertThat(reply.withOriginalJson(original)).isEqualTo(reply)
        assertThat(reply.withOriginalJson(null)).isEqualTo(reply)
    }

    @Test
    fun `only a reply in a thread asks for its original JSON`() {
        val reply = aTextReply(threadInfo = null)
        val message = aTextReply(A_THREAD).copy(inReplyTo = null)
        assertThat(RawMessageContent.complete(reply, originalJson = { lambdaError() }, latestJson = { lambdaError() })).isEqualTo(reply)
        assertThat(RawMessageContent.complete(message, originalJson = { lambdaError() }, latestJson = { lambdaError() })).isEqualTo(message)
    }

    private fun aTextReply(threadInfo: EventThreadInfo?) = MessageContent(
        body = "hi",
        inReplyTo = InReplyTo.NotLoaded(AN_EVENT_ID),
        isEdited = false,
        threadInfo = threadInfo,
        type = TextMessageType(body = "hi", formatted = null),
    )

    private fun MessageContent.withOriginalJson(json: String?): MessageContent {
        return RawMessageContent.complete(this, originalJson = { json }, latestJson = { lambdaError() }) as MessageContent
    }

    private fun mapSticker(latestJson: () -> String?): StickerContent {
        return mapper.map(
            aRustEventTimelineItem(
                content = TimelineItemContent.MsgLike(
                    content = MsgLikeContent(
                        kind = MsgLikeKind.Sticker(
                            body = "sticker",
                            info = ImageInfo(
                                height = null,
                                width = null,
                                mimetype = null,
                                size = null,
                                thumbnailInfo = null,
                                thumbnailSource = null,
                                blurhash = null,
                                isAnimated = null,
                            ),
                            source = FakeFfiMediaSource("mxc://example.org/grin"),
                        ),
                        threadRoot = null,
                        inReplyTo = null,
                        threadSummary = null,
                    ),
                ),
                lazyProvider = FakeFfiLazyTimelineItemProvider(latestJsonResult = latestJson),
            )
        ).content as StickerContent
    }

    private fun aSticker(content: String) = $$"""{"type": "m.sticker", "event_id": "$sticker", "content": $$content}"""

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

private val A_THREAD = EventThreadInfo.ThreadResponse(A_THREAD_ID)
