/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.timeline

import dev.hloth.telement.libraries.wire.AnimatedFlags
import dev.hloth.telement.libraries.wire.EventJson
import dev.hloth.telement.libraries.wire.SharedLocation
import dev.hloth.telement.libraries.wire.StickerContentReader
import dev.hloth.telement.libraries.wire.StickerEmoji
import dev.hloth.telement.libraries.wire.StickerPackReference
import dev.hloth.telement.libraries.wire.VideoNote
import dev.hloth.telement.libraries.wire.VoiceAudio
import dev.hloth.telement.libraries.wire.VoiceMessage
import io.element.android.libraries.matrix.api.media.AudioDetails
import io.element.android.libraries.matrix.api.media.AudioInfo
import io.element.android.libraries.matrix.api.room.location.AssetType
import io.element.android.libraries.matrix.api.timeline.item.EventThreadInfo
import io.element.android.libraries.matrix.api.timeline.item.event.AudioMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.EventContent
import io.element.android.libraries.matrix.api.timeline.item.event.LocationMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.MessageType
import io.element.android.libraries.matrix.api.timeline.item.event.StickerContent
import io.element.android.libraries.matrix.api.timeline.item.event.VideoMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.VoiceMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.telement.TelementStickerData
import io.element.android.libraries.matrix.impl.media.fromMSC3246range
import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.json.JsonObject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Telement's one raw JSON hook per timeline item: it completes what the Rust SDK maps with what the SDK doesn't read,
 * from the item's latest JSON (its latest edit's, else its own). It asks for that JSON once, and only for the items
 * that need it, as each call crosses the FFI. Only a reply in a thread needs its original JSON.
 */
internal object RawMessageContent {
    fun complete(sdkContent: EventContent, originalJson: () -> String?, latestJson: () -> String?): EventContent {
        val content = if (sdkContent is MessageContent) sdkContent.withoutFallbackQuote(originalJson) else sdkContent
        if (!content.needsRawJson()) return content
        val raw = latestJson()?.let(EventJson::latestContent) ?: return content
        if (content is MessageContent) return content.copy(type = content.type.complete(raw))
        if (content is StickerContent) return content.copy(telement = raw.toTelementStickerData())
        return content
    }

    /**
     * A thread message that isn't a reply still names the one before it, for clients without threads. The SDK leaves that out
     * only in the thread's own timeline, so that elsewhere, as in the pinned messages, it would show a quote nobody made.
     */
    private fun MessageContent.withoutFallbackQuote(originalJson: () -> String?): MessageContent {
        if (inReplyTo == null || threadInfo !is EventThreadInfo.ThreadResponse) return this
        val isFallback = originalJson()?.let(EventJson::isThreadFallback) == true
        return if (isFallback) copy(inReplyTo = null) else this
    }

    private fun EventContent.needsRawJson(): Boolean {
        // The SDK reads only the stable animated flag, and none of Telement's sticker fields
        if (this is StickerContent) return true
        return this is MessageContent && type.needsRawJson()
    }

    private fun MessageType.needsRawJson(): Boolean {
        // The SDK reads only MSC4546's unstable flag
        if (this is VideoMessageType) return !isCircle
        // The SDK reads only MSC3245's voice mark, not MSC2516's legacy one, and only MSC3488's unstable location names
        return this is AudioMessageType || this is LocationMessageType
    }

    private fun MessageType.complete(raw: JsonObject): MessageType {
        if (this is VideoMessageType) return copy(isCircle = VideoNote.isVideoNote(raw))
        if (this is AudioMessageType && VoiceMessage.isVoiceMessage(raw)) return toVoiceMessage(VoiceMessage.readAudio(raw))
        if (this is LocationMessageType) return withLocation(raw)
        return this
    }

    private fun LocationMessageType.withLocation(raw: JsonObject): LocationMessageType {
        val location = SharedLocation.readLocation(raw)
        return copy(
            geoUri = location?.uri ?: geoUri,
            description = location?.description,
            assetType = when (SharedLocation.readAssetType(raw)) {
                SharedLocation.ASSET_SELF -> AssetType.SENDER
                SharedLocation.ASSET_PIN -> AssetType.PIN
                else -> AssetType.UNKNOWN
            },
        )
    }

    private fun AudioMessageType.toVoiceMessage(audio: VoiceAudio?) = VoiceMessageType(
        filename = filename,
        caption = caption,
        formattedCaption = formattedCaption,
        source = source,
        info = info,
        details = audio?.toAudioDetails(info),
    )

    private fun VoiceAudio.toAudioDetails(info: AudioInfo?) = AudioDetails(
        duration = durationMillis?.milliseconds ?: info?.duration ?: Duration.ZERO,
        waveform = waveform.map { it.toUShort() }.fromMSC3246range().toImmutableList(),
    )

    private fun JsonObject.toTelementStickerData() = TelementStickerData(
        isAnimated = (get("info") as? JsonObject)?.let(AnimatedFlags::readAnimatedFlag),
        packReference = StickerContentReader.readPackReference(this)?.toPackReference(),
        packLink = StickerContentReader.readPackLink(this),
        emoji = StickerEmoji.read(this).toImmutableList(),
    )

    private fun StickerPackReference.toPackReference() = TelementStickerData.PackReference(
        roomId = roomId,
        stateKey = stateKey,
        shortcode = shortcode,
        via = via.toImmutableList(),
        snapshotUrl = snapshotUrl,
    )
}
