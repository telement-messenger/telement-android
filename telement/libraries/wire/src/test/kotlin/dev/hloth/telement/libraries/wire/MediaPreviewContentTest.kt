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

private const val STABLE = """{"media_previews": "private"}"""
private const val UNSTABLE = """{"media_previews": "off", "invite_avatars": "off"}"""

class MediaPreviewContentTest {
    @Test
    fun `the stable content wins as a whole`() {
        val content = checkNotNull(MediaPreviewContent.of(STABLE, UNSTABLE))

        assertThat(MediaPreviewContent.mediaPreviews(content)).isEqualTo("private")
        assertThat(MediaPreviewContent.hidesInviteAvatars(content)).isFalse()
    }

    @Test
    fun `an absent, empty or broken stable content leaves it to the unstable one`() {
        for (stable in listOf(null, "{}", "[]", """"off"""", "nonsense")) {
            assertThat(MediaPreviewContent.of(stable, UNSTABLE)).isEqualTo(parseJsonObject(UNSTABLE))
        }
    }

    @Test
    fun `there is none without either`() {
        assertThat(MediaPreviewContent.of(null, null)).isNull()
        assertThat(MediaPreviewContent.of("{}", "{}")).isNull()
    }

    @Test
    fun `reads only strings`() {
        val content = checkNotNull(parseJsonObject("""{"media_previews": true, "invite_avatars": 0}"""))

        assertThat(MediaPreviewContent.mediaPreviews(content)).isNull()
        assertThat(MediaPreviewContent.hidesInviteAvatars(content)).isFalse()
    }

    @Test
    fun `a change keeps everything else`() {
        val content = checkNotNull(parseJsonObject("""{"media_previews": "off", "org.example": [1]}"""))

        assertThat(MediaPreviewContent.withMediaPreviews(content, "on").toString()).isEqualTo("""{"media_previews":"on","org.example":[1]}""")
        assertThat(MediaPreviewContent.withInviteAvatarsHidden(content, true).toString())
            .isEqualTo("""{"media_previews":"off","org.example":[1],"invite_avatars":"off"}""")
        assertThat(MediaPreviewContent.withInviteAvatarsHidden(JsonObject(emptyMap()), false).toString()).isEqualTo("""{"invite_avatars":"on"}""")
    }
}
