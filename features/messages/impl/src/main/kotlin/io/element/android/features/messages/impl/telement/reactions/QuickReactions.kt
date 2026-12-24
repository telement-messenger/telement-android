/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telement.reactions

import io.element.android.libraries.emoji.api.telement.emojiKey
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

private const val QUICK_REACTION_COUNT = 6

/** Telegram's reactions, as code points, since U+FE0F can't be seen: thumbs up, heart, fire, smiling face with hearts, clapping hands, beaming face. */
private val DEFAULT_REACTIONS = listOf("\uD83D\uDC4D\uFE0F", "\u2764\uFE0F", "\uD83D\uDD25", "\uD83E\uDD70", "\uD83D\uDC4F", "\uD83D\uDE01")

/** The emoji of a message's menu: the user's most used ones, then the default ones, six in all and each once (TL-TML-020). */
fun quickReactions(mostUsed: List<String>): ImmutableList<String> {
    return (mostUsed + DEFAULT_REACTIONS)
        .distinctBy(::emojiKey)
        .take(QUICK_REACTION_COUNT)
        .toImmutableList()
}
