/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import com.sigpwned.emoji4j.core.Grapheme
import com.sigpwned.emoji4j.core.GraphemeMatcher
import kotlinx.serialization.json.JsonObject

/**
 * The emoji a sticker carries (TL-DAT-006), each in its fully qualified form (with U+FE0F where Unicode has it), without
 * repeats and at most [MAX].
 */
object StickerEmoji {
    /** Telegram's limit of emoji per sticker. */
    const val MAX = 20

    private const val TEXT_PRESENTATION = '\uFE0E'
    private const val EMOJI_PRESENTATION = '\uFE0F'
    private val skinTones = 0x1F3FB..0x1F3FF

    /**
     * The emoji of an `m.sticker`'s content or a pack's image, from the first place that has any: Telement's own list, a
     * sticker bridged by mautrix, maunium's Telegram importer, then the body when it is only emoji.
     */
    fun read(content: JsonObject): List<String> {
        val info = content["info"] as? JsonObject
        val bridged = info?.get(WireKeys.BRIDGED_STICKER) as? JsonObject
        val telegram = (content[WireKeys.TELEGRAM_STICKER].orNullIfJsonNull() ?: info?.get(WireKeys.TELEGRAM_STICKER)) as? JsonObject
        val sources = sequence {
            yield(emojiOf(info?.get(WireKeys.STICKER_EMOJI).stringList()))
            yield(emojiOf(listOfNotNull(bridged?.get("emoji").stringOrNull())))
            yield(emojiOf(telegram?.get("emoticons").stringList()))
            yield(readBody(content["body"].stringOrNull().orEmpty()))
        }
        return sources.firstOrNull { it.isNotEmpty() }.orEmpty()
    }

    /** The emoji of a sticker's body when it is made of emoji alone, spaces allowed, else none. */
    fun readBody(body: String): List<String> {
        val emoji = mutableListOf<String>()
        val matcher = GraphemeMatcher(body)
        var end = 0
        while (matcher.find()) {
            if (!body.isBlankBetween(end, matcher.start())) return emptyList()
            emoji += matcher.qualifiedEmoji(body) ?: return emptyList()
            end = matcher.end()
        }
        return if (body.isBlankBetween(end, body.length)) emoji.limited() else emptyList()
    }

    private fun emojiOf(texts: List<String>): List<String> = texts.flatMap(::emojiIn).limited()

    private fun emojiIn(text: String): List<String> = buildList {
        val matcher = GraphemeMatcher(text)
        while (matcher.find()) {
            matcher.qualifiedEmoji(text)?.let(::add)
        }
    }

    /**
     * The matched emoji, fully qualified, or null when the text asks for its text form (U+FE0E). A pictograph that defaults
     * to text, as Telegram sends some, gets U+FE0F, unless that makes no emoji or a skin tone it doesn't take follows.
     */
    private fun GraphemeMatcher.qualifiedEmoji(text: String): String? {
        if (group().endsWith(TEXT_PRESENTATION) || text.startsWith(TEXT_PRESENTATION.toString(), end())) return null
        val grapheme = grapheme()
        val emoji = String(grapheme.coordinates, 0, grapheme.coordinates.size)
        if (grapheme.type == Grapheme.Type.EMOJI) return emoji
        val isBeforeSkinTone = end() < text.length && text.codePointAt(end()) in skinTones
        return "$emoji$EMOJI_PRESENTATION".takeIf { !isBeforeSkinTone && it.isEmoji() }
    }

    private fun String.isEmoji(): Boolean {
        val matcher = GraphemeMatcher(this)
        return matcher.matches() && matcher.grapheme().type == Grapheme.Type.EMOJI
    }

    /** Whether there are only spaces in between, after the U+FE0F an emoji that needs none may have. */
    private fun String.isBlankBetween(start: Int, end: Int): Boolean {
        return substring(start, end).removePrefix(EMOJI_PRESENTATION.toString()).isBlank()
    }

    private fun List<String>.limited(): List<String> = distinct().take(MAX)
}
