/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class VideoNoteTest {
    @Test
    fun `a video with the unstable MSC4546 key is a video note`() {
        assertThat(VideoNote.isVideoNote(jsonObject("""{"msgtype": "m.video", "org.interferolog.circle": true}"""))).isTrue()
    }

    @Test
    fun `a video with the stable MSC4546 key is a video note`() {
        assertThat(VideoNote.isVideoNote(jsonObject("""{"msgtype": "m.video", "m.circle": true}"""))).isTrue()
    }

    @Test
    fun `a video without a circle key is not a video note`() {
        assertThat(VideoNote.isVideoNote(jsonObject("""{"msgtype": "m.video"}"""))).isFalse()
    }

    @Test
    fun `a circle key that is not true does not make a video note`() {
        assertThat(VideoNote.isVideoNote(jsonObject("""{"msgtype": "m.video", "org.interferolog.circle": "true"}"""))).isFalse()
        assertThat(VideoNote.isVideoNote(jsonObject("""{"msgtype": "m.video", "m.circle": "true"}"""))).isFalse()
        assertThat(VideoNote.isVideoNote(jsonObject("""{"msgtype": "m.video", "m.circle": 1}"""))).isFalse()
        assertThat(VideoNote.isVideoNote(jsonObject("""{"msgtype": "m.video", "org.interferolog.circle": false}"""))).isFalse()
    }

    @Test
    fun `mautrix-telegram's round message flag does not make a video note`() {
        assertThat(VideoNote.isVideoNote(jsonObject("""{"msgtype": "m.video", "info": {"fi.mau.telegram.round_message": true}}"""))).isFalse()
    }

    @Test
    fun `a circle key on a message that is not a video does not make a video note`() {
        assertThat(VideoNote.isVideoNote(jsonObject("""{"msgtype": "m.image", "org.interferolog.circle": true}"""))).isFalse()
    }
}
