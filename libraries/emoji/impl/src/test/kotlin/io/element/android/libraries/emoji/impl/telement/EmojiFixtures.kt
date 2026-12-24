/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.emoji.impl.telement

import io.element.android.emojibasebindings.Emoji
import io.element.android.emojibasebindings.EmojiSkin
import io.element.android.emojibasebindings.EmojibaseCategory
import io.element.android.libraries.emoji.impl.fixtures.FakeEmojibaseProvider
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

// Written as code points, as U+FE0F can't be seen
internal const val BARE_THUMBS_UP = "\uD83D\uDC4D"
internal const val THUMBS_UP = "\uD83D\uDC4D\uFE0F"
internal const val DARK_THUMBS_UP = "\uD83D\uDC4D\uD83C\uDFFF"
internal const val BARE_HEART = "\u2764"
internal const val HEART = "\u2764\uFE0F"
internal const val FIRE = "\uD83D\uDD25"

/** A man with a beard: three characters that become one emoji with U+200D between them. */
internal const val BEARDED_MAN = "\uD83E\uDDD4\u200D\u2642\uFE0F"

/** A picker with these emoji, whose forms are those of the real one. */
internal fun aPickerWithFewEmoji() = FakeEmojibaseProvider(
    mapOf(
        EmojibaseCategory.People to persistentListOf(anEmoji(THUMBS_UP, DARK_THUMBS_UP), anEmoji(BEARDED_MAN)),
        EmojibaseCategory.Symbols to persistentListOf(anEmoji(HEART)),
        EmojibaseCategory.Nature to persistentListOf(anEmoji(FIRE)),
    )
)

private fun anEmoji(unicode: String, vararg skins: String) = Emoji(
    hexcode = "",
    label = "",
    tags = null,
    shortcodes = persistentListOf(),
    unicode = unicode,
    skins = skins.map { EmojiSkin("", "", it) }.toImmutableList(),
)
