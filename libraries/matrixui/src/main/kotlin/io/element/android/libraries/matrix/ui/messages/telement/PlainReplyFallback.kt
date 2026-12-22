/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.messages.telement

import io.element.android.libraries.matrix.api.permalink.PermalinkParser
import io.element.android.libraries.matrix.api.timeline.item.event.TextMessageType
import io.element.android.libraries.matrix.ui.messages.toPlainText

/**
 * The plain text reply fallback older clients put before a reply's text (TL-TML-034), which Telement never shows. The
 * Rust SDK removes it from timeline items that are replies, but not from the chat list's latest message or the messages
 * reply quotes show, which come without their reply relation, so those remove it here.
 */
object PlainReplyFallback {
    /**
     * The body without its reply fallback: the `> ` lines it starts with and the empty line after them, as in ruma's
     * `remove_plain_reply_fallback`. As the reply relation is unknown here, a body counts as having one only when its
     * first line quotes a Matrix ID (`> <@`, or `> * <@` for an emote), so a pasted chat log or a `> <3` keeps its text,
     * and a body that would be left blank is kept whole.
     */
    fun remove(body: String): String {
        if (!body.startsWith("> <@") && !body.startsWith("> * <@")) return body
        var start = 0
        while (body.startsWith("> ", start)) {
            val lineEnd = body.indexOf('\n', start)
            if (lineEnd == -1) return body
            start = lineEnd + 1
        }
        if (body.startsWith("\n", start)) start++
        return body.substring(start).ifBlank { body }
    }
}

/**
 * A text message's plain text, as [toPlainText] gives it, without an older client's reply fallback in its body (see
 * [PlainReplyFallback]).
 */
fun TextMessageType.toPlainTextWithoutReplyFallback(permalinkParser: PermalinkParser): String {
    return formatted?.toPlainText(permalinkParser) ?: PlainReplyFallback.remove(body)
}
