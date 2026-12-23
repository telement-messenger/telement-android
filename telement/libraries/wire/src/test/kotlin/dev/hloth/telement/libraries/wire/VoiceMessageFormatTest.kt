/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class VoiceMessageFormatTest {
    @Test
    fun `a voice message has Element's file name and MSC1767 text`() {
        assertThat(VoiceMessageFormat.FILE_NAME).isEqualTo("Voice message.ogg")
        assertThat(VoiceMessageFormat.extraContentJson).isEqualTo("""{"org.matrix.msc1767.text":"Voice message"}""")
    }
}
