/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.messages.telement

import io.element.android.libraries.matrix.api.timeline.item.event.FormattedBody
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode

private const val SPOILER_ATTRIBUTE = "data-mx-spoiler"

/**
 * The HTML with each spoiler, whatever its element, replaced by [replacement], as a notification can't be asked to show it
 * (TL-NTF-001). It has to read the message's own HTML: the sanitizers of the Rust SDK and of `toHtmlDocument` drop the
 * attribute and keep the text.
 */
fun FormattedBody.withoutSpoilers(replacement: String): FormattedBody {
    if (!body.contains(SPOILER_ATTRIBUTE, ignoreCase = true)) return this
    val document = Jsoup.parse(body)
    document.outputSettings().prettyPrint(false)
    val content = document.body()
    // The message's HTML may have a body or html tag of its own
    if (content.isSpoiler() || content.parents().any { it.isSpoiler() }) return copy(body = replacement)
    content.getElementsByAttribute(SPOILER_ATTRIBUTE).forEach { it.replaceWith(TextNode(replacement)) }
    return copy(body = content.html())
}

private fun Element.isSpoiler() = hasAttr(SPOILER_ATTRIBUTE)
