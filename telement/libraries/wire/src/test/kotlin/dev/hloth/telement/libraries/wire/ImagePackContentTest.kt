/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.JsonObject
import org.junit.Test

class ImagePackContentTest {
    @Test
    fun `reads a pack as Telement writes it, and keeps all of it`() {
        val content = jsonObject(
            """
            {
                "images": {
                    "smiley_cat": {
                        "url": "mxc://example.org/cat",
                        "body": "😺",
                        "info": {"w": 256, "mimetype": "image/webp", "dev.hloth.telement.emoji": ["😺", "😸"], "org.example.extra": 1},
                        "fi.mau.msc4389.order": 0,
                        "org.example.image": true
                    }
                },
                "pack": {
                    "display_name": "Cats",
                    "avatar_url": "mxc://example.org/icon",
                    "usage": ["sticker"],
                    "attribution": "drawn by @alice:example.org"
                },
                "org.example.top": [1, 2]
            }
            """.trimIndent()
        )

        val pack = checkNotNull(ImagePackContent.read(content))

        assertThat(pack.displayName).isEqualTo("Cats")
        assertThat(pack.avatarUrl).isEqualTo("mxc://example.org/icon")
        assertThat(pack.copiedFrom).isNull()
        assertThat(pack.stickers).containsExactly(
            PackSticker(
                shortcode = "smiley_cat",
                url = "mxc://example.org/cat",
                body = "😺",
                emoji = listOf("😺", "😸"),
                info = jsonObject("""{"w": 256, "mimetype": "image/webp", "dev.hloth.telement.emoji": ["😺", "😸"], "org.example.extra": 1}"""),
            )
        )
        assertThat(pack.json).isEqualTo(content)
    }

    @Test
    fun `reads a pack that has only images`() {
        val pack = pack("""{"images": {"cat": {"url": "mxc://example.org/cat"}}}""")

        assertThat(pack.displayName).isNull()
        assertThat(pack.avatarUrl).isNull()
        assertThat(pack.stickers)
            .containsExactly(PackSticker("cat", "mxc://example.org/cat", body = null, emoji = emptyList(), info = JsonObject(emptyMap())))
    }

    @Test
    fun `a pack without images is empty, one without the list is deleted`() {
        assertThat(pack("""{"images": {}, "pack": {"display_name": "Empty"}}""").stickers).isEmpty()

        for (deleted in listOf("{}", """{"pack": {"display_name": "Gone"}}""", """{"images": []}""", """{"images": null}""")) {
            assertThat(ImagePackContent.read(jsonObject(deleted))).isNull()
        }
    }

    @Test
    fun `an image's own usage goes over the pack's, and none means every use`() {
        val images = """{
            "emote": {"url": "mxc://example.org/1", "usage": ["emoticon"]},
            "sticker": {"url": "mxc://example.org/2", "usage": ["sticker"]},
            "both": {"url": "mxc://example.org/3", "usage": ["emoticon", "sticker"]},
            "empty": {"url": "mxc://example.org/4", "usage": []},
            "malformed": {"url": "mxc://example.org/5", "usage": "emoticon"},
            "missing": {"url": "mxc://example.org/6"}
        }""".trimIndent()

        assertThat(shortcodes("""{"images": $images, "pack": {"usage": ["emoticon"]}}""")).containsExactly("sticker", "both")
        for (pack in listOf("""{"usage": ["sticker"]}""", """{"usage": []}""", "{}", "null")) {
            assertThat(shortcodes("""{"images": $images, "pack": $pack}""")).containsExactly("sticker", "both", "empty", "malformed", "missing")
        }
    }

    @Test
    fun `keeps images with malformed shortcodes and skips those that can't be shown`() {
        val images = """{
            ":cat wave:": {"url": "mxc://example.org/cat"},
            "http": {"url": "https://example.org/cat.png"},
            "nourl": {"body": "no image"},
            "text": "mxc://example.org/text"
        }""".trimIndent()

        assertThat(shortcodes("""{"images": $images}""")).containsExactly(":cat wave:")
    }

    @Test
    fun `orders the images by their number, then by their shortcode`() {
        val images = """{
            "b": {"url": "mxc://example.org/b", "fi.mau.msc4389.order": 1},
            "a": {"url": "mxc://example.org/a", "fi.mau.msc4389.order": 1},
            "z": {"url": "mxc://example.org/z"},
            "Z": {"url": "mxc://example.org/Z"},
            "ten": {"url": "mxc://example.org/ten", "fi.mau.msc4389.order": 10},
            "y": {"url": "mxc://example.org/y", "fi.mau.msc4389.order": -1},
            "x": {"url": "mxc://example.org/x", "fi.mau.msc4389.order": "first"},
            "w": {"url": "mxc://example.org/w", "fi.mau.msc4389.order": 1e999}
        }""".trimIndent()

        assertThat(shortcodes("""{"images": $images}""")).containsExactly("y", "Z", "w", "x", "z", "a", "b", "ten").inOrder()
    }

    @Test
    fun `reads the pack a copy was made from, unless that is malformed`() {
        fun source(json: String) = pack("""{"images": {}, "pack": {"dev.hloth.telement.source": $json}}""").copiedFrom

        assertThat(source("""{"room_id": "!hikes:example.org", "state_key": "trail", "via": ["example.org"]}"""))
            .isEqualTo(ImagePackReference(roomId = "!hikes:example.org", stateKey = "trail"))
        assertThat(source("""{"room_id": "!hikes:example.org", "state_key": ""}""")?.stateKey).isEmpty()
        for (malformed in listOf("""{"room_id": "!hikes:example.org"}""", """{"room_id": 1, "state_key": "trail"}""", """"!hikes:example.org"""", "null")) {
            assertThat(source(malformed)).isNull()
        }
    }

    @Test
    fun `a video stands still by its thumbnail alone`() {
        fun stillUrl(info: String) = pack("""{"images": {"dance": {"url": "mxc://example.org/dance", "info": $info}}}""").stickers.single().stillUrl

        assertThat(stillUrl("""{"mimetype": "image/webp", "thumbnail_url": "mxc://example.org/still"}""")).isEqualTo("mxc://example.org/dance")
        assertThat(stillUrl("{}")).isEqualTo("mxc://example.org/dance")
        assertThat(stillUrl("""{"mimetype": "video/webm", "thumbnail_url": "mxc://example.org/still"}""")).isEqualTo("mxc://example.org/still")
        assertThat(stillUrl("""{"mimetype": "video/webm", "thumbnail_url": "mxc://example.org/dance"}""")).isNull()
        assertThat(stillUrl("""{"mimetype": "video/webm"}""")).isNull()
    }

    private fun pack(json: String): ImagePackContent = checkNotNull(ImagePackContent.read(jsonObject(json)))

    private fun shortcodes(json: String): List<String> = pack(json).stickers.map { it.shortcode }
}
