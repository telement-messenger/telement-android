/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telement.reactions

import io.element.android.libraries.core.extensions.flatMap
import io.element.android.libraries.emoji.api.recentemojis.AddRecentEmoji
import io.element.android.libraries.emoji.api.telement.emojiKey
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.api.timeline.item.event.EventOrTransactionId
import kotlinx.coroutines.flow.first
import timber.log.Timber

/**
 * Reacts with an emoji from the picker or the quick reactions and counts it in the emoji history. When the user has reacted with
 * it already, that goes instead, whichever form of the emoji it has, and doesn't count (TL-DAT-017). Neither does tapping a
 * reaction under a message, which adds or removes exactly that one.
 */
suspend fun Timeline.chooseReaction(
    emoji: String,
    eventOrTransactionId: EventOrTransactionId,
    ownUserId: UserId,
    addRecentEmoji: AddRecentEmoji,
) {
    // Looked up now, as the message may have changed since the picker was opened
    val ownReactions = ownReactions(emoji, eventOrTransactionId, ownUserId)
    ownReactions.ifEmpty { listOf(emoji) }.forEach { key ->
        toggleReaction(key, eventOrTransactionId)
            .flatMap { added -> if (added) addRecentEmoji(emoji) else Result.success(Unit) }
            .onFailure { Timber.e(it, "Failed to react or to count the emoji") }
    }
}

/** The keys of the user's reactions with this emoji. There are two when the user reacted from an app that leaves out U+FE0F as well. */
private suspend fun Timeline.ownReactions(emoji: String, eventOrTransactionId: EventOrTransactionId, ownUserId: UserId): List<String> {
    return timelineItems.first()
        .filterIsInstance<MatrixTimelineItem.Event>()
        .firstOrNull { it.isItem(eventOrTransactionId) }
        ?.event
        ?.reactions
        ?.filter { reaction -> emojiKey(reaction.key) == emojiKey(emoji) && reaction.senders.any { it.senderId == ownUserId } }
        ?.map { it.key }
        .orEmpty()
}

private fun MatrixTimelineItem.Event.isItem(eventOrTransactionId: EventOrTransactionId): Boolean = when (eventOrTransactionId) {
    is EventOrTransactionId.Event -> eventId == eventOrTransactionId.id
    is EventOrTransactionId.Transaction -> transactionId == eventOrTransactionId.id
}
