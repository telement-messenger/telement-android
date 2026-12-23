/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.eventnames

import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.wire.StickerEmoji
import io.element.android.services.toolbox.impl.strings.AndroidStringProvider
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test
import org.robolectric.RuntimeEnvironment

class EventShortNameTest : RobolectricTest() {
    private val eventShortName by lazy {
        EventShortName(AndroidStringProvider(RuntimeEnvironment.getApplication().resources))
    }

    @Test
    fun `a sticker is named by its first emoji, from each place that may have it`() {
        assertThat(stickerName("""{"body": "a waving cat", "info": {"dev.hloth.telement.emoji": ["😺", "👋"]}}""")).isEqualTo("😺 Sticker")
        assertThat(stickerName("""{"body": "cat", "info": {"fi.mau.bridged_sticker": {"emoji": "🔥"}}}""")).isEqualTo("🔥 Sticker")
        assertThat(stickerName("""{"body": "cat", "net.maunium.telegram.sticker": {"emoticons": ["🎉"]}}""")).isEqualTo("🎉 Sticker")
        assertThat(stickerName("""{"body": "🥶"}""")).isEqualTo("🥶 Sticker")
    }

    @Test
    fun `a sticker without emoji is a Sticker, never its body`() {
        assertThat(stickerName("""{"body": "a waving cat"}""")).isEqualTo("Sticker")
        assertThat(stickerName("""{"body": "cat 😺"}""")).isEqualTo("Sticker")
        assertThat(stickerName("{}")).isEqualTo("Sticker")
    }

    @Test
    fun `a round video message is a Video message under either name of its flag`() {
        assertThat(messageName("""{"msgtype": "m.video", "body": "Video message.mp4", "org.interferolog.circle": true}""")).isEqualTo("Video message")
        assertThat(messageName("""{"msgtype": "m.video", "body": "a.mp4", "m.circle": true}""")).isEqualTo("Video message")
    }

    @Test
    fun `a flag that is not true, or not on a video, keeps the body`() {
        assertThat(messageName("""{"msgtype": "m.video", "body": "a.mp4", "org.interferolog.circle": false}""")).isNull()
        assertThat(messageName("""{"msgtype": "m.video", "body": "a.mp4", "m.circle": "true"}""")).isNull()
        assertThat(messageName("""{"msgtype": "m.image", "body": "a.png", "org.interferolog.circle": true}""")).isNull()
    }

    @Test
    fun `a verification request has its own name`() {
        assertThat(messageName("""{"msgtype": "m.key.verification.request", "body": "Alice wants to verify your keys"}""")).isEqualTo("Verification request")
    }

    @Test
    fun `other messages keep their body`() {
        assertThat(messageName("""{"msgtype": "m.text", "body": "Hello"}""")).isNull()
        assertThat(messageName("""{"msgtype": "m.video", "body": "a.mp4"}""")).isNull()
        assertThat(messageName("{}")).isNull()
    }

    @Test
    fun `the names for the chat list, which has no JSON, are the same`() {
        assertThat(eventShortName.sticker(StickerEmoji.readBody("🥶").firstOrNull())).isEqualTo("🥶 Sticker")
        assertThat(eventShortName.sticker(firstEmoji = null)).isEqualTo("Sticker")
        assertThat(eventShortName.videoMessage()).isEqualTo("Video message")
        assertThat(eventShortName.verificationRequest()).isEqualTo("Verification request")
    }

    private fun stickerName(content: String) = eventShortName.of("m.sticker", Json.parseToJsonElement(content).jsonObject)

    private fun messageName(content: String) = eventShortName.of("m.room.message", Json.parseToJsonElement(content).jsonObject)
}
