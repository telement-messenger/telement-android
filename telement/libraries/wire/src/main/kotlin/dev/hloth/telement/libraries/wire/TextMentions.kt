/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import kotlinx.serialization.json.JsonObject

/** Whom the text of a message names, which its `m.mentions` may leave out or go beyond (TL-TML-034). */
object TextMentions {
    private val options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    private val replyFallback = Regex("""<mx-reply\b.*?(?:</mx-reply>|\z)""", options)
    private val code = Regex("""<(pre|code)\b.*?(?:</\1>|\z)""", options)
    private val link = Regex("""<a\b[^>]*?\bhref\s*=\s*(?:"([^"]*)"|'([^']*)')""", options)
    private val userLink = Regex("""^(?:https?://matrix\.to/#/@|matrix:u/)([^?#]+)""", options)
    private val linkWithText = Regex("""<a\b[^>]*>.*?</a>""", options)
    private val tag = Regex("<[^>]*>")
    private val percentEscape = Regex("%([0-9A-Fa-f]{2})")

    /** The users that a message's HTML links to, which is how clients write a mention. Code and an old reply's quote don't count. */
    fun linkedUsers(html: String): List<String> {
        return link.findAll(html.withoutQuoteAndCode())
            .mapNotNull { userLink.find(it.groupValues[1].ifEmpty { it.groupValues[2] }.decodePercentEscapes()) }
            .map { "@" + it.groupValues[1] }
            .distinct()
            .toList()
    }

    /** Whether a message's text has `@room`, in its HTML if it has any. The name in a link to a user doesn't count. */
    fun namesRoom(body: String?, html: String?): Boolean {
        val text = html?.withoutQuoteAndCode()
            ?.replace(linkWithText) { if (linkedUsers(it.value).isEmpty()) it.value else "" }
            ?.replace(tag, "")
            ?: body.orEmpty()
        return "@room" in text
    }

    /** Whom a message mentions although its text doesn't name them: for a reply, the sender of the quoted message. */
    fun beyondText(content: JsonObject): List<String> {
        val mentioned = (content["m.mentions"] as? JsonObject)?.get("user_ids").stringList()
        return mentioned - linkedUsers(MessageContentReader.formattedBody(content).orEmpty()).toSet()
    }

    private fun String.withoutQuoteAndCode(): String = replace(replyFallback, "").replace(code, "")

    private fun String.decodePercentEscapes(): String = percentEscape.replace(this) { escape ->
        escape.groupValues[1].toInt(radix = 16).toChar().toString()
    }
}
