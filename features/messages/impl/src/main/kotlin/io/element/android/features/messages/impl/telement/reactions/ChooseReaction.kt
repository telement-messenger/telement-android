/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telement.reactions

import io.element.android.libraries.core.extensions.flatMap
import io.element.android.libraries.emoji.api.recentemojis.AddRecentEmoji
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.api.timeline.item.event.EventOrTransactionId
import timber.log.Timber

/**
 * Reacts with an emoji from the picker or the quick reactions and counts it in the emoji history, or removes the reaction, which
 * doesn't count (TL-DAT-017). Neither does tapping a reaction under a message.
 */
suspend fun Timeline.chooseReaction(
    emoji: String,
    eventOrTransactionId: EventOrTransactionId,
    addRecentEmoji: AddRecentEmoji,
) {
    toggleReaction(emoji, eventOrTransactionId)
        .flatMap { added -> if (added) addRecentEmoji(emoji) else Result.success(Unit) }
        .onFailure { Timber.e(it, "Failed to react or to count the emoji") }
}
