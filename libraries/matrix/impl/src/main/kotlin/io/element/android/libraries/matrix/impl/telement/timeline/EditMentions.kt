/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.timeline

import dev.hloth.telement.libraries.wire.EventJson
import dev.hloth.telement.libraries.wire.TextMentions
import io.element.android.libraries.matrix.api.core.MatrixPatterns
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.IntentionalMention
import io.element.android.libraries.matrix.api.timeline.item.event.EventTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.event.InReplyTo
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent

/**
 * An edit replaces all of a message's mentions, so a reply's needs the quoted sender again, whom the composer doesn't know
 * (TL-TML-030). The SDK notifies only people the original didn't mention. Nothing is requested for it, as the edit has to be
 * queued before the user leaves the chat: when the quoted message isn't loaded, its sender is whom the reply mentions
 * without naming them in its text.
 */
internal fun List<IntentionalMention>.withQuotedSender(edited: EventTimelineItem, ownUserId: UserId): List<IntentionalMention> {
    val inReplyTo = (edited.content as? MessageContent)?.inReplyTo ?: return this
    val quotedSenders = if (inReplyTo is InReplyTo.Ready) listOf(inReplyTo.senderId) else edited.mentionedBeyondText()
    return (this + (quotedSenders - ownUserId).map(IntentionalMention::User)).distinct()
}

private fun EventTimelineItem.mentionedBeyondText(): List<UserId> {
    val debugInfo = timelineItemDebugInfoProvider()
    val content = (debugInfo.latestEditedJson ?: debugInfo.originalJson)?.let(EventJson::latestContent) ?: return emptyList()
    return TextMentions.beyondText(content).filter(MatrixPatterns::isUserId).map(::UserId)
}
