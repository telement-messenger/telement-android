/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The cases of Desktop's `stickerEmoji.test.ts` that read emoji, and the forms TL-DAT-006 names. */
class StickerEmojiTest {
    @Test
    fun `Telement's own list is read first, without repeats or anything but emoji`() {
        val content = jsonObject("""{"body": "🐶", "info": {"dev.hloth.telement.emoji": ["😺", "👋", "😺", "not emoji", 3]}}""")
        assertThat(StickerEmoji.read(content)).containsExactly("😺", "👋").inOrder()
    }

    @Test
    fun `several emoji in one string of the list are told apart`() {
        assertThat(StickerEmoji.read(aStickerWithEmoji("😺", "cat", "😺", "👍🏽 \u2764\uFE0F")))
            .containsExactly("😺", "👍🏽", "\u2764\uFE0F")
            .inOrder()
    }

    @Test
    fun `at most 20 emoji are kept, as on Telegram`() {
        val emoji = "😀 😃 😄 😁 😆 😅 😂 🤣 😊 😇 🙂 🙃 😉 😌 😍 🥰 😘 😗 😙 😚 😋".split(" ")
        assertThat(emoji).hasSize(21)
        assertThat(StickerEmoji.read(aStickerWithEmoji(*emoji.toTypedArray()))).isEqualTo(emoji.take(20))
        assertThat(StickerEmoji.readBody(emoji.joinToString(""))).isEqualTo(emoji.take(20))
    }

    @Test
    fun `the emoji of a sticker bridged by mautrix is read`() {
        val content = jsonObject(
            """{"body": "a sticker", "info": {"fi.mau.bridged_sticker": {"network": "telegram", "id": "1", "emoji": "🔥", "pack_url": ""}}}"""
        )
        assertThat(StickerEmoji.read(content)).containsExactly("🔥")
    }

    @Test
    fun `the emoticons of maunium's importer are read, at the top or in info`() {
        assertThat(StickerEmoji.read(jsonObject("""{"net.maunium.telegram.sticker": {"emoticons": ["🎉", "🥳"]}}""")))
            .containsExactly("🎉", "🥳")
            .inOrder()
        assertThat(StickerEmoji.read(jsonObject("""{"info": {"net.maunium.telegram.sticker": {"emoticons": ["🎉"]}}}"""))).containsExactly("🎉")
        assertThat(
            StickerEmoji.read(jsonObject("""{"net.maunium.telegram.sticker": null, "info": {"net.maunium.telegram.sticker": {"emoticons": ["🎉"]}}}"""))
        ).containsExactly("🎉")
    }

    @Test
    fun `a source without emoji gives way to the next one`() {
        val content = jsonObject(
            """{"body": "😺", "info": {"dev.hloth.telement.emoji": ["cat"], "fi.mau.bridged_sticker": {"emoji": ""}, "net.maunium.telegram.sticker": 1}}"""
        )
        assertThat(StickerEmoji.read(content)).containsExactly("😺")
        assertThat(StickerEmoji.read(jsonObject("""{"body": "😺", "info": {"dev.hloth.telement.emoji": "🐶"}}"""))).containsExactly("😺")
    }

    @Test
    fun `a body of emoji alone is read, and nothing from a body with words`() {
        assertThat(StickerEmoji.read(jsonObject("""{"body": "👍🏽 \u2764\uFE0F"}"""))).containsExactly("👍🏽", "\u2764\uFE0F").inOrder()
        assertThat(StickerEmoji.read(jsonObject("""{"body": "cat 😺"}"""))).isEmpty()
        assertThat(StickerEmoji.read(jsonObject("""{"body": "😺 cat"}"""))).isEmpty()
        assertThat(StickerEmoji.read(jsonObject("""{"body": ""}"""))).isEmpty()
        assertThat(StickerEmoji.read(jsonObject("""{"body": 3}"""))).isEmpty()
        assertThat(StickerEmoji.read(jsonObject("{}"))).isEmpty()
    }

    @Test
    fun `an emoji that needs no U+FE0F may have one in the body`() {
        assertThat(StickerEmoji.readBody("😀\uFE0F")).containsExactly("😀")
    }

    @Test
    fun `emoji without their U+FE0F, as Telegram sends some, become fully qualified`() {
        assertThat(StickerEmoji.read(aStickerWithEmoji("\u270C", "\uD83D\uDC41", "\u2764")))
            .containsExactly("\u270C\uFE0F", "\uD83D\uDC41\uFE0F", "\u2764\uFE0F")
            .inOrder()
        assertThat(StickerEmoji.read(aStickerWithEmoji("\u270C\uFE0F", "\uD83D\uDC41\uFE0F")))
            .containsExactly("\u270C\uFE0F", "\uD83D\uDC41\uFE0F")
            .inOrder()
        assertThat(StickerEmoji.read(aStickerWithEmoji("\uD83D\uDC41\u200D\uD83D\uDDE8")))
            .containsExactly("\uD83D\uDC41\uFE0F\u200D\uD83D\uDDE8\uFE0F")
        assertThat(StickerEmoji.read(aStickerWithEmoji("1\u20E3"))).containsExactly("1\uFE0F\u20E3")
        assertThat(StickerEmoji.readBody("\u270C")).containsExactly("\u270C\uFE0F")
    }

    @Test
    fun `an emoji with a skin tone is kept as it is`() {
        assertThat(StickerEmoji.read(aStickerWithEmoji("\u270C\uD83C\uDFFD"))).containsExactly("\u270C\uD83C\uDFFD")
    }

    @Test
    fun `digits, signs, symbols without an emoji form and emoji in their text form are no emoji`() {
        assertThat(StickerEmoji.read(aStickerWithEmoji("1", "#", "*", "\u2605"))).isEmpty()
        assertThat(StickerEmoji.read(aStickerWithEmoji("\u263A\uFE0E", "😀\uFE0E"))).isEmpty()
        assertThat(StickerEmoji.readBody("1")).isEmpty()
        assertThat(StickerEmoji.readBody("\u263A\uFE0E")).isEmpty()
        assertThat(StickerEmoji.readBody("😺\u2605")).isEmpty()
    }

    private fun aStickerWithEmoji(vararg emoji: String) = jsonObject(
        """{"body": "cat", "info": {"dev.hloth.telement.emoji": [${emoji.joinToString { "\"$it\"" }}]}}"""
    )
}
