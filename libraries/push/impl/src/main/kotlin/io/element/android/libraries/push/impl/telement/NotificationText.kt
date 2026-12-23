/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import dev.hloth.telement.libraries.eventnames.EventShortName
import dev.hloth.telement.libraries.uistrings.TelementStrings
import dev.hloth.telement.libraries.wire.EventJson
import dev.hloth.telement.libraries.wire.MessageContentReader
import dev.hloth.telement.libraries.wire.TypedContent
import dev.hloth.telement.libraries.wire.VoiceMessage
import dev.zacsweers.metro.Inject
import io.element.android.libraries.matrix.api.permalink.PermalinkParser
import io.element.android.libraries.matrix.api.timeline.item.event.AudioMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.EmoteMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.FormattedBody
import io.element.android.libraries.matrix.api.timeline.item.event.GalleryMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.ImageMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.LocationMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.MessageFormat
import io.element.android.libraries.matrix.api.timeline.item.event.MessageType
import io.element.android.libraries.matrix.api.timeline.item.event.MessageTypeWithAttachment
import io.element.android.libraries.matrix.api.timeline.item.event.NoticeMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.OtherMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.TextMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.VoiceMessageType
import io.element.android.libraries.matrix.ui.messages.telement.PlainReplyFallback
import io.element.android.libraries.matrix.ui.messages.telement.withoutSpoilers
import io.element.android.libraries.matrix.ui.messages.toPlainText
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.services.toolbox.api.strings.StringProvider
import kotlinx.serialization.json.JsonObject

/**
 * What a notification says of an event, as Desktop's do (TL-NTF-001). It reads the event's JSON as it arrived, as the Rust
 * SDK leaves out some of it: Telement's fields, some messages' HTML, and `data-mx-spoiler` on every element but `span`.
 */
@Inject
class NotificationText(
    private val stringProvider: StringProvider,
    private val permalinkParser: PermalinkParser,
    private val eventShortName: EventShortName,
) {
    /** A sticker's first emoji and "Sticker", or "Sticker" alone. */
    fun ofSticker(rawEvent: String?): String {
        return rawEvent?.let(EventJson::ownContent)?.shortName() ?: eventShortName.sticker(firstEmoji = null)
    }

    /**
     * A message's text, without its sender, which the notification shows. It is null for a picture without a caption when
     * the notification [showsPicture].
     */
    fun ofMessage(messageType: MessageType, rawEvent: String?, showsPicture: Boolean): String? {
        val event = rawEvent?.let(EventJson::ownContent)
        val content = event?.content
        return event?.shortName() ?: when (messageType) {
            is TextMessageType -> text(messageType.body, messageType.formatted, content)
            is NoticeMessageType -> text(messageType.body, messageType.formatted, content)
            is EmoteMessageType -> text(messageType.body, messageType.formatted, content)
            is GalleryMessageType -> text(messageType.body, messageType.formatted, content)
            is OtherMessageType -> text(messageType.body, formatted = null, content)
            is LocationMessageType -> stringProvider.getString(TelementStrings.telement_notification_location_shared)
            is VoiceMessageType -> voiceMessage()
            is AudioMessageType -> if (content != null && VoiceMessage.isVoiceMessage(content)) voiceMessage() else messageType.captionOrFilename(content)
            is ImageMessageType -> if (showsPicture) messageType.captionText(content) else messageType.captionOrFilename(content)
            is MessageTypeWithAttachment -> messageType.captionOrFilename(content)
        }
    }

    private fun TypedContent.shortName(): String? = eventShortName.of(type, content)

    private fun voiceMessage(): String = stringProvider.getString(CommonStrings.common_voice_message)

    private fun MessageTypeWithAttachment.captionOrFilename(content: JsonObject?): String = captionText(content) ?: filename

    private fun MessageTypeWithAttachment.captionText(content: JsonObject?): String? {
        return htmlText(formattedCaption, content) ?: caption?.withoutReplyFallback(content)
    }

    private fun text(body: String, formatted: FormattedBody?, content: JsonObject?): String {
        val plainBody = content?.let(MessageContentReader::body) ?: body
        return htmlText(formatted, content) ?: plainBody.withoutReplyFallback(content)
    }

    /** The text of the message's HTML with its spoilers hidden, or null when it has none. */
    private fun htmlText(formatted: FormattedBody?, content: JsonObject?): String? {
        val html = content?.let(MessageContentReader::formattedBody)?.let { FormattedBody(MessageFormat.HTML, it) } ?: formatted
        return html
            ?.withoutSpoilers(stringProvider.getString(TelementStrings.telement_notification_spoiler))
            ?.toPlainText(permalinkParser)
            ?.takeIf { it.isNotEmpty() }
    }

    /** Only a reply's text may start with a fallback (TL-TML-034); a message whose JSON can't be read may be one. */
    private fun String.withoutReplyFallback(content: JsonObject?): String {
        return if (content == null || MessageContentReader.isReply(content)) PlainReplyFallback.remove(this) else this
    }
}
