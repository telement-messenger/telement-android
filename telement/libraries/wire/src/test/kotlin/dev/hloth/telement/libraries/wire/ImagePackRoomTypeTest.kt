/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ImagePackRoomTypeTest {
    @Test
    fun `both names of the room type are image packs`() {
        assertThat(ImagePackRoomType.isImagePack("com.beeper.image_pack")).isTrue()
        assertThat(ImagePackRoomType.isImagePack("m.image_pack")).isTrue()
    }

    @Test
    fun `chats, spaces and other room types aren't image packs`() {
        assertThat(ImagePackRoomType.isImagePack(null)).isFalse()
        assertThat(ImagePackRoomType.isImagePack("")).isFalse()
        assertThat(ImagePackRoomType.isImagePack("m.space")).isFalse()
        assertThat(ImagePackRoomType.isImagePack("m.image_pack.v2")).isFalse()
        assertThat(ImagePackRoomType.isImagePack("M.IMAGE_PACK")).isFalse()
    }

    @Test
    fun `a create event's type tells an image pack room`() {
        assertThat(ImagePackRoomType.isImagePackRoom("""{"room_version": "12", "type": "com.beeper.image_pack"}""")).isTrue()
        assertThat(ImagePackRoomType.isImagePackRoom("""{"type": "m.image_pack", "dev.hloth.telement.shared_pack": true}""")).isTrue()
        assertThat(ImagePackRoomType.isImagePackRoom("""{"type": "m.space"}""")).isFalse()
        assertThat(ImagePackRoomType.isImagePackRoom("""{"room_version": "12"}""")).isFalse()
    }

    @Test
    fun `a create event without a readable type is an ordinary room's`() {
        assertThat(ImagePackRoomType.isImagePackRoom("""{"type": null}""")).isFalse()
        assertThat(ImagePackRoomType.isImagePackRoom("""{"type": ["m.image_pack"]}""")).isFalse()
        assertThat(ImagePackRoomType.isImagePackRoom("\"m.image_pack\"")).isFalse()
        assertThat(ImagePackRoomType.isImagePackRoom("""{"type": "m.image_pack"""")).isFalse()
        assertThat(ImagePackRoomType.isImagePackRoom("")).isFalse()
    }
}
