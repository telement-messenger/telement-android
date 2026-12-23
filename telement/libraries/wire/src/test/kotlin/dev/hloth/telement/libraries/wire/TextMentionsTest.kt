/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TextMentionsTest {
    @Test
    fun `every form of a link to a user names them once`() {
        val targets = listOf(
            "https://matrix.to/#/@bob:example.org",
            "https://matrix.to/#/%40bob%3Aexample.org",
            "https://matrix.to/#/@bob:example.org?via=example.org",
            "matrix:u/bob:example.org",
            "matrix:u/bob:example.org?action=chat",
        )
        targets.forEach { target ->
            assertThat(TextMentions.linkedUsers("Hi <a href='$target'>Bob</a>")).containsExactly(BOB)
        }
        assertThat(TextMentions.linkedUsers(targets.joinToString(" ") { """<a class="pill" href="$it">Bob</a>""" })).containsExactly(BOB)
    }

    @Test
    fun `a user ID with a slash is kept whole`() {
        val targets = listOf(
            "https://matrix.to/#/@team%2Fbob:example.org",
            "https://matrix.to/#/@team/bob:example.org",
            "matrix:u/team%2Fbob:example.org",
        )
        targets.forEach { target ->
            assertThat(TextMentions.linkedUsers("Hi <a href='$target'>Bob</a>")).containsExactly("@team/bob:example.org")
        }
    }

    @Test
    fun `text that isn't a link to a user names nobody`() {
        val texts = listOf(
            "Hi Bob",
            "Hi https://matrix.to/#/@bob:example.org",
            "<a href='https://matrix.to/#/#room:example.org'>room</a>",
            "<a href='https://example.org/?q=https://matrix.to/#/@bob:example.org'>search</a>",
            "<code><a href='https://matrix.to/#/@bob:example.org'>Bob</a></code>",
            "<pre><code><a href='https://matrix.to/#/@bob:example.org'>Bob</a></code></pre>",
        )
        texts.forEach { text ->
            assertThat(TextMentions.linkedUsers(text)).isEmpty()
        }
    }

    @Test
    fun `the quote in an old reply names nobody, but the reply does`() {
        val quote = "<mx-reply><blockquote><a href='https://matrix.to/#/@bob:example.org'>Bob</a><br>Hi</blockquote></mx-reply>"
        assertThat(TextMentions.linkedUsers("${quote}yes")).isEmpty()
        assertThat(TextMentions.linkedUsers("${quote}yes <a href='https://matrix.to/#/@bob:example.org'>Bob</a>")).containsExactly(BOB)
    }

    @Test
    fun `the quoted sender is whom a reply mentions beyond its text`() {
        val reply = """
            {
                "body": "yes, Carol",
                "formatted_body": "yes, <a href='https://matrix.to/#/@carol:example.org'>Carol</a>",
                "m.mentions": {"user_ids": ["@bob:example.org", "@carol:example.org"]}
            }
        """.trimIndent()
        assertThat(TextMentions.beyondText(jsonObject(reply))).containsExactly(BOB)
        assertThat(TextMentions.beyondText(jsonObject("""{"body": "yes", "m.mentions": {"user_ids": ["@bob:example.org"]}}"""))).containsExactly(BOB)
        assertThat(TextMentions.beyondText(jsonObject("""{"body": "yes"}"""))).isEmpty()
    }
}

private const val BOB = "@bob:example.org"
