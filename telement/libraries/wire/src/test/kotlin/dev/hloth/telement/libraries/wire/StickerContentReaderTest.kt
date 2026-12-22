/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class StickerContentReaderTest {
    @Test
    fun `the pack reference is read from Beeper's unstable name, by the sticker's url`() {
        val content = jsonObject(
            """
            {
                "body": "😁",
                "url": "mxc://example.org/grin",
                "com.beeper.msc4459.image_source_packs": {
                    "mxc://example.org/grin": {
                        "room_id": "!moods:example.org",
                        "via": ["example.org", "other.org"],
                        "state_key": "moods-a1b2c3",
                        "shortcode": "grin",
                        "dev.hloth.telement.snapshot": "mxc://example.org/snapshot-7"
                    }
                }
            }
            """.trimIndent()
        )
        assertThat(StickerContentReader.readPackReference(content)).isEqualTo(
            StickerPackReference(
                roomId = "!moods:example.org",
                stateKey = "moods-a1b2c3",
                shortcode = "grin",
                via = listOf("example.org", "other.org"),
                snapshotUrl = "mxc://example.org/snapshot-7",
            )
        )
    }

    @Test
    fun `the stable name wins over the unstable one`() {
        val content = jsonObject(
            """
            {
                "url": "mxc://example.org/grin",
                "m.image_source_packs": {"mxc://example.org/grin": {"room_id": "!stable:example.org", "state_key": "a"}},
                "com.beeper.msc4459.image_source_packs": {"mxc://example.org/grin": {"room_id": "!unstable:example.org", "state_key": "b"}}
            }
            """.trimIndent()
        )
        assertThat(StickerContentReader.readPackReference(content)?.roomId).isEqualTo("!stable:example.org")
    }

    @Test
    fun `a stable reference without a string room ID or state key gives way to the unstable one`() {
        val content = jsonObject(
            """
            {
                "url": "mxc://example.org/grin",
                "m.image_source_packs": {"mxc://example.org/grin": {"room_id": 1, "state_key": "a"}},
                "com.beeper.msc4459.image_source_packs": {"mxc://example.org/grin": {"room_id": "!unstable:example.org", "state_key": "b"}}
            }
            """.trimIndent()
        )
        assertThat(StickerContentReader.readPackReference(content)).isEqualTo(
            StickerPackReference(roomId = "!unstable:example.org", stateKey = "b", shortcode = null, via = emptyList(), snapshotUrl = null)
        )
    }

    @Test
    fun `a reference's malformed optional fields are left out`() {
        val content = jsonObject(
            """
            {
                "url": "mxc://example.org/grin",
                "m.image_source_packs": {
                    "mxc://example.org/grin": {
                        "room_id": "!moods:example.org",
                        "state_key": "",
                        "shortcode": 3,
                        "via": ["example.org", 4],
                        "dev.hloth.telement.snapshot": "https://example.org/snapshot"
                    }
                }
            }
            """.trimIndent()
        )
        assertThat(StickerContentReader.readPackReference(content)).isEqualTo(
            StickerPackReference(roomId = "!moods:example.org", stateKey = "", shortcode = null, via = listOf("example.org"), snapshotUrl = null)
        )
    }

    @Test
    fun `a sticker without a reference for its url names no pack`() {
        val otherUrl = jsonObject(
            """{"url": "mxc://example.org/grin", "m.image_source_packs": {"mxc://example.org/other": {"room_id": "!a:b", "state_key": "c"}}}"""
        )
        assertThat(StickerContentReader.readPackReference(otherUrl)).isNull()
        assertThat(StickerContentReader.readPackReference(jsonObject("""{"url": "mxc://example.org/grin"}"""))).isNull()
        assertThat(StickerContentReader.readPackReference(jsonObject("""{"m.image_source_packs": {}}"""))).isNull()
        val emptyUrl = jsonObject("""{"url": "", "m.image_source_packs": {"": {"room_id": "!a:b", "state_key": "c"}}}""")
        assertThat(StickerContentReader.readPackReference(emptyUrl)).isNull()
    }

    @Test
    fun `a bridged sticker's pack link is read`() {
        val content = jsonObject(
            """
            {
                "url": "mxc://example.org/cat",
                "info": {"fi.mau.bridged_sticker": {"network": "telegram", "id": "1", "emoji": "👍", "pack_url": "https://t.me/addstickers/Cats"}}
            }
            """.trimIndent()
        )
        assertThat(StickerContentReader.readPackLink(content)).isEqualTo("https://t.me/addstickers/Cats")
        assertThat(StickerContentReader.readPackLink(bridgedPackLink("http://example.org/pack"))).isEqualTo("http://example.org/pack")
        assertThat(StickerContentReader.readPackLink(bridgedPackLink("HTTPS://t.me/addstickers/Cats"))).isEqualTo("HTTPS://t.me/addstickers/Cats")
    }

    @Test
    fun `a pack link with characters a strict parser refuses is kept`() {
        assertThat(StickerContentReader.readPackLink(bridgedPackLink("https://example.org/stickers/Cats & Dogs")))
            .isEqualTo("https://example.org/stickers/Cats & Dogs")
        assertThat(StickerContentReader.readPackLink(bridgedPackLink("https://example.org/100%"))).isEqualTo("https://example.org/100%")
    }

    @Test
    fun `a pack link that is not an http or https URL is ignored`() {
        assertThat(StickerContentReader.readPackLink(bridgedPackLink("javascript:alert(1)"))).isNull()
        assertThat(StickerContentReader.readPackLink(bridgedPackLink("tg://addstickers?set=Cats"))).isNull()
        assertThat(StickerContentReader.readPackLink(bridgedPackLink("not a link"))).isNull()
        assertThat(StickerContentReader.readPackLink(bridgedPackLink("https://"))).isNull()
        assertThat(StickerContentReader.readPackLink(bridgedPackLink("https:///path"))).isNull()
        assertThat(StickerContentReader.readPackLink(bridgedPackLink("ftp://example.org/pack"))).isNull()
        assertThat(StickerContentReader.readPackLink(jsonObject("""{"info": {"fi.mau.bridged_sticker": {"pack_url": 1}}}"""))).isNull()
        assertThat(StickerContentReader.readPackLink(jsonObject("""{"info": {}}"""))).isNull()
    }

    @Test
    fun `stickers with a picture's or a video's mimetype show as stickers`() {
        assertThat(StickerContentReader.isShownAsSticker(mimetype = null, thumbnailMimetype = null)).isTrue()
        assertThat(StickerContentReader.isShownAsSticker(mimetype = "image/webp", thumbnailMimetype = null)).isTrue()
        assertThat(StickerContentReader.isShownAsSticker(mimetype = "video/webm", thumbnailMimetype = "image/webp")).isTrue()
    }

    @Test
    fun `stickers with another mimetype, or a thumbnail that is not a picture, do not show as stickers`() {
        assertThat(StickerContentReader.isShownAsSticker(mimetype = "text/html", thumbnailMimetype = null)).isFalse()
        assertThat(StickerContentReader.isShownAsSticker(mimetype = "application/pdf", thumbnailMimetype = "image/png")).isFalse()
        assertThat(StickerContentReader.isShownAsSticker(mimetype = "video/webm", thumbnailMimetype = "video/webm")).isFalse()
    }

    private fun bridgedPackLink(link: String) = jsonObject("""{"info": {"fi.mau.bridged_sticker": {"pack_url": "$link"}}}""")
}
