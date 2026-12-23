/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.messages.telement

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.timeline.item.event.FormattedBody
import io.element.android.libraries.matrix.api.timeline.item.event.MessageFormat
import org.junit.Test

class SpoilersTest {
    @Test
    fun `HTML without spoilers is kept as it is`() {
        val html = "<p>Hello <b>world</b> &amp; all</p>\n"
        assertThat(withoutSpoilers(html)).isEqualTo(html)
    }

    @Test
    fun `a spoiler's text is replaced, with or without a reason`() {
        assertThat(withoutSpoilers("The butler is <span data-mx-spoiler>the killer</span>!")).isEqualTo("The butler is [Spoiler]!")
        assertThat(withoutSpoilers("""<span data-mx-spoiler="the ending">He dies</span>""")).isEqualTo("[Spoiler]")
        assertThat(withoutSpoilers("""<SPAN DATA-MX-SPOILER="">He dies</SPAN>""")).isEqualTo("[Spoiler]")
    }

    @Test
    fun `nested spoilers become one`() {
        assertThat(withoutSpoilers("<span data-mx-spoiler>He <b>and <span data-mx-spoiler>she</span></b> die</span>")).isEqualTo("[Spoiler]")
    }

    @Test
    fun `several spoilers are each replaced`() {
        assertThat(withoutSpoilers("<b><span data-mx-spoiler>a</span></b> and <span data-mx-spoiler>b</span>"))
            .isEqualTo("<b>[Spoiler]</b> and [Spoiler]")
    }

    @Test
    fun `a spoiler on any other element is replaced too`() {
        assertThat(withoutSpoilers("""<div data-mx-spoiler><p>He dies</p></div><p>Sorry</p>""")).isEqualTo("[Spoiler]<p>Sorry</p>")
        assertThat(withoutSpoilers("""Look: <a href="https://example.org" data-mx-spoiler>He dies</a>""")).isEqualTo("Look: [Spoiler]")
        assertThat(withoutSpoilers("<body data-mx-spoiler>He dies</body>")).isEqualTo("[Spoiler]")
        assertThat(withoutSpoilers("<html data-mx-spoiler>He dies</html>")).isEqualTo("[Spoiler]")
    }

    private fun withoutSpoilers(html: String) = FormattedBody(MessageFormat.HTML, html).withoutSpoilers("[Spoiler]").body
}
