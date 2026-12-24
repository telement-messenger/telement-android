/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.emoji.impl.telement

import io.element.android.emojibasebindings.EmojibaseStore
import io.element.android.libraries.emoji.api.telement.emojiKey

/** The emoji picker's emoji, skin tones included, by their [emojiKey], for the form in which an emoji is sent and stored (TL-DAT-017). */
internal fun EmojibaseStore.pickerForms(): Map<String, String> {
    return allEmojis
        .flatMap { emoji -> emoji.skins.orEmpty().map { it.unicode } + emoji.unicode }
        .associateBy(::emojiKey)
}
