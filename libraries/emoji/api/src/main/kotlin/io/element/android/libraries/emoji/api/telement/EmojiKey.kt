/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.emoji.api.telement

/** What an emoji is compared by: itself without the invisible U+FE0F, which some apps send and others don't (TL-DAT-017). */
fun emojiKey(emoji: String): String = emoji.replace("\uFE0F", "")

/** Whether the emoji is among these, in any of its forms. */
fun Iterable<String>.containsEmoji(emoji: String): Boolean = any { emojiKey(it) == emojiKey(emoji) }
