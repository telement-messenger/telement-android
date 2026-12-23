/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.room

import dev.hloth.telement.libraries.wire.EventJson
import dev.hloth.telement.libraries.wire.ForwardedContent
import dev.hloth.telement.libraries.wire.SharedLocation
import dev.hloth.telement.libraries.wire.TextMentions
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.serialization.json.JsonObject
import org.matrix.rustcomponents.sdk.AssetType
import org.matrix.rustcomponents.sdk.FormattedBody
import org.matrix.rustcomponents.sdk.LazyTimelineItemProvider
import org.matrix.rustcomponents.sdk.LocationContent
import org.matrix.rustcomponents.sdk.Mentions
import org.matrix.rustcomponents.sdk.MessageContent
import org.matrix.rustcomponents.sdk.MessageFormat
import org.matrix.rustcomponents.sdk.MessageType
import org.matrix.rustcomponents.sdk.Timeline
import org.matrix.rustcomponents.sdk.contentWithoutRelationFromMessage

/** A message as it goes to another chat (TL-ROM-014). */
internal fun interface ForwardedMessage {
    suspend fun sendTo(timeline: Timeline)
}

/** The SDK sends the fields it reads and no mentions. Where it and the added fields have the same one, the SDK's stays. */
internal fun MessageContent.toForwardedMessage(event: LazyTimelineItemProvider, ownUserId: UserId): ForwardedMessage {
    val messageType = msgType
    if (messageType is MessageType.Location) return messageType.content.toForwardedPin(event)
    val content = contentWithoutRelationFromMessage(this).withMentions(forwardedMentions(ownUserId))
    val fields = forwardedFields(event)
    return ForwardedMessage { timeline -> timeline.sendWithExtraContent(content, fields) }
}

/**
 * A forwarded location is a dropped pin: the SDK would send it as the position of the user who forwards it (TL-ROM-022).
 * Only a pin keeps its text and description, as those of another location may tell whose position it was.
 */
private fun LocationContent.toForwardedPin(event: LazyTimelineItemProvider): ForwardedMessage {
    val json = event.latestJson()?.let(EventJson::latestContent) ?: JsonObject(emptyMap())
    val location = SharedLocation.readLocation(json)
    val uri = location?.uri ?: geoUri
    val isPin = SharedLocation.readAssetType(json) == SharedLocation.ASSET_PIN
    return ForwardedMessage { timeline ->
        timeline.sendLocation(
            body = if (isPin) body else "Location was shared at $uri",
            geoUri = uri,
            description = location?.description?.takeIf { isPin },
            zoomLevel = null,
            assetType = AssetType.PIN,
            repliedToEventId = null,
        )
    }
}

/**
 * Whom a forwarded message mentions: the people and the room its text names, whatever the original's `m.mentions` say. So the
 * sender it only quoted learns nothing of the other chat. The user who forwards it isn't mentioned.
 */
internal fun MessageContent.forwardedMentions(ownUserId: UserId): Mentions {
    val text = msgType.text()
    val html = text.formatted?.takeIf { it.format == MessageFormat.Html }?.body
    return Mentions(
        userIds = html?.let(TextMentions::linkedUsers).orEmpty() - ownUserId.value,
        room = TextMentions.namesRoom(text.body, html),
    )
}

/**
 * The fields the SDK doesn't read, from the message's JSON. An edit that isn't sent yet isn't in that JSON, only in what the SDK
 * gives: then a text goes without them, and a file without those of its old caption.
 */
internal fun MessageContent.forwardedFields(event: LazyTimelineItemProvider): String? {
    val json = event.latestJson()?.let(EventJson::latestContent) ?: return null
    val isJsonOutdated = isEdited && event.debugInfo().latestEditJson == null
    val fields = when {
        !isJsonOutdated -> ForwardedContent.fields(json)
        msgType is MessageType.Text || msgType is MessageType.Notice || msgType is MessageType.Emote -> null
        else -> ForwardedContent.fieldsBesideCaption(json)
    }
    return fields?.toString()
}

private data class MessageText(
    val body: String?,
    val formatted: FormattedBody?,
)

private fun MessageType.text(): MessageText = when (this) {
    is MessageType.Text -> MessageText(content.body, content.formatted)
    is MessageType.Notice -> MessageText(content.body, content.formatted)
    is MessageType.Emote -> MessageText(content.body, content.formatted)
    is MessageType.Gallery -> MessageText(content.body, content.formatted)
    is MessageType.Image -> MessageText(content.caption, content.formattedCaption)
    is MessageType.Video -> MessageText(content.caption, content.formattedCaption)
    is MessageType.Audio -> MessageText(content.caption, content.formattedCaption)
    is MessageType.File -> MessageText(content.caption, content.formattedCaption)
    is MessageType.Location -> MessageText(body = null, formatted = null)
    is MessageType.Other -> MessageText(body, formatted = null)
}
