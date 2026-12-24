/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.emoji.impl.telement

import dev.hloth.telement.libraries.accountdata.api.GlobalAccountData
import dev.hloth.telement.libraries.wire.RecentEmoji
import dev.hloth.telement.libraries.wire.RecentEmojiContent
import dev.hloth.telement.libraries.wire.WireKeys
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.emoji.api.telement.emojiKey
import io.element.android.libraries.emoji.impl.EmojibaseProvider
import kotlinx.serialization.json.JsonObject

/** Not only the most used ones: an emoji that wasn't used for a while keeps its total. */
private const val HISTORY_SIZE = 100

/** The user's emoji history, which Element Web and Telement on other devices show and add to as well (TL-DAT-017). */
@SingleIn(SessionScope::class)
@Inject
class RecentEmojiStore(
    private val accountData: GlobalAccountData,
    private val emojibaseProvider: EmojibaseProvider,
) {
    private var loadedPickerForms: Map<String, String>? = null

    /** The emoji of the history that the picker has, the highest total first, and of equal ones the most recent first. */
    suspend fun mostUsed(): Result<List<String>> {
        val pickerForms = pickerForms()
        val legacyHistory = legacyHistory()
        return accountData.read(WireKeys.RECENT_EMOJI).map { content ->
            content.history(legacyHistory, pickerForms)
                .filter { emojiKey(it.emoji) in pickerForms }
                .sortedByDescending { it.total }
                .map { it.emoji }
        }
    }

    /** Moves the emoji to the front of the history and counts it. */
    suspend fun add(emoji: String): Result<Unit> {
        val pickerForms = pickerForms()
        val legacyHistory = legacyHistory()
        return accountData.update(WireKeys.RECENT_EMOJI) { content ->
            val (used, others) = content.history(legacyHistory, pickerForms).partition { emojiKey(it.emoji) == emojiKey(emoji) }
            val entry = RecentEmoji(
                emoji = pickerForms[emojiKey(emoji)] ?: emoji,
                total = used.sumOf { it.total } + 1,
            )
            RecentEmojiContent.write(content, (listOf(entry) + others).take(HISTORY_SIZE))
        }
    }

    /** The legacy history has the same uses as this one, so it only counts where it has more of them. */
    private fun JsonObject?.history(legacyHistory: List<RecentEmoji>, pickerForms: Map<String, String>): List<RecentEmoji> {
        val history = this?.let(RecentEmojiContent::read).orEmpty().combinedForms(pickerForms)
        legacyHistory.combinedForms(pickerForms).forEach { (key, legacyEntry) ->
            history.merge(key, legacyEntry) { entry, other -> if (other.total > entry.total) other else entry }
        }
        return history.values.toList()
    }

    /** Each emoji once by its [emojiKey], in the picker's form, with the totals of all its forms. */
    private fun List<RecentEmoji>.combinedForms(pickerForms: Map<String, String>): MutableMap<String, RecentEmoji> {
        val combined = linkedMapOf<String, RecentEmoji>()
        forEach { (emoji, total) ->
            val key = emojiKey(emoji)
            combined.merge(key, RecentEmoji(pickerForms[key] ?: emoji, total)) { entry, other -> entry.copy(total = entry.total + other.total) }
        }
        return combined
    }

    private suspend fun legacyHistory(): List<RecentEmoji> {
        return accountData.read(WireKeys.RECENT_EMOJI_LEGACY).getOrNull()?.let(RecentEmojiContent::readLegacy).orEmpty()
    }

    private suspend fun pickerForms(): Map<String, String> {
        return loadedPickerForms ?: emojibaseProvider.getStore().pickerForms().also { loadedPickerForms = it }
    }
}
