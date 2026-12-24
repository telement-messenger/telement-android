/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RecentEmojiContentTest {
    @Test
    fun `reads the history and skips malformed entries`() {
        val content = content(
            """
            {
                "recent_emoji": [
                    {"emoji": "🔥", "total": 2, "other": true},
                    {"emoji": "", "total": 1}, {"emoji": "🙏"}, {"total": 3}, {"emoji": "🙏", "total": "3"}, {"emoji": 1, "total": 1},
                    {"emoji": "🙏", "total": -1}, {"emoji": "🙏", "total": 1e300}, ["🙏", 3], "🙏", null,
                    {"emoji": "👏", "total": 0}
                ]
            }
            """.trimIndent()
        )

        assertThat(RecentEmojiContent.read(content)).containsExactly(RecentEmoji("🔥", 2), RecentEmoji("👏", 0)).inOrder()
        assertThat(RecentEmojiContent.read(content("{}"))).isEmpty()
        assertThat(RecentEmojiContent.read(content("""{"recent_emoji": {}}"""))).isEmpty()
    }

    @Test
    fun `reads the legacy history`() {
        val content = content("""{"recent_emoji": [["🔥", 2], ["👏", 1, "more"], ["🙏"], [], {"emoji": "🙏", "total": 3}]}""")

        assertThat(RecentEmojiContent.readLegacy(content)).containsExactly(RecentEmoji("🔥", 2), RecentEmoji("👏", 1)).inOrder()
    }

    @Test
    fun `writes the history and keeps everything else`() {
        val content = content("""{"before": {"a": null}, "recent_emoji": [{"emoji": "🙏", "total": 1}], "after": [1.50]}""")

        val written = RecentEmojiContent.write(content, listOf(RecentEmoji("🔥", 2), RecentEmoji("🙏", 1)))

        assertThat(written.toString())
            .isEqualTo("""{"before":{"a":null},"recent_emoji":[{"emoji":"🔥","total":2},{"emoji":"🙏","total":1}],"after":[1.50]}""")
    }

    private fun content(json: String) = checkNotNull(parseJsonObject(json))
}
