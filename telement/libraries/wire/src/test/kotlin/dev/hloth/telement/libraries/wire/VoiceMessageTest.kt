/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class VoiceMessageTest {
    @Test
    fun `audio with MSC3245's voice part is a voice message`() {
        assertThat(VoiceMessage.isVoiceMessage(jsonObject("""{"msgtype": "m.audio", "org.matrix.msc3245.voice": {}}"""))).isTrue()
    }

    @Test
    fun `audio with the legacy MSC2516 voice part is a voice message`() {
        assertThat(VoiceMessage.isVoiceMessage(jsonObject("""{"msgtype": "m.audio", "org.matrix.msc2516.voice": {}}"""))).isTrue()
        assertThat(VoiceMessage.isVoiceMessage(jsonObject("""{"msgtype": "m.audio", "org.matrix.msc2516.voice": true}"""))).isTrue()
    }

    @Test
    fun `audio without a voice part is not a voice message`() {
        assertThat(VoiceMessage.isVoiceMessage(jsonObject("""{"msgtype": "m.audio"}"""))).isFalse()
    }

    @Test
    fun `a voice part that is false, zero, empty or null does not make a voice message`() {
        listOf("false", "0", "\"\"", "null").forEach { value ->
            assertThat(VoiceMessage.isVoiceMessage(jsonObject("""{"msgtype": "m.audio", "org.matrix.msc2516.voice": $value}"""))).isFalse()
        }
    }

    @Test
    fun `a voice message's audio part gives its duration and waveform`() {
        val content = jsonObject(
            """
            {
                "msgtype": "m.audio",
                "org.matrix.msc2516.voice": {},
                "org.matrix.msc1767.audio": {"duration": 5230, "waveform": [0, 112, 524, 1024, 380]}
            }
            """.trimIndent()
        )
        assertThat(VoiceMessage.readAudio(content)).isEqualTo(VoiceAudio(durationMillis = 5230, waveform = listOf(0, 112, 524, 1024, 380)))
    }

    @Test
    fun `waveform samples are cut to 0 to 1024 and those that are not numbers are skipped`() {
        val content = jsonObject("""{"org.matrix.msc1767.audio": {"waveform": [-3, 2048, "512", null, 7.0]}}""")
        assertThat(VoiceMessage.readAudio(content)).isEqualTo(VoiceAudio(durationMillis = null, waveform = listOf(0, 1024, 7)))
    }

    @Test
    fun `a voice message without an audio part has none`() {
        assertThat(VoiceMessage.readAudio(jsonObject("""{"msgtype": "m.audio", "org.matrix.msc3245.voice": {}}"""))).isNull()
        assertThat(VoiceMessage.readAudio(jsonObject("""{"org.matrix.msc1767.audio": []}"""))).isNull()
    }
}
