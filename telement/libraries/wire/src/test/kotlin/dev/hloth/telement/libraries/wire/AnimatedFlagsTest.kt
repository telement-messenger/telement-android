/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AnimatedFlagsTest {
    @Test
    fun `the flags are read from the stable flag first, else from MSC4230's`() {
        assertThat(AnimatedFlags.readAnimatedFlag(jsonObject("""{"is_animated": false, "org.matrix.msc4230.is_animated": true}"""))).isFalse()
        assertThat(AnimatedFlags.readAnimatedFlag(jsonObject("""{"org.matrix.msc4230.is_animated": true}"""))).isTrue()
        assertThat(AnimatedFlags.readAnimatedFlag(jsonObject("""{"mimetype": "image/gif"}"""))).isNull()
    }

    @Test
    fun `a flag that is not a boolean says nothing`() {
        assertThat(AnimatedFlags.readAnimatedFlag(jsonObject("""{"is_animated": "true", "org.matrix.msc4230.is_animated": false}"""))).isFalse()
        assertThat(AnimatedFlags.readAnimatedFlag(jsonObject("""{"is_animated": 1}"""))).isNull()
    }

    @Test
    fun `a video sticker always moves`() {
        assertThat(AnimatedFlags.isAnimatedSticker(mimetype = "video/webm", animatedFlag = false)).isTrue()
        assertThat(AnimatedFlags.isAnimatedSticker(mimetype = "video/mp4", animatedFlag = null)).isTrue()
    }

    @Test
    fun `only WebM is a WebM sticker, with or without its codecs`() {
        assertThat(AnimatedFlags.isWebmSticker("video/webm")).isTrue()
        assertThat(AnimatedFlags.isWebmSticker("video/webm; codecs=vp9")).isTrue()
        listOf(null, "", "video/webm2", "video/mp4", "audio/webm", "image/webp").forEach { mimetype ->
            assertThat(AnimatedFlags.isWebmSticker(mimetype)).isFalse()
        }
    }

    @Test
    fun `a picture sticker moves as its flags say`() {
        assertThat(AnimatedFlags.isAnimatedSticker(mimetype = "image/webp", animatedFlag = false)).isFalse()
        assertThat(AnimatedFlags.isAnimatedSticker(mimetype = "image/jpeg", animatedFlag = true)).isTrue()
    }

    @Test
    fun `without flags, a sticker may move by its mimetype`() {
        listOf("image/gif", "image/webp", "image/png", "image/apng", "image/avif").forEach { mimetype ->
            assertThat(AnimatedFlags.isAnimatedSticker(mimetype = mimetype, animatedFlag = null)).isTrue()
        }
        assertThat(AnimatedFlags.isAnimatedSticker(mimetype = "image/jpeg", animatedFlag = null)).isFalse()
        assertThat(AnimatedFlags.isAnimatedSticker(mimetype = null, animatedFlag = null)).isFalse()
    }
}
